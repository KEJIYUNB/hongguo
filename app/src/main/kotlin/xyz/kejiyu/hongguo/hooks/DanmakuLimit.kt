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

    private val publishing = ThreadLocal<Int>()

    private fun inPublisher(chain: XposedInterface.Chain): Any? {
        val previous = publishing.get()
        publishing.set((previous ?: 0) + 1)
        return try { chain.proceed() } finally {
            if (previous == null) publishing.remove() else publishing.set(previous)
        }
    }

    private fun installKmp(module: MainHook, loader: ClassLoader) {
        val factoryName = Hooks.gNames.danmakuFactoryClass.ifBlank { "mp2.a" }
        val factoryMethod = Hooks.gNames.danmakuFactoryMethod.ifBlank { "a" }
        val settings = Class.forName("bx2.d1", false, loader)
        val model = Class.forName("com.dragon.community.kmp_video_danmaku.publish.a", false, loader)
        val factory = Class.forName(factoryName, false, loader)
        val maximum = settings.getDeclaredMethod("k").apply {
            require(returnType == Integer.TYPE && java.lang.reflect.Modifier.isStatic(modifiers))
        }
        require(model.superclass.name == "com.dragon.community.kmp.publish.ui.l3")
        require(model.getDeclaredField("N").type == Integer.TYPE && model.superclass.getDeclaredField("b").type == Integer.TYPE)
        val constructor = model.declaredConstructors.single()
        val messages = factory.getDeclaredMethod(factoryMethod).apply {
            require(returnType.name == "com.dragon.community.kmp_video_danmaku.publish.k" &&
                java.lang.reflect.Modifier.isStatic(modifiers))
        }
        module.hook(constructor).setId("danmakuKmpPublisherScope")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { inPublisher(it) })
        module.hook(messages).setId("danmakuKmpMessageScope")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { inPublisher(it) })
        module.hook(maximum).setId("danmakuKmpMaxLength")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                val original = chain.proceed() as Int
                if (Hooks.gMasterOn && enabled && (publishing.get() ?: 0) > 0) maxOf(MAX_LENGTH, original) else original
            })
        for (caller in listOf<java.lang.reflect.Executable>(constructor, messages)) {
            runCatching {
                if (!module.deoptimize(caller)) LogUtil.warn("弹幕输入调用方去优化未生效 | method=${caller.name}")
            }.onFailure { LogUtil.warn("弹幕输入调用方去优化失败 | ${it.javaClass.simpleName}") }
        }
        LogUtil.info("弹幕输入长度开关已接入 | KMP 75117 | 本地输入上限=$MAX_LENGTH | 重新打开输入框生效 | 不修改服务端校验")
    }

    fun install(module: MainHook, loader: ClassLoader, pkg: String) {
        if (pkg == TargetNames.CN_PACKAGE && Hooks.gTargetVersionCode == CnHost.CODE) {
            runCatching { installKmp(module, loader) }
                .onFailure { LogUtil.warn("KMP 弹幕输入长度接入未完成，保留原生长度 | ${it.javaClass.simpleName}") }
            return
        }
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
