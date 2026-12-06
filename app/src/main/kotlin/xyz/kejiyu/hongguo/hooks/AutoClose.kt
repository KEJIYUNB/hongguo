package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.Instrumentation
import android.app.Dialog
import android.app.NotificationManager
import android.content.Context
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import io.github.libxposed.api.XposedInterface
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object AutoCloseStore {
    const val TIMED_ENABLED = "experimental_timed_close"
    const val IDLE_ENABLED = "experimental_idle_close"
    const val TIMED_MINUTES = "experimental_timed_close_minutes"
    const val IDLE_MINUTES = "experimental_idle_close_minutes"
    var timedEnabled = false
        private set
    var idleEnabled = false
        private set
    private var timedMinutes = AutoClosePolicy.DEFAULT_MINUTES
    private var idleMinutes = AutoClosePolicy.DEFAULT_MINUTES

    fun minutes(timed: Boolean): Int = if (timed) timedMinutes else idleMinutes

    fun load(prefs: SharedPreferences) {
        timedEnabled = prefs.getBoolean(TIMED_ENABLED, false)
        idleEnabled = prefs.getBoolean(IDLE_ENABLED, false)
        timedMinutes = AutoClosePolicy.normalize(prefs.getInt(TIMED_MINUTES, AutoClosePolicy.DEFAULT_MINUTES))
        idleMinutes = AutoClosePolicy.normalize(prefs.getInt(IDLE_MINUTES, AutoClosePolicy.DEFAULT_MINUTES))
    }

    fun setEnabled(prefs: SharedPreferences?, timed: Boolean, enabled: Boolean) {
        if (timed) timedEnabled = enabled else idleEnabled = enabled
        prefs?.edit()?.putBoolean(if (timed) TIMED_ENABLED else IDLE_ENABLED, enabled)?.apply()
        AutoClose.refresh()
    }

    fun setMinutes(prefs: SharedPreferences?, timed: Boolean, minutes: Int) {
        require(minutes in AutoClosePolicy.MIN_MINUTES..AutoClosePolicy.MAX_MINUTES)
        if (timed) timedMinutes = minutes else idleMinutes = minutes
        prefs?.edit()?.putInt(if (timed) TIMED_MINUTES else IDLE_MINUTES, minutes)?.apply()
        AutoClose.refresh(restart = timed)
    }
}

internal object AutoClose {
    private val main = Handler(Looper.getMainLooper())
    private val state = AutoCloseState()
    private val activities = WeakHashMap<Activity, Boolean>()
    private var activeTouchDownTime: Long? = null
    private val hooked = HashSet<String>()
    private var context: Context? = null
    private var module: MainHook? = null
    private var targetPackage: String? = null
    private var frameworkProcess: String? = null
    private var application: Application? = null
    private var closing = false
    private var lastConfig = ""
    private var lastBlocked = ""
    private val check = Runnable { evaluate() }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { bind(activity) }
        override fun onActivityStarted(activity: Activity) { bind(activity) }
        override fun onActivityResumed(activity: Activity) { refresh(activity) }
        override fun onActivityPaused(activity: Activity) { activeTouchDownTime = null }
        override fun onActivityStopped(activity: Activity) { activeTouchDownTime = null }
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {
            activeTouchDownTime = null
            activities.remove(activity)
        }
    }

    private fun expectedPackage(): String = targetPackage ?: Hooks.gPkg

    private fun mainProcess(): Boolean = (frameworkProcess ?: Application.getProcessName()) == expectedPackage()

    private fun accept(ctx: Context): Boolean {
        if (ctx.packageName != expectedPackage() || !mainProcess()) return false
        val app = ctx.applicationContext ?: if (ctx is Application) ctx else return false
        if (app.packageName != expectedPackage()) return false
        val first = context == null
        context = app
        if (ctx is Activity && !ctx.isFinishing && !ctx.isDestroyed) activities[ctx] = true
        if (app is Application && application !== app) {
            application?.unregisterActivityLifecycleCallbacks(lifecycle)
            app.registerActivityLifecycleCallbacks(lifecycle)
            application = app
        }
        if (first) LogUtil.info("自动关闭初始化完成 | package=${Hooks.gPkg} | process=${Application.getProcessName()}")
        return true
    }

    fun bind(ctx: Context) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            val app = ctx.applicationContext ?: return
            main.post { bind(app) }
            return
        }
        if (closing || !accept(ctx)) return
        installPendingHooks()
        refresh(ctx as? Activity)
    }

    fun install(value: MainHook, pkg: String = Hooks.gPkg, process: String? = null) {
        if (targetPackage != null && targetPackage != pkg) return
        module = value
        targetPackage = pkg
        if (!process.isNullOrBlank()) frameworkProcess = process
        if (!mainProcess()) {
            LogUtil.info("自动关闭监听暂未安装 | process=${Application.getProcessName()} | target=${Hooks.gPkg}")
            return
        }
        installPendingHooks()
        refresh()
    }

    private fun installPendingHooks() {
        val installer = module ?: return
        if (!mainProcess()) return
        fun hook(type: Class<*>, name: String, vararg parameters: Class<*>, action: (XposedInterface.Chain) -> Any?) {
            val id = "autoClose_${type.simpleName}_$name"
            if (id in hooked) return
            try {
                installer.hook(type.getDeclaredMethod(name, *parameters)).setId(id)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { action(it) })
                hooked.add(id)
                LogUtil.info("自动关闭监听已安装 | $id")
            } catch (error: Throwable) {
                LogUtil.warn("自动关闭监听未安装 $name: ${error.javaClass.simpleName}: ${error.message}")
            }
        }
        hook(Instrumentation::class.java, "callActivityOnResume", Activity::class.java) { chain ->
            val result = chain.proceed()
            (chain.getArg(0) as? Activity)?.let { bind(it) }
            result
        }
        for (name in listOf("callActivityOnPause", "callActivityOnDestroy")) {
            hook(Instrumentation::class.java, name, Activity::class.java) { chain ->
                val activity = chain.getArg(0) as? Activity
                if (activity?.packageName == expectedPackage()) activeTouchDownTime = null
                val result = chain.proceed()
                if (name == "callActivityOnDestroy") activities.remove(activity)
                result
            }
        }
        hook(View::class.java, "dispatchPointerEvent", MotionEvent::class.java) { chain ->
            val root = chain.thisObject as? View
            val event = chain.getArg(0) as? MotionEvent
            if (root?.context?.packageName == expectedPackage() && event != null) recordTouch(root, event)
            chain.proceed()
        }
        for (type in listOf(Activity::class.java, Dialog::class.java)) {
            hook(type, "dispatchTouchEvent", MotionEvent::class.java) { chain ->
                val owner = chain.thisObject
                val root = when (owner) {
                    is Activity -> owner.window?.decorView
                    is Dialog -> owner.window?.decorView
                    else -> null
                }
                val event = chain.getArg(0) as? MotionEvent
                if (root?.context?.packageName == expectedPackage() && event != null) recordTouch(root, event)
                chain.proceed()
            }
        }
        hook(View::class.java, "dispatchDetachedFromWindow") { chain ->
            activeTouchDownTime = null
            chain.proceed()
        }
    }

    fun refresh(activity: Activity? = Hooks.gCurrentActivity, restart: Boolean? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { refresh(activity, restart) }
            return
        }
        if (closing) return
        if (activity != null && !activity.isFinishing && !activity.isDestroyed) accept(activity)
        if (context == null || !mainProcess()) {
            val blocked = "process=${Application.getProcessName()} | context=${context != null}"
            if (blocked != lastBlocked) {
                lastBlocked = blocked
                LogUtil.warn("自动关闭等待初始化 | $blocked")
            }
            return
        }
        val now = SystemClock.elapsedRealtime()
        val config = "master=${Hooks.gMasterOn} | timed=${AutoCloseStore.timedEnabled}/${AutoCloseStore.minutes(true)}" +
            " | idle=${AutoCloseStore.idleEnabled}/${AutoCloseStore.minutes(false)}"
        state.configure(Hooks.gMasterOn, AutoCloseStore.timedEnabled, AutoCloseStore.minutes(true),
            AutoCloseStore.idleEnabled, AutoCloseStore.minutes(false), now)
        if (!Hooks.gMasterOn || !AutoCloseStore.idleEnabled) activeTouchDownTime = null
        if (restart != null) state.restart(restart, now)
        if (lastConfig != config || restart != null) {
            lastConfig = config
            LogUtil.info("自动关闭计时配置 | $config | restart=$restart | nextMs=${state.delay(now)}")
        }
        evaluate()
    }

    fun status(timed: Boolean): String {
        val enabled = if (timed) AutoCloseStore.timedEnabled else AutoCloseStore.idleEnabled
        if (!enabled) return "未开启"
        if (!Hooks.gMasterOn) return "模块总开关已关闭，未计时"
        if (context == null || !mainProcess()) return "未启动：等待红果主进程初始化"
        if (closing) return "正在关闭红果"
        val remaining = state.remaining(timed, SystemClock.elapsedRealtime()) ?: return "未启动：等待计时配置"
        val seconds = (remaining + 999L) / 1000L
        return "计时中，剩余 ${seconds / 60} 分 ${seconds % 60} 秒"
    }

    private fun recordTouch(owner: Any, event: MotionEvent) {
        if (closing || !Hooks.gMasterOn || !AutoCloseStore.idleEnabled) return
        if (context == null && owner is View) bind(owner.context)
        if (context == null) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> activeTouchDownTime = event.downTime
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                if (activeTouchDownTime != event.downTime) return
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> activeTouchDownTime = null
            else -> return
        }
        state.touch(SystemClock.elapsedRealtime())
        evaluate()
    }

    private fun evaluate() {
        main.removeCallbacks(check)
        if (context == null || closing) return
        val now = SystemClock.elapsedRealtime()
        val reason = state.due(now)
        if (reason != null) {
            close(reason)
            return
        }
        state.delay(now)?.let { main.postDelayed(check, it.coerceAtLeast(1L)) }
    }

    private fun close(reason: AutoCloseReason) {
        val app = context ?: return
        if (!Hooks.gMasterOn || !mainProcess() || app.packageName != expectedPackage()) return
        closing = true
        state.clear()
        activeTouchDownTime = null
        LogUtil.info("实验性自动关闭 | 原因=$reason | package=${Hooks.gPkg} | action=finish-own-tasks-and-kill-self")
        runCatching { (app.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager)?.cancel(9999) }
        runCatching {
            (app.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager)?.appTasks?.forEach { task ->
                runCatching {
                    if (task.taskInfo.baseIntent.component?.packageName == expectedPackage()) task.finishAndRemoveTask()
                }
            }
        }
        activities.keys.toList().forEach { activity -> runCatching { activity.finishAndRemoveTask() } }
        activities.clear()
        android.os.Process.killProcess(android.os.Process.myPid())
    }

    internal fun stop() {
        main.removeCallbacks(check)
        application?.unregisterActivityLifecycleCallbacks(lifecycle)
        application = null
        state.clear()
        activities.clear()
        activeTouchDownTime = null
        context = null
        module = null
        targetPackage = null
        frameworkProcess = null
        hooked.clear()
        closing = false
        lastConfig = ""
        lastBlocked = ""
    }
}
