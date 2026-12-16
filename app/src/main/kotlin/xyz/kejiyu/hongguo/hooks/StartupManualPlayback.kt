package xyz.kejiyu.hongguo.hooks

import android.content.Context
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object StartupManualPlayback {
    private const val ARGS = "com.dragon.read.component.shortvideo.api.model.ShortSeriesLaunchArgs"
    private val installed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()

    fun install(module: MainHook, loader: ClassLoader, pkg: String, process: String) {
        if (process != pkg) return
        val key = "$pkg@${System.identityHashCode(loader)}"
        if (!installed.add(key)) return
        try {
            val type = Class.forName(ARGS, false, loader)
            val service = Class.forName("com.dragon.read.component.shortvideo.impl.NsShortVideoImpl", false, loader)
            val context = type.getDeclaredField("context").apply { isAccessible = true }
            val series = type.getDeclaredField("seriesId").apply { isAccessible = true }
            val auto = type.getDeclaredField("isAutoEnter").apply { isAccessible = true }
            val recorder = type.getDeclaredField("pageRecorder").apply { isAccessible = true }
            val param = recorder.type.getMethod("getParam", String::class.java)
            require(context.type == Context::class.java && series.type == String::class.java && auto.type == Boolean::class.javaPrimitiveType)
            val method = service.getDeclaredMethod("openShortSeriesActivity", type)
            require(method.returnType == Void.TYPE)
            module.hook(method).setId("startupExplicitSeriesLaunch")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    runCatching {
                        val args = chain.getArg(0) ?: return@runCatching
                        val ctx = context.get(args) as? Context ?: return@runCatching
                        val version = ctx.packageManager.getPackageInfo(pkg, 0).longVersionCode
                        val supported = pkg == "com.phoenix.read" && version == CnHost.CODE ||
                            pkg == "com.phoenix.read.oversea.gp" && version == 74332L
                        if (supported && ctx.packageName == pkg && !auto.getBoolean(args) &&
                            !(series.get(args) as? String).isNullOrBlank() &&
                            recorder.get(args)?.let { param.invoke(it, "play_type") } == "click") {
                            StartupPlaybackBlock.releaseForManualPlayback("原生主动点击打开短剧，包含最近历史入口")
                        }
                    }.onFailure { LogUtil.warn("启动暂停主动播放识别失败 | ${it.javaClass.simpleName}: ${it.message}") }
                    chain.proceed()
                })
            LogUtil.info("启动暂停主动播放入口已安装 | package=$pkg")
        } catch (error: Throwable) {
            installed.remove(key)
            LogUtil.warn("启动暂停主动播放入口未安装 | ${error.javaClass.simpleName}: ${error.message}")
        }
    }
}
