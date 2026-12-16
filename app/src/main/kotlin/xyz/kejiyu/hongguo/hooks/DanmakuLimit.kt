package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object DanmakuLimit {
    const val PREF = "danmaku_input_unlimited"
    private const val MAX_LENGTH = 10000
    @Volatile var enabled = true

    private fun hookInt(module: MainHook, owner: Class<*>, methodName: String, hookId: String): Boolean {
        val method = runCatching { owner.getDeclaredMethod(methodName) }.getOrNull() ?: return false
        if (method.returnType != Int::class.javaPrimitiveType || java.lang.reflect.Modifier.isStatic(method.modifiers)) return false
        module.hook(method).setId(hookId)
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                if (Hooks.gMasterOn && enabled) MAX_LENGTH else chain.proceed()
            })
        return true
    }

    private fun hookLegacyInt(module: MainHook, loader: ClassLoader, className: String, methodName: String, hookId: String): Boolean {
        val owner = runCatching { Class.forName(className, false, loader) }.getOrNull() ?: return false
        return hookInt(module, owner, methodName, hookId)
    }

    fun install(module: MainHook, loader: ClassLoader, pkg: String) {
        val hooked = ArrayList<String>()
        runCatching {
            val config = Class.forName("com.dragon.read.base.ssconfig.template.VideoDanmakuLibraConfig", false, loader)
            if (hookInt(module, config, "a", "danmakuMaxLengthConfig")) hooked.add("${config.name}.a")
        }.onFailure { LogUtil.warn("弹幕长度配置未接入: ${it.javaClass.simpleName}") }
        runCatching {
            val dialog = Class.forName("com.dragon.community.impl.danmaku.publish.d", false, loader)
            if (hookInt(module, dialog, "u", "danmakuMaxLengthDialog")) hooked.add("${dialog.name}.u")
        }.onFailure { LogUtil.warn("弹幕发布框未接入: ${it.javaClass.simpleName}") }
        if (hooked.isEmpty()) {
            when {
                pkg == TargetNames.CN_PACKAGE && Hooks.gTargetVersionCode == 74767L ->
                    if (hookLegacyInt(module, loader, "c37.a", "d", "danmakuPublishMaxLength")) hooked.add("c37.a.d")
                pkg == TargetNames.OVERSEA_PACKAGE && Hooks.gTargetVersionCode == 74332L ->
                    if (hookLegacyInt(module, loader, "qo6.a", "d", "danmakuPublishMaxLength")) hooked.add("qo6.a.d")
            }
        }
        if (hooked.isEmpty()) LogUtil.error("弹幕发布框未适配，保留原生长度", null)
        else LogUtil.info("弹幕输入长度开关已接入 | ${hooked.joinToString()}")
    }
}
