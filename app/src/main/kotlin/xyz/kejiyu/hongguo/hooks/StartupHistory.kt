package xyz.kejiyu.hongguo.hooks

import android.app.Application
import android.content.Context
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object StartupHistory {
    const val PREF = "startup_pause_without_recent_history"
    private const val MANAGER = "com.dragon.read.component.shortvideo.impl.videorecod.RecordDataManager"
    private const val DATA = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData"
    private val installed = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    @Volatile var enabled = false
    @Volatile private var skipped = 0L

    private fun settingsReady(): Boolean {
        if (Hooks.gPrefs != null) return true
        val app = runCatching {
            Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
        }.getOrNull() ?: return false
        Hooks.initPrefs(app)
        return Hooks.gPrefs != null
    }

    internal fun suppress(): Boolean = settingsReady() && enabled && StartupPlaybackBlock.holding() &&
        (Hooks.gPkg == "com.phoenix.read" && Hooks.gTargetVersionCode == CnHost.CODE ||
            Hooks.gPkg == "com.phoenix.read.oversea.gp" && Hooks.gTargetVersionCode == 74332L)

    fun install(module: MainHook, loader: ClassLoader, pkg: String) {
        if (Application.getProcessName() != pkg || pkg !in setOf("com.phoenix.read", "com.phoenix.read.oversea.gp")) return
        val key = "$pkg@${System.identityHashCode(loader)}"
        if (!installed.add(key)) return
        try {
            val type = Class.forName(MANAGER, false, loader)
            val pause = type.declaredMethods.single {
                it.name == "insertVideoRecordOnPause" && !Modifier.isStatic(it.modifiers) &&
                    it.returnType == Void.TYPE && it.parameterCount == 1
            }
            val source = pause.parameterTypes.single()
            require(source.isInterface)
            val provider = source.methods.single { it.name == "getDataProvider" && it.parameterCount == 0 }.returnType
            require(provider.methods.single { it.name == "getVideoData" && it.parameterCount == 0 }.returnType.name == DATA)
            val play = type.getDeclaredMethod("insertVideoRecordOnPlay", source, Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType)
            require(!Modifier.isStatic(play.modifiers) && play.returnType == Void.TYPE)
            for (method in listOf(play, pause)) {
                module.hook(method).setId("startupHistory_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        if (!suppress()) chain.proceed()
                        else {
                            val count = ++skipped
                            if (count <= 3L) LogUtil.info("启动暂停未写入最近观看 | entry=${method.name} | count=$count")
                            null
                        }
                    })
            }
            LogUtil.info("启动暂停最近观看保护已安装 | manager=$MANAGER | entries=play,pause | package=$pkg")
        } catch (error: Throwable) {
            installed.remove(key)
            LogUtil.warn("启动暂停最近观看保护未安装 | ${error.javaClass.simpleName}: ${error.message}")
        }
    }
}
