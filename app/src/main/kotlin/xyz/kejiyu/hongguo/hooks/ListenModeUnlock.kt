package xyz.kejiyu.hongguo.hooks

import android.app.Application
import android.content.Context
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object ListenModeUnlock {
    const val PREF = "listen_mode_unlock"
    private const val PACKAGE = "com.phoenix.read"
    private const val CONFIG = "com.dragon.read.component.shortvideo.config.VideoListenModeConfig"
    private const val VIDEO = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData"
    private const val DETAIL = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDetailModel"
    private const val KEEP_ALIVE = 8
    private const val NOTIFICATION_OPT = 4
    private const val RIGHT_ENTRANCE = 4
    private val FIELDS = listOf(
        "supportPugcDerivative", "supportMotionComic", "supportTypes", "rightEntrance", "enableAd",
        "skipBackgroundAd", "keepAlive", "reqRetry", "notificationOpt", "revisitRecord",
    )
    private val installed = ConcurrentHashMap.newKeySet<String>()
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

    private fun accessor(loader: ClassLoader): Method {
        val config = Class.forName(CONFIG, false, loader)
        val hostName = Hooks.gNames.listenModeConfigHost
        val getterName = Hooks.gNames.listenModeConfigGetter
        require(hostName.isNotBlank() && getterName.isNotBlank()) { "听剧配置访问器未自动查询到" }
        val host = Class.forName(hostName, false, loader)
        val getter = host.getDeclaredMethod(getterName).apply { isAccessible = true }
        require(getter.parameterCount == 0 && getter.returnType == config) { "VideoListenModeConfig 访问器签名异常" }
        return getter
    }

    private fun entry(loader: ClassLoader): Method {
        val entryClass = Hooks.gNames.listenModeEntryClass
        val entryMethod = Hooks.gNames.listenModeEntryMethod
        require(entryClass.isNotBlank() && entryMethod.isNotBlank()) { "听剧入口判据未自动查询到" }
        val owner = Class.forName(entryClass, false, loader)
        val video = Class.forName(VIDEO, false, loader)
        val detail = Class.forName(DETAIL, false, loader)
        val matched = owner.declaredMethods.filter {
            it.name == entryMethod && Modifier.isStatic(it.modifiers) &&
                it.returnType == Boolean::class.javaPrimitiveType &&
                it.parameterTypes.contentEquals(arrayOf(video, detail))
        }
        require(matched.size == 1) { "听剧入口判据方法数量异常 | found=${matched.size}" }
        return matched[0].apply { isAccessible = true }
    }

    private fun patch(original: Any, ctor: Constructor<*>, order: List<Field>): Any {
        val values = order.map { it.get(original) }
        val originalTypes = values[2] as? IntArray ?: IntArray(0)
        val types = if (originalTypes.contains(-1)) originalTypes else originalTypes + -1
        val rightEntrance = (values[3] as? Int ?: 0) or RIGHT_ENTRANCE
        val enableAd = values[4] as? Boolean ?: false
        val keepAlive = (values[6] as? Int ?: 0) or KEEP_ALIVE
        val reqRetry = values[7] as? Int ?: 0
        val notificationOpt = (values[8] as? Int ?: 0) or NOTIFICATION_OPT
        val revisitRecord = values[9] as? Int ?: 0
        return ctor.newInstance(true, true, types, rightEntrance, enableAd, true, keepAlive, reqRetry, notificationOpt, revisitRecord)
    }

    fun install(module: MainHook, loader: ClassLoader, pkg: String, process: String) {
        if (pkg != PACKAGE || process != pkg || Application.getProcessName() != process) return
        val key = "$pkg@${System.identityHashCode(loader)}"
        if (!installed.add(key)) return
        val handles = ArrayList<XposedInterface.HookHandle>()
        val ready = AtomicBoolean(false)
        val failed = AtomicBoolean(false)
        try {
            val getter = accessor(loader)
            val configClass = getter.returnType
            val boolType = Boolean::class.javaPrimitiveType ?: error("Boolean primitive type unavailable")
            val intType = Int::class.javaPrimitiveType ?: error("Int primitive type unavailable")
            val ctor = configClass.getDeclaredConstructor(
                boolType, boolType, IntArray::class.java, intType,
                boolType, boolType, intType, intType, intType, intType,
            )
            ctor.isAccessible = true
            val order = FIELDS.map { name -> configClass.getDeclaredField(name).apply { isAccessible = true } }
            val check = entry(loader)
            handles += module.hook(getter).setId("listenModeUnlock_config")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val original = chain.proceed()
                    if (!ready.get() || !active() || original == null) {
                        original
                    } else {
                        runCatching { patch(original, ctor, order) }.getOrElse { error ->
                            if (failed.compareAndSet(false, true)) {
                                LogUtil.warn("后台听剧配置改写失败，保留原生值 | ${error.javaClass.simpleName}: ${error.message}")
                            }
                            original
                        }
                    }
                })
            handles += module.hook(check).setId("listenModeUnlock_entry")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (ready.get() && active()) true else chain.proceed()
                })
            ready.set(true)
            available = true
            LogUtil.info("后台听剧已安装 | package=$pkg | 运行时签名校验通过 | hooks=${handles.size} | 默认关闭，本开关单独控制")
        } catch (error: Throwable) {
            ready.set(false)
            available = false
            handles.forEach { runCatching { it.unhook() } }
            installed.remove(key)
            LogUtil.warn("后台听剧未安装，保留原生行为 | ${error.javaClass.simpleName}: ${error.message}")
        }
    }
}
