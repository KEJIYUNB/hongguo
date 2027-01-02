package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Application
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.SystemClock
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
    private var current = WeakReference<Activity>(null)
    private var pendingSource = WeakReference<Activity>(null)
    private var owned = WeakReference<Activity>(null)
    private const val REQUEST_TOKEN = "xyz.kejiyu.hongguo.auto_fullscreen_token"
    private var pendingToken: String? = null
    private var ownedToken: String? = null
    private var ownedTask = -1
    private var pendingDirection: RotationPosture? = null
    private var sourceOrientation: Int? = null
    private var ownedDirection: RotationPosture? = null
    private var nativeOrientation: Int? = null
    private var flipPage = WeakReference<Activity>(null)
    private var flipOriginal: Int? = null
    private var flipDirection: RotationPosture? = null
    private var manualSource = WeakReference<Activity>(null)
    private var manualSourceOrientation: Int? = null
    private val restoreManualSourceTask = Runnable { restoreManualSource() }
    private val nativeDepth = ThreadLocal<Int>()
    private var attemptedHolder = WeakReference<Any>(null)
    private var attemptedData = WeakReference<Any>(kotlin.run { null })
    private var requestHolder = WeakReference<Any>(kotlin.run { null })
    private var requestData = WeakReference<Any>(kotlin.run { null })
    private var requestLaunched = false
    private var recoveryDirection: RotationPosture? = kotlin.run { null }
    private var recoveryUntil = 0L
    private var recoveryChecks = 0
    private var recoveryCalls = 0
    private var recoveryReason = ""
    private var recoveryStartedAt = 0L
    private var entry: Method? = null
    private var listener: AutoFullscreenSensor? = null
    private var sensorContext: Context? = kotlin.run { null }
    private var listening = false
    private var installed = false
    private var pendingAt = -1L
    private var exiting = false
    private var invoking = false
    private val posture = RotationSettler()
    private val controllers = java.util.Collections.synchronizedMap(java.util.WeakHashMap<Any, Boolean>())
    private val settle = Runnable { posture.commit(SystemClock.uptimeMillis())?.let(::beginRecovery) }
    private val retry = Runnable { recover() }
    private val expire = Runnable {
        val launched = requestLaunched
        clearPending()
        if (!launched) {
            attemptedHolder.clear()
            attemptedData.clear()
            deferRecovery("native_no_launch")
        }
    }

    private fun stopRecovery() {
        handler.removeCallbacks(retry)
        recoveryDirection = null
    }

    private fun beginRecovery(direction: RotationPosture) {
        stopRecovery()
        recoveryDirection = direction
        recoveryStartedAt = SystemClock.uptimeMillis()
        recoveryUntil = recoveryStartedAt + 3_000L
        recoveryChecks = 0
        recoveryCalls = 0
        recoveryReason = ""
        LogUtil.info("横屏自动全屏：方向已稳定 | direction=$direction")
        recover()
    }

    private fun deferRecovery(reason: String) {
        handler.removeCallbacks(retry)
        if (recoveryDirection == null) return
        if (reason != recoveryReason) {
            recoveryReason = reason
            LogUtil.info("横屏自动全屏：等待条件恢复 | reason=$reason | calls=$recoveryCalls")
        }
        if (SystemClock.uptimeMillis() + 250L <= recoveryUntil && recoveryChecks < 14 && recoveryCalls < 4) {
            handler.postDelayed(retry, 250L)
        } else {
            LogUtil.info("横屏自动全屏：本次方向重试结束 | reason=$reason | calls=$recoveryCalls")
            stopRecovery()
        }
    }

    private fun recover() {
        val direction = recoveryDirection ?: return
        val now = SystemClock.uptimeMillis()
        if (!active() || !listening || now > recoveryUntil || posture.current(now) != direction) {
            stopRecovery()
            return
        }
        recoveryChecks++
        applyPosture(direction)
    }

    private fun supported(): Boolean = when (Hooks.gPkg) {
        TargetNames.CN_PACKAGE -> Hooks.gTargetVersionCode == CnHost.CODE
        TargetNames.OVERSEA_PACKAGE -> Hooks.gTargetVersionCode == 74332L
        else -> false
    }

    private fun gravityOn(): Boolean = AutoFullscreenContract.enabled(
        Hooks.gMasterOn, Hooks.gAutoFullscreenOn, supported(),
    )

    private fun flipOn(): Boolean = AutoFullscreenContract.enabled(
        Hooks.gMasterOn, Hooks.gLandscapeFlipOn, supported(),
    )

    private fun gravityFeature(): Boolean = gravityOn() && entry != null

    private fun isLandPage(activity: Activity?): Boolean =
        activity?.javaClass?.name == AutoFullscreenContract.LAND_ACTIVITY

    private fun flipFeature(activity: Activity?): Boolean = flipOn() && isLandPage(activity)

    private fun active(): Boolean = gravityFeature() || flipFeature(current.get())

    private fun usable(activity: Activity): Boolean = !activity.isFinishing && !activity.isDestroyed &&
        activity.packageName == Hooks.gPkg && !activity.isInMultiWindowMode && !activity.isInPictureInPictureMode

    private fun stopFor(reason: String) {
        LogUtil.info("横屏自动全屏：本次方向停止 | reason=$reason | activity=${current.get()?.javaClass?.name} | calls=$recoveryCalls")
        stopRecovery()
    }

    fun install(application: Application, method: Method?) {
        entry = method?.apply { isAccessible = true }
        if (installed) return
        installed = true
        sensorContext = application.applicationContext
        application.registerComponentCallbacks(object : android.content.ComponentCallbacks {
            override fun onConfigurationChanged(newConfig: android.content.res.Configuration) { handler.post { refresh() } }
            override fun onLowMemory() {}
        })
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityPreCreated(activity: Activity, savedInstanceState: Bundle?) { claim(activity); preapplyLandscapeFlip(activity) }
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { claim(activity); preapplyLandscapeFlip(activity) }
            override fun onActivityResumed(activity: Activity) { resume(activity) }
            override fun onActivityPaused(activity: Activity) {
                if (current.get() === activity) {
                    current.clear()
                    stopListening()
                }
            }
            override fun onActivityDestroyed(activity: Activity) {
                if (owned.get() === activity) {
                    owned.clear()
                    exiting = false
                    if (!activity.isChangingConfigurations) {
                        ownedToken = null
                        ownedDirection = null
                        nativeOrientation = null
                    }
                }
                if (flipPage.get() === activity) {
                    flipPage.clear()
                    flipOriginal = null
                    flipDirection = null
                }
                if (pendingSource.get() === activity && !activity.isChangingConfigurations) clearPending()
            }
            override fun onActivityStarted(activity: Activity) {}
            override fun onActivityStopped(activity: Activity) {}
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        })
        Hooks.gCurrentActivity?.takeIf { it.hasWindowFocus() || Hooks.gUiActive }?.let(::resume)
        LogUtil.info("横屏自动全屏：监听已安装 | entry=${method?.toGenericString() ?: "未命中，功能不启用"}")
    }

    private fun newListener(context: Context): AutoFullscreenSensor {
        val startedAt = SystemClock.uptimeMillis()
        var firstEvent = true
        return AutoFullscreenSensor(context, handler) { orientation ->
            handler.removeCallbacks(settle)
            if (active()) {
                val now = SystemClock.uptimeMillis()
                if (firstEvent) {
                    firstEvent = false
                    LogUtil.info("横屏自动全屏：首个方向结果 | after=${now - startedAt}ms | angle=$orientation | activity=${current.get()?.javaClass?.name}")
                }
                val delay = posture.observe(orientation, now)
                if (posture.current(now) != recoveryDirection) stopRecovery()
                if (delay != null) handler.postDelayed(settle, delay)
            }
        }
    }

    fun rememberController(controller: Any?) {
        if (controller != null) controllers[controller] = true
    }

    fun resume(activity: Activity) {
        if (!installed || activity.packageName != Hooks.gPkg) return
        if (current.get() !== activity) {
            posture.clear()
            LogUtil.info("横屏自动全屏：前台会话已接通 | activity=${activity.javaClass.name} | focus=${activity.hasWindowFocus()} | ui=${Hooks.gUiActive}")
        }
        current = WeakReference(activity)
        claim(activity)
        refresh()
    }

    private fun orientOwned(activity: Activity, direction: RotationPosture?) {
        if (direction == null || direction == RotationPosture.PORTRAIT || owned.get() !== activity ||
            exiting || !usable(activity)) return
        ownedDirection = direction
        runCatching {
            val original = activity.requestedOrientation
            if (nativeOrientation == null) nativeOrientation = original
            if (original != direction.orientation) activity.requestedOrientation = direction.orientation
        }.onFailure { LogUtil.warn("横屏自动全屏：方向切换失败 ${it.javaClass.simpleName}") }
    }

    private fun fixedFlipDirection(): Int? {
        val direction = Hooks.gLandscapeFlipDirection
        return direction.takeIf {
            it == RotationPosture.LANDSCAPE.orientation || it == RotationPosture.REVERSE_LANDSCAPE.orientation
        }
    }

    private fun applyLandscapeFlipTarget(activity: Activity, orientation: Int) {
        val target = when (orientation) {
            RotationPosture.LANDSCAPE.orientation -> RotationPosture.LANDSCAPE
            RotationPosture.REVERSE_LANDSCAPE.orientation -> RotationPosture.REVERSE_LANDSCAPE
            else -> return
        }
        runCatching {
            if (flipPage.get() !== activity) {
                flipPage = WeakReference(activity)
                flipOriginal = activity.requestedOrientation
                flipDirection = null
            } else if (flipOriginal == null) {
                flipOriginal = activity.requestedOrientation
            }
            flipDirection = target
            if (activity.requestedOrientation != target.orientation) {
                val before = activity.requestedOrientation
                activity.requestedOrientation = target.orientation
                LogUtil.info("横屏翻转：切换横屏方向 | direction=$target | from=$before | activity=${activity.javaClass.name}")
            }
        }.onFailure { LogUtil.warn("横屏翻转：方向切换失败 ${it.javaClass.simpleName}") }
    }

    private fun applyLandscapeFlip(activity: Activity, direction: RotationPosture) {
        if (!isLandPage(activity) || !flipOn()) return
        val fixed = fixedFlipDirection()
        if (fixed == null && direction == RotationPosture.PORTRAIT) return
        applyLandscapeFlipTarget(activity, fixed ?: direction.orientation)
    }

    private fun restoreLandscapeFlip() {
        val page = flipPage.get()
        val original = flipOriginal
        if (page != null && original != null && !page.isFinishing && !page.isDestroyed) runCatching {
            val currentOrientation = page.requestedOrientation
            if (currentOrientation == flipDirection?.orientation && currentOrientation != original) page.requestedOrientation = original
        }.onFailure { LogUtil.warn("横屏翻转：恢复原生方向失败 ${it.javaClass.simpleName}") }
        flipOriginal = null
        flipDirection = null
        flipPage.clear()
    }

    private fun prepareManualLandscapeFlip(activity: Activity) {
        if (!flipOn() || isLandPage(activity) || !usable(activity)) return
        val fixed = fixedFlipDirection() ?: return
        runCatching {
            if (manualSource.get() !== activity) {
                manualSource = WeakReference(activity)
                manualSourceOrientation = activity.requestedOrientation
            }
            val original = manualSourceOrientation
            if (activity.requestedOrientation != fixed) activity.requestedOrientation = fixed
            handler.removeCallbacks(restoreManualSourceTask)
            handler.postDelayed(restoreManualSourceTask, 1_500L)
            LogUtil.info("横屏翻转：预设来源页方向 | direction=$fixed | original=$original | activity=${activity.javaClass.name}")
        }.onFailure { LogUtil.warn("横屏翻转：预设来源页方向失败 ${it.javaClass.simpleName}") }
    }

    private fun preapplyLandscapeFlip(activity: Activity) {
        if (!isLandPage(activity)) return
        restoreManualSource()
        if (!flipOn()) return
        val fixed = fixedFlipDirection() ?: return
        if (owned.get() === activity) return
        applyLandscapeFlipTarget(activity, fixed)
        LogUtil.info("横屏翻转：横屏页 onCreate 前预设 | direction=$fixed | activity=${activity.javaClass.name}")
    }

    private fun restoreManualSource() {
        handler.removeCallbacks(restoreManualSourceTask)
        val source = manualSource.get()
        val original = manualSourceOrientation
        manualSource.clear()
        manualSourceOrientation = null
        if (source != null && original != null && !source.isFinishing && !source.isDestroyed) runCatching {
            val currentOrientation = source.requestedOrientation
            if (currentOrientation == RotationPosture.LANDSCAPE.orientation || currentOrientation == RotationPosture.REVERSE_LANDSCAPE.orientation)
                source.requestedOrientation = original
        }.onFailure { LogUtil.warn("横屏翻转：来源页方向恢复失败 ${it.javaClass.simpleName}") }
    }

    private fun claim(activity: Activity) {
        if (activity.javaClass.name != AutoFullscreenContract.LAND_ACTIVITY || !gravityOn()) return
        val token = activity.intent?.getStringExtra(REQUEST_TOKEN) ?: return
        if (token == ownedToken && activity.taskId == ownedTask) {
            owned = WeakReference(activity)
            exiting = false
            orientOwned(activity, ownedDirection)
            return
        }
        val owner = pendingSource.get() ?: return
        if (token != pendingToken || pendingAt < 0L || SystemClock.uptimeMillis() - pendingAt > 4_000L || owner.taskId != activity.taskId) return
        owned = WeakReference(activity)
        ownedToken = token
        ownedTask = activity.taskId
        attemptedHolder = requestHolder
        attemptedData = requestData
        stopRecovery()
        posture.clear()
        exiting = false
        nativeOrientation = null
        ownedDirection = null
        orientOwned(activity, pendingDirection)
        clearPending()
        LogUtil.info("横屏自动全屏：已进入原生横屏页 | source=${owner.javaClass.name}")
    }

    fun refresh() {
        if (android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) {
            handler.post { refresh() }
            return
        }
        val activity = current.get()
        val gravity = gravityFeature()
        val flip = flipFeature(activity)
        if (!gravity) {
            clearPending()
            val page = owned.get()
            val original = nativeOrientation
            if (page != null && original != null && !page.isFinishing && !page.isDestroyed) runCatching {
                val currentOrientation = page.requestedOrientation
                if (currentOrientation == ownedDirection?.orientation && currentOrientation != original) page.requestedOrientation = original
            }.onFailure { LogUtil.warn("横屏自动全屏：恢复原生方向失败 ${it.javaClass.simpleName}") }
            nativeOrientation = null
            ownedDirection = null
            owned.clear()
            ownedToken = null
            attemptedHolder.clear()
            attemptedData.clear()
            if (!flip) posture.clear()
        }
        if (!flip) restoreLandscapeFlip()
        val fixed = if (flip) fixedFlipDirection() else null
        if (flip && activity != null && isLandPage(activity)) restoreManualSource()
        if (flip && fixed != null && activity != null && usable(activity)) applyLandscapeFlipTarget(activity, fixed)
        if (!gravity && !(flip && fixed == null)) {
            stopListening()
            return
        }
        if (activity == null || !usable(activity)) {
            if (listening) LogUtil.info("横屏自动全屏：暂停监听 | activity=${activity?.javaClass?.name} | multi=${activity?.isInMultiWindowMode} | pip=${activity?.isInPictureInPictureMode}")
            stopListening()
            return
        }
        if (!listening) {
            val context = sensorContext ?: return
            val sensor = newListener(context)
            if (!sensor.start(activity.hasWindowFocus())) return
            listener = sensor
            listening = true
        } else if (activity.hasWindowFocus()) {
            if (listener?.onFocus() != true) stopListening()
        }
    }

    private fun stopListening() {
        handler.removeCallbacks(settle)
        stopRecovery()
        posture.clear()
        listener?.stop()
        listener = null
        listening = false
    }

    private fun prepareReverseLaunch(activity: Activity) {
        if (pendingDirection != RotationPosture.REVERSE_LANDSCAPE || sourceOrientation != null ||
            !usable(activity) || !activity.hasWindowFocus()) return
        runCatching {
            val original = activity.requestedOrientation
            if (original == RotationPosture.REVERSE_LANDSCAPE.orientation) return
            sourceOrientation = original
            activity.requestedOrientation = RotationPosture.REVERSE_LANDSCAPE.orientation
        }.onFailure { LogUtil.warn("横屏自动全屏：预设右转方向失败 ${it.javaClass.simpleName}") }
    }

    private fun clearPending() {
        handler.removeCallbacks(expire)
        val original = sourceOrientation
        val source = pendingSource.get()
        sourceOrientation = null
        if (original != null && source != null && !source.isFinishing && !source.isDestroyed) runCatching {
            if (source.requestedOrientation == RotationPosture.REVERSE_LANDSCAPE.orientation) source.requestedOrientation = original
        }.onFailure { LogUtil.warn("横屏自动全屏：来源页方向恢复失败 ${it.javaClass.simpleName}") }
        pendingAt = -1L
        pendingToken = null
        pendingDirection = null
        pendingSource.clear()
        requestHolder = WeakReference<Any>(kotlin.run { null })
        requestData = WeakReference<Any>(kotlin.run { null })
        requestLaunched = false
    }

    private fun beginRequest(activity: Activity) {
        if (pendingAt >= 0L) clearPending()
        pendingSource = WeakReference(activity)
        pendingToken = java.util.UUID.randomUUID().toString()
        pendingAt = SystemClock.uptimeMillis()
        pendingDirection = posture.current(pendingAt) ?: posture.candidate?.takeIf { it == RotationPosture.REVERSE_LANDSCAPE }
        val holder = Hooks.currentShortVideoHolder()?.first
        requestHolder = WeakReference(holder)
        requestData = WeakReference<Any>(holder?.let { Hooks.findFieldValue(it, Hooks.gNames.fullscreenDataField) })
        requestLaunched = false
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, 700L)
    }

    fun skipNativeRequest(controller: Any, sourceName: String?): Boolean {
        rememberController(controller)
        if (sourceName != AutoFullscreenContract.SENSOR_SOURCE || !gravityOn() || invoking) return false
        val activity = current.get() ?: return false
        if (!usable(activity) || activity.javaClass.name == AutoFullscreenContract.LAND_ACTIVITY) return false
        if (pendingAt >= 0L && SystemClock.uptimeMillis() - pendingAt < 4_000L) return true
        beginRequest(activity)
        return false
    }

    fun <T> nativeRequest(sourceName: String?, action: () -> T): T {
        if (sourceName != AutoFullscreenContract.SENSOR_SOURCE || !gravityOn()) return action()
        val previous = nativeDepth.get() ?: 0
        nativeDepth.set(previous + 1)
        try {
            return action()
        } catch (error: Throwable) {
            if (previous == 0 && !invoking && requestLaunched) {
                clearPending()
                attemptedHolder.clear()
                attemptedData.clear()
            }
            throw error
        } finally {
            if (previous == 0) {
                nativeDepth.remove()
                if (!invoking && pendingAt >= 0L && !requestLaunched) {
                    clearPending()
                    LogUtil.info("横屏自动全屏：原生首次请求未启动，立即释放等待")
                    if (recoveryDirection != null) deferRecovery("native_returned_without_launch")
                }
            } else nativeDepth.set(previous)
        }
    }

    fun markLaunch(activity: Activity, intent: Intent?) {
        if (intent?.component?.className == AutoFullscreenContract.LAND_ACTIVITY && pendingAt < 0L) prepareManualLandscapeFlip(activity)
        if (!gravityOn() || pendingSource.get() !== activity || (nativeDepth.get() ?: 0) <= 0 && !invoking) return
        if (intent?.component?.className != AutoFullscreenContract.LAND_ACTIVITY) return
        val token = pendingToken ?: return
        intent.putExtra(REQUEST_TOKEN, token)
        if (requestLaunched) return
        requestLaunched = true
        prepareReverseLaunch(activity)
        handler.removeCallbacks(expire)
        handler.postDelayed(expire, 4_000L)
        attemptedHolder = requestHolder
        attemptedData = requestData
        stopRecovery()
    }

    private fun applyPosture(direction: RotationPosture) {
        if (!active()) return stopFor("feature_disabled")
        val activity = current.get() ?: return stopFor("activity_missing")
        if (!usable(activity)) return stopFor("activity_unusable")
        if (!activity.hasWindowFocus()) return deferRecovery("window_focus")
        if (direction == RotationPosture.PORTRAIT) {
            attemptedHolder.clear()
            attemptedData.clear()
            if (owned.get() !== activity || exiting) return stopRecovery()
            exiting = true
            runCatching {
                activity.onBackPressed()
                LogUtil.info("横屏自动全屏：竖起请求退出原生横屏页")
                stopRecovery()
                handler.postDelayed({ if (owned.get() === activity && !activity.isFinishing) exiting = false }, 1_000L)
            }.onFailure {
                exiting = false
                LogUtil.warn("横屏自动全屏：退出失败 ${it.javaClass.simpleName}")
                deferRecovery("exit_failed")
            }
            return
        }
        if (isLandPage(activity)) {
            if (owned.get() === activity) orientOwned(activity, direction)
            else if (flipOn()) applyLandscapeFlip(activity, direction)
            return stopRecovery()
        }
        if (pendingAt >= 0L) return deferRecovery("request_pending")
        val holder = Hooks.currentShortVideoHolder()?.first ?: return deferRecovery("holder_not_ready")
        val root = Hooks.shortVideoHolderRoot(holder) ?: return deferRecovery("root_not_ready")
        if (!Hooks.isInsideCurrentActivityDecor(root)) return deferRecovery("root_not_current")
        val data = Hooks.findFieldValue(holder, Hooks.gNames.fullscreenDataField) ?: return deferRecovery("video_not_ready")
        if (attemptedHolder.get() === holder && attemptedData.get() === data) return stopFor("video_launch_confirmed")
        if (runCatching { data.javaClass.getField("vertical").getBoolean(data) }.getOrDefault(true)) {
            LogUtil.info("横屏自动全屏：保留原生竖版视频")
            return stopRecovery()
        }
        val controller = findController(holder, root) ?: return deferRecovery("controller_not_ready")
        val method = entry ?: return stopRecovery()
        if (recoveryCalls >= 4) return stopRecovery()
        recoveryCalls++
        beginRequest(activity)
        invoking = true
        val invokeAt = SystemClock.uptimeMillis()
        try {
            method.invoke(controller, data, AutoFullscreenContract.SENSOR_SOURCE, direction.orientation)
            LogUtil.info("横屏自动全屏：请求原生全屏 | orientation=${direction.orientation} | attempt=$recoveryCalls | launch=$requestLaunched | readyAfter=${invokeAt - recoveryStartedAt}ms | invoke=${SystemClock.uptimeMillis() - invokeAt}ms")
        } catch (error: Throwable) {
            clearPending()
            attemptedHolder.clear()
            attemptedData.clear()
            LogUtil.warn("横屏自动全屏：进入失败 ${error.javaClass.simpleName}")
            if (current.get() === activity && posture.current(SystemClock.uptimeMillis()) == direction) {
                recoveryDirection = direction
            }
            deferRecovery("native_exception")
        } finally {
            invoking = false
        }
    }

    private fun findController(holder: Any, root: View): Any? {
        val type = entry?.declaringClass ?: return null
        var ancestor: View? = root
        repeat(16) {
            val node = ancestor ?: return@repeat
            val recycler = generateSequence<Class<*>>(node.javaClass) { it.superclass }
                .any { it.name == "androidx.recyclerview.widget.RecyclerView" }
            val adapter = if (recycler) runCatching {
                node.javaClass.getMethod("getAdapter").apply { isAccessible = true }.invoke(node)
            }.getOrNull() else null
            if (adapter != null && type.isInstance(adapter)) {
                rememberController(adapter)
                LogUtil.info("横屏自动全屏：从当前视频原生父列表获取控制器 | class=${adapter.javaClass.name}")
                return adapter
            }
            ancestor = node.parent as? View
        }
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
