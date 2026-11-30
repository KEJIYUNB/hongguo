package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.database.ContentObserver
import android.os.Bundle
import android.os.SystemClock
import android.provider.Settings
import android.view.OrientationEventListener
import android.view.View
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object AutoFullscreen {
    private val handler get() = Hooks.mainHandler
    private var context: Context? = null
    private var current = WeakReference<Activity>(null)
    private var pendingSource = WeakReference<Activity>(null)
    private var owned = WeakReference<Activity>(null)
    private const val REQUEST_TOKEN = "xyz.kejiyu.hongguo.auto_fullscreen_token"
    private var pendingToken: String? = null
    private var ownedToken: String? = null
    private var ownedTask = -1
    private val nativeDepth = ThreadLocal<Int>()
    private var attemptedHolder = WeakReference<Any>(null)
    private var entry: Method? = null
    private var listener: OrientationEventListener? = null
    private var observer: ContentObserver? = null
    private var listening = false
    private var observing = false
    private var installed = false
    private var pendingAt = -1L
    private var exiting = false
    private var invoking = false
    private val posture = RotationSettler()
    private val controllers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, Boolean>())
    private val settle = Runnable { posture.commit(SystemClock.uptimeMillis())?.let(::applyPosture) }
    private val expire = Runnable { clearPending() }

    private fun supported(): Boolean = when (Hooks.gPkg) {
        TargetNames.CN_PACKAGE -> Hooks.gTargetVersionCode == 74767L
        TargetNames.OVERSEA_PACKAGE -> Hooks.gTargetVersionCode == 74332L
        else -> false
    }

    private fun enabled(): Boolean = AutoFullscreenContract.enabled(
        Hooks.gMasterOn, Hooks.gAutoFullscreenOn,
        context?.let { runCatching { Settings.System.getInt(it.contentResolver, Settings.System.ACCELEROMETER_ROTATION, 0) == 1 }.getOrDefault(false) } == true,
        supported(),
    )

    private fun usable(activity: Activity): Boolean = !activity.isFinishing && !activity.isDestroyed &&
        activity.packageName == Hooks.gPkg && !Hooks.isWindowedMode(activity)

    fun install(application: Application, method: Method?) {
        entry = method?.apply { isAccessible = true }
        if (installed) return
        installed = true
        context = application.applicationContext
        listener = object : OrientationEventListener(application.applicationContext) {
            override fun onOrientationChanged(orientation: Int) {
                handler.removeCallbacks(settle)
                if (!enabled()) return
                val delay = posture.observe(orientation, SystemClock.uptimeMillis()) ?: return
                handler.postDelayed(settle, delay)
            }
        }
        observer = object : ContentObserver(handler) {
            override fun onChange(selfChange: Boolean) { refresh() }
        }
        application.registerComponentCallbacks(object : android.content.ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) { handler.post { refresh() } }
            override fun onLowMemory() {}
        })
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { claim(activity) }
            override fun onActivityResumed(activity: Activity) { resume(activity) }
            override fun onActivityPaused(activity: Activity) {
                if (current.get() === activity) {
                    current.clear()
                    stopListening()
                    stopObserving()
                }
            }
            override fun onActivityDestroyed(activity: Activity) {
                if (owned.get() === activity) {
                    owned.clear()
                    exiting = false
                    if (!activity.isChangingConfigurations) ownedToken = null
                }
                if (pendingSource.get() === activity && !activity.isChangingConfigurations) clearPending()
            }
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
        Hooks.gCurrentActivity?.takeIf { it.hasWindowFocus() }?.let(::resume)
        LogUtil.info("横屏自动全屏：监听已安装 | entry=${method?.toGenericString() ?: "未命中，功能不启用"}")
    }

    fun rememberController(controller: Any?) {
        if (controller != null) controllers[controller] = true
    }

    fun resume(activity: Activity) {
        if (activity.packageName != Hooks.gPkg) return
        current = WeakReference(activity)
        claim(activity)
        refresh()
    }

    private fun claim(activity: Activity) {
        if (activity.javaClass.name != AutoFullscreenContract.LAND_ACTIVITY || !enabled()) return
        val token = activity.intent?.getStringExtra(REQUEST_TOKEN) ?: return
        if (token == ownedToken && activity.taskId == ownedTask) {
            owned = WeakReference(activity)
            exiting = false
            return
        }
        val owner = pendingSource.get() ?: return
        if (token != pendingToken || pendingAt < 0L || SystemClock.uptimeMillis() - pendingAt > 4_000L || owner.taskId != activity.taskId) return
        owned = WeakReference(activity)
        ownedToken = token
        ownedTask = activity.taskId
        posture.clear()
        exiting = false
        clearPending()
        LogUtil.info("横屏自动全屏：已进入原生横屏页 | source=${owner.javaClass.name}")
    }

    fun refresh() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            handler.post { refresh() }
            return
        }
        val activity = current.get()
        val feature = Hooks.gMasterOn && Hooks.gAutoFullscreenOn && supported() && entry != null
        if (!feature) {
            stopListening()
            stopObserving()
            clearPending()
            owned.clear()
            ownedToken = null
            attemptedHolder.clear()
            posture.clear()
            return
        }
        if (activity == null || !usable(activity)) {
            stopListening()
            stopObserving()
            return
        }
        if (!observing) runCatching {
            context!!.contentResolver.registerContentObserver(Settings.System.getUriFor(Settings.System.ACCELEROMETER_ROTATION), false, observer!!)
            observing = true
        }.onFailure { LogUtil.warn("横屏自动全屏：旋转设置监听失败 ${it.javaClass.simpleName}") }
        if (!enabled()) {
            stopListening()
            clearPending()
            posture.clear()
            return
        }
        if (!listening && listener?.canDetectOrientation() == true) {
            listener?.enable()
            listening = true
        }
    }

    private fun stopListening() {
        handler.removeCallbacks(settle)
        posture.cancel()
        if (listening) listener?.disable()
        listening = false
    }

    private fun stopObserving() {
        if (observing) runCatching { context?.contentResolver?.unregisterContentObserver(observer!!) }
        observing = false
    }

    private fun clearPending() {
        handler.removeCallbacks(expire)
        pendingAt = -1L
        pendingToken = null
        pendingSource.clear()
    }

    private fun beginRequest(activity: Activity) {
        pendingSource = WeakReference(activity)
        pendingToken = java.util.UUID.randomUUID().toString()
        pendingAt = SystemClock.uptimeMillis()
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, 4_000L)
    }

    fun skipNativeRequest(controller: Any, sourceName: String?): Boolean {
        rememberController(controller)
        if (sourceName != AutoFullscreenContract.SENSOR_SOURCE || !enabled() || invoking) return false
        val activity = current.get() ?: return false
        if (!usable(activity) || activity.javaClass.name == AutoFullscreenContract.LAND_ACTIVITY) return false
        if (pendingAt >= 0L && SystemClock.uptimeMillis() - pendingAt < 4_000L) return true
        beginRequest(activity)
        Hooks.currentShortVideoHolder()?.first?.let { attemptedHolder = WeakReference(it) }
        return false
    }

    fun <T> nativeRequest(sourceName: String?, action: () -> T): T {
        if (sourceName != AutoFullscreenContract.SENSOR_SOURCE || !enabled()) return action()
        val previous = nativeDepth.get() ?: 0
        nativeDepth.set(previous + 1)
        try {
            return action()
        } finally {
            if (previous == 0) nativeDepth.remove() else nativeDepth.set(previous)
        }
    }

    fun markLaunch(activity: Activity, intent: Intent?) {
        if (!enabled() || pendingSource.get() !== activity || (nativeDepth.get() ?: 0) <= 0 && !invoking) return
        if (intent?.component?.className != AutoFullscreenContract.LAND_ACTIVITY) return
        pendingToken?.let { intent.putExtra(REQUEST_TOKEN, it) }
    }

    private fun applyPosture(direction: RotationPosture) {
        if (!enabled()) return
        val activity = current.get() ?: return
        if (!usable(activity) || !activity.hasWindowFocus()) return
        if (direction == RotationPosture.PORTRAIT) {
            attemptedHolder.clear()
            if (owned.get() !== activity || exiting) return
            exiting = true
            runCatching {
                activity.onBackPressed()
                LogUtil.info("横屏自动全屏：竖起请求退出原生横屏页")
                handler.postDelayed({ if (owned.get() === activity && !activity.isFinishing) exiting = false }, 1_000L)
            }.onFailure {
                exiting = false
                LogUtil.warn("横屏自动全屏：退出失败 ${it.javaClass.simpleName}")
            }
            return
        }
        if (activity.javaClass.name == AutoFullscreenContract.LAND_ACTIVITY || pendingAt >= 0L) return
        val holder = Hooks.currentShortVideoHolder()?.first ?: return
        val root = Hooks.shortVideoHolderRoot(holder) ?: return
        if (!Hooks.isInsideCurrentActivityDecor(root) || attemptedHolder.get() === holder) return
        val data = Hooks.findFieldValue(holder, Hooks.gNames.fullscreenDataField) ?: return
        if (runCatching { data.javaClass.getField("vertical").getBoolean(data) }.getOrDefault(true)) return
        val controller = findController(holder, root) ?: return
        val method = entry ?: return
        attemptedHolder = WeakReference(holder)
        beginRequest(activity)
        invoking = true
        try {
            method.invoke(controller, data, AutoFullscreenContract.SENSOR_SOURCE, direction.orientation)
            LogUtil.info("横屏自动全屏：请求原生全屏 | orientation=${direction.orientation}")
        } catch (error: Throwable) {
            clearPending()
            LogUtil.warn("横屏自动全屏：进入失败 ${error.javaClass.simpleName}")
        } finally {
            invoking = false
        }
    }

    private fun findController(holder: Any, root: View): Any? {
        val type = entry?.declaringClass ?: return null
        val found = LinkedHashSet<Any>()
        var level = listOf(holder)
        val seen = java.util.Collections.newSetFromMap(java.util.IdentityHashMap<Any, Boolean>())
        repeat(3) {
            val next = ArrayList<Any>()
            for (item in level) {
                if (!seen.add(item) || seen.size > 64) continue
                if (type.isInstance(item)) {
                    found += item
                    continue
                }
                for (field in ProfileInspector.fields(item.javaClass)) {
                    if (Modifier.isStatic(field.modifiers) || field.type.isPrimitive || field.type.isEnum) continue
                    val name = field.type.name
                    if (name.startsWith("android.") || name.startsWith("androidx.") || name.startsWith("java.") || name.startsWith("kotlin.") || name.startsWith("io.")) continue
                    runCatching { field.isAccessible = true; field.get(item) }.getOrNull()?.let { next += it }
                }
            }
            level = next
        }
        if (found.size == 1) return found.single()
        val candidates = synchronized(controllers) { controllers.keys.toList() }
        return candidates.filter { candidate ->
            type.isInstance(candidate) && ProfileInspector.fields(candidate.javaClass).any { field ->
                if (Modifier.isStatic(field.modifiers)) return@any false
                val value = runCatching { field.isAccessible = true; field.get(candidate) }.getOrNull()
                if (value === holder) true else if (value is View) {
                    var node: View? = root
                    var match = false
                    repeat(12) {
                        if (node === value) match = true
                        node = node?.parent as? View
                    }
                    match
                } else false
            }
        }.singleOrNull()
    }
}

internal fun Hooks.installAutoFullscreenHooks(module: MainHook, classLoader: ClassLoader) {
    val application = (appCtx as? Application) ?: return
    val type = ProfileInspector.load(gNames.speedController, classLoader)
    val method = type?.let(ProfileInspector::allMethods)?.singleOrNull {
        it.name == gNames.fullscreenEnterMethod && AutoFullscreenContract.isEnterMethod(it)
    }
    if (method != null) runCatching {
        module.hook(method).setId("autoFullscreenNativeEnter").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(Hooker { chain ->
                val source = chain.getArg(1) as? String
                if (AutoFullscreen.skipNativeRequest(chain.thisObject, source)) null else AutoFullscreen.nativeRequest(source) { chain.proceed() }
            })
        type.declaredConstructors.forEachIndexed { index, constructor ->
            module.hook(constructor).setId("autoFullscreenController_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    val result = chain.proceed()
                    AutoFullscreen.rememberController(chain.thisObject)
                    result
                })
        }
    }.onFailure { LogUtil.warn("横屏自动全屏：入口追踪安装失败 ${it.javaClass.simpleName}") }
    runCatching {
        Activity::class.java.declaredMethods.filter {
            it.name == "startActivityForResult" && it.parameterTypes.firstOrNull() == Intent::class.java
        }.forEachIndexed { index, launch ->
            module.hook(launch).setId("autoFullscreenLaunch_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(Hooker { chain ->
                    (chain.thisObject as? Activity)?.let { AutoFullscreen.markLaunch(it, chain.getArg(0) as? Intent) }
                    chain.proceed()
                })
        }
    }.onFailure { LogUtil.warn("横屏自动全屏：启动来源追踪安装失败 ${it.javaClass.simpleName}") }
    AutoFullscreen.install(application, method)
}
