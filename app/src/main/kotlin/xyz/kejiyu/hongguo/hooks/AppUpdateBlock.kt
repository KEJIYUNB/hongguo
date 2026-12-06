package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object AppUpdateBlock {
    internal fun blocked(): Boolean = Hooks.gMasterOn && Hooks.gBlockAppUpdate

    fun install(module: MainHook, loader: ClassLoader) {
        var installed = 0
        fun hook(method: Method, result: () -> Any?) {
            runCatching {
                method.isAccessible = true
                module.hook(method).setId("appUpdate_${method.declaringClass.name}_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        if (!blocked()) return@Hooker chain.proceed()
                        val value = result()
                        LogUtil.incr("appUpdateBlocked")
                        value
                    })
                installed++
            }.onFailure { LogUtil.error("软件更新入口安装失败: $method", it) }
        }
        val api = runCatching {
            Class.forName("com.dragon.read.component.biz.api.update.NsUpdateService", false, loader)
        }.getOrNull()
        val manager = runCatching {
            Class.forName("com.dragon.read.component.biz.impl.update.UpdateManager", false, loader)
        }.getOrNull()
        if (manager == null) {
            val fallback = runCatching {
                Class.forName("com.dragon.read.component.biz.api.update.DefaultUpdateService", false, loader)
            }.getOrNull()
            if (api != null && fallback != null && api.isAssignableFrom(fallback)) {
                LogUtil.info("软件更新检查 | 当前宿主未包含国内更新管理器，默认更新服务为空实现；不宣称国内拦截命中")
            } else LogUtil.warn("软件更新检查 | 未找到受支持的更新服务，屏蔽未安装")
            return
        }
        runCatching {
            val methods = manager.declaredMethods.filterNot { Modifier.isStatic(it.modifiers) }
            val dialog = methods.single { it.parameterCount == 0 && it.returnType.name == "com.dragon.read.widget.dialog.DialogBase" }
            val decision = methods.single {
                it.returnType == java.lang.Boolean.TYPE && it.parameterTypes.map { type -> type.name } == listOf("com.dragon.read.pop.IProperties")
            }
            hook(dialog) { null }
            hook(decision) { false }
        }.onFailure { LogUtil.error("软件更新弹窗契约不匹配", it) }
        runCatching {
            require(api != null) { "原生更新服务接口缺失" }
            val service = Class.forName("com.dragon.read.component.biz.impl.update.NsUpdateServiceImpl", false, loader)
            require(api.isAssignableFrom(service)) { "更新服务实现不匹配" }
            for (name in listOf("checkUpdate", "checkSmallUpdate")) {
                val method = service.getDeclaredMethod(name)
                require(method.returnType == Void.TYPE)
                hook(method) { null }
            }
            val forceContract = api.declaredMethods.single {
                it.name == "checkBigForceUpdate" && it.returnType == java.lang.Boolean.TYPE && it.parameterCount == 1
            }
            val force = service.getDeclaredMethod(forceContract.name, *forceContract.parameterTypes)
            require(force.returnType == java.lang.Boolean.TYPE)
            hook(force) { false }
            val gray = api.getDeclaredMethod("getGrayPopup").returnType
            require(api.getDeclaredMethod("getOfficialPopup").returnType == gray)
            val popup = manager.declaredClasses.single { gray.isAssignableFrom(it) && !Modifier.isAbstract(it.modifiers) }
            val popupMethods = popup.declaredMethods.filter { !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 }
            val check = popupMethods.single { it.returnType.name == "io.reactivex.Single" }
            val show = popupMethods.single { it.returnType == Void.TYPE }
            val single = Class.forName("io.reactivex.Single", false, loader)
            val just = single.getDeclaredMethod("just", Any::class.java)
            hook(check) { just.invoke(null, false) }
            hook(show) { null }
        }.onFailure { LogUtil.error("软件更新检查契约不匹配，保留已安装的弹窗保护", it) }
        if (installed == 7) LogUtil.info("软件更新屏蔽已安装 | 检查、异步弹窗判断及展示共 $installed 个入口")
        else LogUtil.warn("软件更新屏蔽仅安装 $installed/7 个入口，不能视为完整成功")
    }
}
