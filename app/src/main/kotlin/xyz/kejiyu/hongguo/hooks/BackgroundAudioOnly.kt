package xyz.kejiyu.hongguo.hooks

import android.app.Application
import android.content.Context
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.WeakHashMap
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object BackgroundAudioOnly {
    const val PREF = "background_audio_only"
    private const val PACKAGE = "com.phoenix.read"
    private const val ENGINE = "com.ss.ttvideoengine.TTVideoEngine"
    private const val RADIO_OPTION = 0x1e0
    private val installed = ConcurrentHashMap.newKeySet<String>()
    private val lock = Any()
    private val engines = WeakHashMap<Any, Boolean>()
    private val forced = WeakHashMap<Any, Boolean>()
    private val applying = ThreadLocal<Boolean>()
    @Volatile private var foreground = true
    @Volatile private var radio: Method? = null
    @Volatile private var available = false
    @Volatile var enabled = false

    internal fun active(): Boolean {
        if (Hooks.gPkg != PACKAGE) return false
        if (Hooks.gPrefs == null) {
            val context = runCatching {
                Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
            }.getOrNull() ?: return false
            if (context.packageName != PACKAGE) return false
            Hooks.initPrefs(context)
        }
        return Hooks.gMasterOn && enabled && available
    }

    private fun remember(engine: Any): Int = synchronized(lock) {
        if (engines.containsKey(engine)) -1 else {
            engines[engine] = true
            engines.size
        }
    }

    private fun switchRadio(engine: Any, value: Boolean): Boolean {
        val target = radio ?: return false
        if (applying.get() == true) return false
        applying.set(true)
        return try {
            target.invoke(engine, value)
            true
        } catch (_: Throwable) {
            false
        } finally {
            applying.set(false)
        }
    }

    private fun snapshot(): List<Any> = synchronized(lock) { engines.keys.toList() }

    private fun takeForced(): List<Any> = synchronized(lock) {
        val list = forced.keys.toList()
        forced.clear()
        list
    }

    internal fun onBackground() {
        if (!active()) {
            LogUtil.info("后台只播音频跳过 | enabled=$enabled | master=${Hooks.gMasterOn} | installed=$available | engines=${snapshot().size}")
            return
        }
        foreground = false
        val all = snapshot()
        var count = 0
        for (engine in all) {
            if (switchRadio(engine, true)) {
                synchronized(lock) { forced[engine] = true }
                count++
            }
        }
        LogUtil.info("后台只播音频已生效 | engines=${all.size} | radio=$count")
    }

    internal fun onForeground() {
        foreground = true
        restore(takeForced(), "后台只播音频已恢复画面")
    }

    internal fun release() {
        restore(takeForced(), "后台只播音频已停用并恢复画面")
    }

    internal fun setEnabled(value: Boolean) {
        enabled = value
        LogUtil.info("后台只播音频开关 | enabled=$value | master=${Hooks.gMasterOn} | installed=$available | engines=${snapshot().size}")
        if (!value) release()
    }

    private fun restore(targets: List<Any>, message: String) {
        if (targets.isEmpty()) return
        var count = 0
        for (engine in targets) if (switchRadio(engine, false)) count++
        LogUtil.info("$message | engines=$count")
    }

    fun install(module: MainHook, loader: ClassLoader, pkg: String, process: String) {
        if (pkg != PACKAGE || process != pkg || Application.getProcessName() != process) return
        val key = "$pkg@${System.identityHashCode(loader)}"
        if (!installed.add(key)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        val ready = AtomicBoolean(false)
        try {
            val engine = Class.forName(ENGINE, false, loader)
            val intType = Int::class.javaPrimitiveType ?: error("Int primitive type unavailable")
            val boolType = Boolean::class.javaPrimitiveType ?: error("Boolean primitive type unavailable")
            val option = engine.getDeclaredMethod("setIntOption", intType, intType)
            val mode = engine.getDeclaredMethod("setRadioMode", boolType)
            require(option.returnType == Void.TYPE) { "TTVideoEngine.setIntOption 签名异常" }
            require(mode.returnType == Void.TYPE) { "TTVideoEngine.setRadioMode 签名异常" }
            mode.isAccessible = true
            handles += module.hook(option).setId("backgroundAudioOnly_option")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val instance = chain.thisObject
                    if (instance == null) {
                        chain.proceed()
                    } else {
                        val optionId = chain.getArg(0) as? Int
                        val total = remember(instance)
                        val result = chain.proceed()
                        if (total > 0) LogUtil.info("后台只播音频已捕获引擎 | total=$total | foreground=$foreground | option=$optionId")
                        if (!foreground && ready.get() && active()) {
                            val already = synchronized(lock) { forced.containsKey(instance) }
                            if (!already || optionId == RADIO_OPTION) {
                                if (switchRadio(instance, true)) synchronized(lock) { forced[instance] = true }
                            }
                        }
                        result
                    }
                })
            radio = mode
            ready.set(true)
            available = true
            LogUtil.info("后台只播音频已安装 | package=$pkg | 运行时签名校验通过 | hooks=${handles.size} | 默认关闭，本开关单独控制")
        } catch (error: Throwable) {
            ready.set(false)
            available = false
            radio = null
            handles.forEach { runCatching { it.unhook() } }
            installed.remove(key)
            LogUtil.warn("后台只播音频未安装，保留原生行为 | ${error.javaClass.simpleName}: ${error.message}")
        }
    }
}
