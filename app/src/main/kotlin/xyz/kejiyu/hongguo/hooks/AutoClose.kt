package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.ActivityManager
import android.app.Application
import android.app.Instrumentation
import android.app.Dialog
import android.app.NotificationManager
import android.content.Context
import android.content.Intent
import android.content.SharedPreferences
import android.os.Handler
import android.os.Looper
import android.os.Bundle
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object AutoCloseStore {
    const val TIMED_ENABLED = "experimental_timed_close"
    const val IDLE_ENABLED = "experimental_idle_close"
    const val TIMED_MINUTES = "experimental_timed_close_minutes"
    const val IDLE_MINUTES = "experimental_idle_close_minutes"
    const val TIMED_ACTION = "experimental_timed_close_action"
    const val IDLE_ACTION = "experimental_idle_close_action"
    const val TIMED_REMINDER_SECONDS = "experimental_timed_close_reminder_seconds"
    const val IDLE_REMINDER_SECONDS = "experimental_idle_close_reminder_seconds"
    var timedEnabled = false
        private set
    var idleEnabled = false
        private set
    private var timedMinutes = AutoClosePolicy.DEFAULT_MINUTES
    private var idleMinutes = AutoClosePolicy.DEFAULT_MINUTES
    private var timedAction = AutoCloseAction.KILL_PROCESS
    private var idleAction = AutoCloseAction.KILL_PROCESS
    private var timedReminderSeconds = 0
    private var idleReminderSeconds = 0

    fun reminderSeconds(timed: Boolean): Int = if (timed) timedReminderSeconds else idleReminderSeconds

    fun setReminderSeconds(prefs: SharedPreferences?, timed: Boolean, seconds: Int) {
        require(seconds in 0..AutoClosePolicy.MAX_REMINDER_SECONDS)
        if (timed) timedReminderSeconds = seconds else idleReminderSeconds = seconds
        prefs?.edit()?.putInt(if (timed) TIMED_REMINDER_SECONDS else IDLE_REMINDER_SECONDS, seconds)?.apply()
        AutoClose.refresh(reminder = timed)
    }

    fun action(timed: Boolean): AutoCloseAction = if (timed) timedAction else idleAction

    fun minutes(timed: Boolean): Int = if (timed) timedMinutes else idleMinutes

    fun load(prefs: SharedPreferences) {
        timedEnabled = prefs.getBoolean(TIMED_ENABLED, false)
        idleEnabled = prefs.getBoolean(IDLE_ENABLED, false)
        timedMinutes = AutoClosePolicy.normalize(prefs.getInt(TIMED_MINUTES, AutoClosePolicy.DEFAULT_MINUTES))
        idleMinutes = AutoClosePolicy.normalize(prefs.getInt(IDLE_MINUTES, AutoClosePolicy.DEFAULT_MINUTES))
        timedAction = AutoCloseAction.parse(prefs.getString(TIMED_ACTION, null))
        idleAction = AutoCloseAction.parse(prefs.getString(IDLE_ACTION, null))
        timedReminderSeconds = prefs.getInt(TIMED_REMINDER_SECONDS, 0).takeIf { it in 0..AutoClosePolicy.MAX_REMINDER_SECONDS } ?: 0
        idleReminderSeconds = prefs.getInt(IDLE_REMINDER_SECONDS, 0).takeIf { it in 0..AutoClosePolicy.MAX_REMINDER_SECONDS } ?: 0
    }

    fun setEnabled(prefs: SharedPreferences?, timed: Boolean, enabled: Boolean) {
        if (timed) timedEnabled = enabled else idleEnabled = enabled
        prefs?.edit()?.putBoolean(if (timed) TIMED_ENABLED else IDLE_ENABLED, enabled)?.apply()
        AutoClose.refresh()
    }

    fun setMinutes(prefs: SharedPreferences?, timed: Boolean, minutes: Int,
        action: AutoCloseAction = action(timed)) {
        require(minutes in AutoClosePolicy.MIN_MINUTES..AutoClosePolicy.MAX_MINUTES)
        if (timed) {
            timedMinutes = minutes
            timedAction = action
        } else {
            idleMinutes = minutes
            idleAction = action
        }
        prefs?.edit()?.putInt(if (timed) TIMED_MINUTES else IDLE_MINUTES, minutes)
            ?.putString(if (timed) TIMED_ACTION else IDLE_ACTION, action.value)?.apply()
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
    private var completed = false
    private var lastConfig = ""
    private var lastBlocked = ""
    private val check = Runnable { evaluate() }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) { bind(activity) }
        override fun onActivityStarted(activity: Activity) { bind(activity) }
        override fun onActivityResumed(activity: Activity) { resumed(activity) }
        override fun onActivityPaused(activity: Activity) { paused(activity) }
        override fun onActivityStopped(activity: Activity) { paused(activity) }
        override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) {}
        override fun onActivityDestroyed(activity: Activity) {
            paused(activity)
            activities.remove(activity)
        }
    }

    private fun resumed(activity: Activity) {
        if (closing || !accept(activity)) return
        activities[activity] = true
        completed = false
        refresh(activity)
    }

    private fun paused(activity: Activity) {
        if (activity.packageName != expectedPackage() || !mainProcess()) return
        activeTouchDownTime = null
        activities[activity] = false
        updateForeground(SystemClock.elapsedRealtime())
        evaluate()
    }

    private fun updateForeground(now: Long) {
        val foreground = activities.any { (activity, resumed) -> resumed && !activity.isFinishing && !activity.isDestroyed }
        state.setForeground(foreground && !completed, now)
    }

    private fun expectedPackage(): String = targetPackage ?: Hooks.gPkg

    private fun mainProcess(): Boolean = (frameworkProcess ?: Application.getProcessName()) == expectedPackage()

    private fun accept(ctx: Context): Boolean {
        if (ctx.packageName != expectedPackage() || !mainProcess()) return false
        val app = ctx.applicationContext ?: if (ctx is Application) ctx else return false
        if (app.packageName != expectedPackage()) return false
        val first = context == null
        context = app
        if (ctx is Activity && !ctx.isFinishing && !ctx.isDestroyed && ctx !in activities) {
            activities[ctx] = ctx.hasWindowFocus()
        }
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
            (chain.getArg(0) as? Activity)?.let { resumed(it) }
            result
        }
        for (name in listOf("callActivityOnPause", "callActivityOnDestroy")) {
            hook(Instrumentation::class.java, name, Activity::class.java) { chain ->
                val activity = chain.getArg(0) as? Activity
                if (activity != null) paused(activity)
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

    fun refresh(activity: Activity? = Hooks.gCurrentActivity, restart: Boolean? = null, reminder: Boolean? = null) {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { refresh(activity, restart, reminder) }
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
        if (restart != null || !Hooks.gMasterOn || !AutoCloseStore.timedEnabled && !AutoCloseStore.idleEnabled) completed = false
        updateForeground(now)
        if (completed) return
        val config = "master=${Hooks.gMasterOn} | timed=${AutoCloseStore.timedEnabled}/${AutoCloseStore.minutes(true)}" +
            " | idle=${AutoCloseStore.idleEnabled}/${AutoCloseStore.minutes(false)}" +
            " | action=${AutoCloseStore.action(true)}/${AutoCloseStore.action(false)}" +
            " | reminderSeconds=${AutoCloseStore.reminderSeconds(true)}/${AutoCloseStore.reminderSeconds(false)}"
        state.configure(Hooks.gMasterOn, AutoCloseStore.timedEnabled, AutoCloseStore.minutes(true),
            AutoCloseStore.idleEnabled, AutoCloseStore.minutes(false), now)
        if (!Hooks.gMasterOn || !AutoCloseStore.idleEnabled) activeTouchDownTime = null
        if (restart != null) state.restart(restart, now)
        if (reminder != null) state.resetReminder(reminder)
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
        if (completed) return "本轮已完成，返回红果后重新计时"
        val remaining = state.remaining(timed, SystemClock.elapsedRealtime()) ?: return "未启动：等待计时配置"
        val seconds = (remaining + 999L) / 1000L
        val status = if (state.isForeground) "计时中" else "已暂停，返回红果继续"
        return "$status，剩余 ${seconds / 60} 分 ${seconds % 60} 秒"
    }

    private fun recordTouch(owner: Any, event: MotionEvent) {
        if (closing || !Hooks.gMasterOn || !AutoCloseStore.idleEnabled) return
        if (context == null && owner is View) bind(owner.context)
        if (context == null || !state.isForeground || completed) return
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> activeTouchDownTime = event.downTime
            MotionEvent.ACTION_MOVE, MotionEvent.ACTION_POINTER_DOWN, MotionEvent.ACTION_POINTER_UP -> {
                if (activeTouchDownTime != event.downTime) return
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> activeTouchDownTime = null
            else -> return
        }
        state.touch(SystemClock.elapsedRealtime(), AutoCloseStore.reminderSeconds(false))
        evaluate()
    }

    private fun evaluate() {
        main.removeCallbacks(check)
        if (context == null || closing || completed) return
        val now = SystemClock.elapsedRealtime()
        updateForeground(now)
        val reason = state.due(now)
        if (reason != null) {
            close(reason)
            return
        }
        val next = state.nextReason()
        val seconds = AutoCloseStore.reminderSeconds(next == AutoCloseReason.TIMED)
        if (next != null) {
            state.takeReminder(next, seconds, now)?.let { remaining ->
                val timed = next == AutoCloseReason.TIMED
                val title = if (timed) "定时关闭" else "无触控自动关闭"
                val action = if (AutoCloseStore.action(timed) == AutoCloseAction.HOME) "退出到桌面" else "结束红果进程"
                Toast.makeText(context, "$title：剩余 $remaining 秒，即将$action", Toast.LENGTH_LONG).show()
            }
        }
        listOfNotNull(state.delay(now), next?.let { state.reminderDelay(it, seconds, now) })
            .minOrNull()?.let { main.postDelayed(check, it.coerceAtLeast(1L)) }
    }

    private fun close(reason: AutoCloseReason) {
        val app = context ?: return
        if (!Hooks.gMasterOn || !mainProcess() || app.packageName != expectedPackage()) return
        closing = true
        state.clear()
        activeTouchDownTime = null
        val action = AutoCloseStore.action(reason == AutoCloseReason.TIMED)
        LogUtil.info("实验性自动关闭 | 原因=$reason | package=${Hooks.gPkg} | action=${action.value}")
        if (action == AutoCloseAction.HOME) {
            completed = true
            activities.keys.toList().forEach { activities[it] = false }
            state.setForeground(false, SystemClock.elapsedRealtime())
            try {
                app.startActivity(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_HOME).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } catch (error: Exception) {
                completed = false
                LogUtil.warn("自动退出到桌面失败: ${error.javaClass.simpleName}: ${error.message}")
            } finally {
                closing = false
            }
            return
        }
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
        completed = false
        lastConfig = ""
        lastBlocked = ""
    }
}
