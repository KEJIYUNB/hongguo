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
    const val TIMED_DISPLAY_SECONDS = "experimental_timed_close_reminder_display_seconds"
    const val IDLE_DISPLAY_SECONDS = "experimental_idle_close_reminder_display_seconds"
    const val TIMED_END_DIALOG = "experimental_timed_close_end_dialog"
    const val IDLE_END_DIALOG = "experimental_idle_close_end_dialog"
    const val TIMED_END_STYLE = "experimental_timed_close_end_style"
    const val IDLE_END_STYLE = "experimental_idle_close_end_style"
    const val TIMED_PAUSE_MODE = "experimental_timed_close_pause_mode"
    const val IDLE_PAUSE_MODE = "experimental_idle_close_pause_mode"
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

    private var timedDisplaySeconds = AutoClosePolicy.DEFAULT_DISPLAY_SECONDS
    private var idleDisplaySeconds = AutoClosePolicy.DEFAULT_DISPLAY_SECONDS
    private var timedEndDialog = false
    private var idleEndDialog = false
    private var timedEndStyle = AutoCloseEndStyle.TOAST
    private var idleEndStyle = AutoCloseEndStyle.TOAST
    private var timedPauseMode = AutoClosePauseMode.NONE
    private var idlePauseMode = AutoClosePauseMode.NONE

    fun reminderDisplaySeconds(timed: Boolean): Int = if (timed) timedDisplaySeconds else idleDisplaySeconds
    fun endDialog(timed: Boolean): Boolean = if (timed) timedEndDialog else idleEndDialog
    fun endStyle(timed: Boolean): AutoCloseEndStyle = if (timed) timedEndStyle else idleEndStyle
    fun pauseMode(timed: Boolean): AutoClosePauseMode = if (timed) timedPauseMode else idlePauseMode

    fun setEndStyle(prefs: SharedPreferences?, timed: Boolean, style: AutoCloseEndStyle) {
        if (timed) timedEndStyle = style else idleEndStyle = style
        prefs?.edit()?.putString(if (timed) TIMED_END_STYLE else IDLE_END_STYLE, style.value)?.apply()
    }

    fun setEndDialog(prefs: SharedPreferences?, timed: Boolean, enabled: Boolean) {
        if (timed) timedEndDialog = enabled else idleEndDialog = enabled
        prefs?.edit()?.putBoolean(if (timed) TIMED_END_DIALOG else IDLE_END_DIALOG, enabled)?.apply()
    }

    fun setPauseMode(prefs: SharedPreferences?, timed: Boolean, mode: AutoClosePauseMode) {
        if (timed) timedPauseMode = mode else idlePauseMode = mode
        prefs?.edit()?.putString(if (timed) TIMED_PAUSE_MODE else IDLE_PAUSE_MODE, mode.value)?.apply()
    }

    fun reminderSeconds(timed: Boolean): Int = if (timed) timedReminderSeconds else idleReminderSeconds

    fun setReminderSeconds(prefs: SharedPreferences?, timed: Boolean, seconds: Int,
        displaySeconds: Int = reminderDisplaySeconds(timed)) {
        require(seconds in 0..AutoClosePolicy.MAX_REMINDER_SECONDS)
        require(displaySeconds in 1..AutoClosePolicy.MAX_DISPLAY_SECONDS)
        if (timed) {
            timedReminderSeconds = seconds
            timedDisplaySeconds = displaySeconds
        } else {
            idleReminderSeconds = seconds
            idleDisplaySeconds = displaySeconds
        }
        prefs?.edit()?.putInt(if (timed) TIMED_REMINDER_SECONDS else IDLE_REMINDER_SECONDS, seconds)
            ?.putInt(if (timed) TIMED_DISPLAY_SECONDS else IDLE_DISPLAY_SECONDS, displaySeconds)?.apply()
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
        timedDisplaySeconds = prefs.getInt(TIMED_DISPLAY_SECONDS, AutoClosePolicy.DEFAULT_DISPLAY_SECONDS)
            .takeIf { it in 1..AutoClosePolicy.MAX_DISPLAY_SECONDS } ?: AutoClosePolicy.DEFAULT_DISPLAY_SECONDS
        idleDisplaySeconds = prefs.getInt(IDLE_DISPLAY_SECONDS, AutoClosePolicy.DEFAULT_DISPLAY_SECONDS)
            .takeIf { it in 1..AutoClosePolicy.MAX_DISPLAY_SECONDS } ?: AutoClosePolicy.DEFAULT_DISPLAY_SECONDS
        timedEndDialog = prefs.getBoolean(TIMED_END_DIALOG, false)
        idleEndDialog = prefs.getBoolean(IDLE_END_DIALOG, false)
        timedPauseMode = AutoClosePauseMode.parse(prefs.getString(TIMED_PAUSE_MODE, null))
        idlePauseMode = AutoClosePauseMode.parse(prefs.getString(IDLE_PAUSE_MODE, null))
        timedEndStyle = if (prefs.contains(TIMED_END_STYLE)) AutoCloseEndStyle.parse(prefs.getString(TIMED_END_STYLE, null))
            else if (prefs.getBoolean(TIMED_END_DIALOG, false)) AutoCloseEndStyle.DIALOG else AutoCloseEndStyle.TOAST
        idleEndStyle = if (prefs.contains(IDLE_END_STYLE)) AutoCloseEndStyle.parse(prefs.getString(IDLE_END_STYLE, null))
            else if (prefs.getBoolean(IDLE_END_DIALOG, false)) AutoCloseEndStyle.DIALOG else AutoCloseEndStyle.TOAST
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
    private var pendingReminder: AutoCloseReason? = null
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
        AutoCloseReminderDialog.dismiss()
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
            if (!AutoCloseStore.idleEnabled || !Hooks.gMasterOn || closing) return@hook chain.proceed()
            val root = chain.thisObject as? View
            val event = chain.getArg(0) as? MotionEvent
            if (root?.context?.packageName == expectedPackage() && event != null) recordTouch(root, event)
            chain.proceed()
        }
        for (type in listOf(Activity::class.java, Dialog::class.java)) {
            hook(type, "dispatchTouchEvent", MotionEvent::class.java) { chain ->
                if (!AutoCloseStore.idleEnabled || !Hooks.gMasterOn || closing) return@hook chain.proceed()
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
        if (restart != null) {
            pendingReminder = null
            AutoCloseReminderDialog.dismiss()
            AutoCloseBar.dismiss()
        }
        if (pendingReminder != null && (!Hooks.gMasterOn ||
                pendingReminder == AutoCloseReason.TIMED && !AutoCloseStore.timedEnabled ||
                pendingReminder == AutoCloseReason.IDLE && !AutoCloseStore.idleEnabled)) {
            pendingReminder = null
            AutoCloseReminderDialog.dismiss()
        }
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
            " | endStyle=${AutoCloseStore.endStyle(true).value}/${AutoCloseStore.endStyle(false).value}" +
            " | pauseMode=${AutoCloseStore.pauseMode(true).value}/${AutoCloseStore.pauseMode(false).value}" +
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
        val pending = pendingReminder
        if (pending != null && (pending == AutoCloseReason.TIMED) == timed) return "提前提醒：等待播放视频页面弹窗"
        val now = SystemClock.elapsedRealtime()
        val remaining = state.remaining(timed, now) ?: return "未启动：等待计时配置"
        val seconds = (remaining + 999L) / 1000L
        val status = when {
            state.isHeld -> "已停止计时"
            state.isForeground -> "计时中"
            else -> "已暂停，返回红果继续"
        }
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
            pendingReminder = null
            LogUtil.info("自动关闭到点执行 | reason=$reason | endStyle=${AutoCloseStore.endStyle(reason == AutoCloseReason.TIMED).value}")
            close(reason)
            return
        }
        val next = state.nextReason()
        val seconds = AutoCloseStore.reminderSeconds(next == AutoCloseReason.TIMED)
        if (next != null) {
            state.takeReminder(next, seconds, now)?.let { remaining ->
                if (!remind(next == AutoCloseReason.TIMED, remaining, true)) pendingReminder = next
            }
        }
        val pending = pendingReminder
        if (pending != null) {
            val remaining = state.remaining(pending == AutoCloseReason.TIMED, now)
            if (remaining == null || remaining <= 0L) {
                pendingReminder = null
            } else if (remind(pending == AutoCloseReason.TIMED, (remaining + 999L) / 1000L, false)) {
                pendingReminder = null
            } else {
                main.postDelayed(check, AutoClosePolicy.DIALOG_RETRY_MS)
                return
            }
        }
        listOfNotNull(state.delay(now), next?.let { state.reminderDelay(it, seconds, now) })
            .minOrNull()?.let { main.postDelayed(check, it.coerceAtLeast(1L)) }
    }

    private fun remind(timed: Boolean, remainingSeconds: Long, first: Boolean): Boolean {
        if (first) applyReminderPause(timed)
        val text = AutoClosePolicy.reminderText(timed, remainingSeconds, AutoCloseStore.action(timed))
        if (AutoCloseStore.endStyle(timed) == AutoCloseEndStyle.DIALOG) {
            val activity = playbackActivity() ?: return false
            val title = if (timed) "定时关闭" else "无触控自动关闭"
            val countdown = "还有 ${AutoClosePolicy.countdown(remainingSeconds)}"
            val detail = "到点将${if (AutoCloseStore.action(timed) == AutoCloseAction.HOME) "退出到桌面" else "直接结束红果进程"}"
            return AutoCloseReminderDialog.show(activity, title, countdown, detail,
                AutoCloseStore.reminderDisplaySeconds(timed)) { resetFromBar(timed) }
        }
        if (AutoCloseBar.show(Hooks.gCurrentActivity, text, "重置时长", "不再提示",
                AutoCloseStore.reminderDisplaySeconds(timed)) { resetFromBar(timed) }) return true
        Toast.makeText(context, text, Toast.LENGTH_LONG).show()
        return true
    }

    private fun pauseCurrentVideo(): Boolean {
        val holder = Hooks.currentShortVideoHolder()?.first ?: return false
        val player = Hooks.holderPlayers[holder]?.get() ?: return false
        val method = runCatching { player.javaClass.getMethod("pause") }.getOrNull() ?: return false
        return runCatching {
            method.invoke(player)
            LogUtil.info("自动关闭：已请求暂停视频 | class=${player.javaClass.name}")
            true
        }.getOrElse {
            LogUtil.warn("自动关闭：暂停视频失败 | ${it.javaClass.simpleName}")
            false
        }
    }

    private fun applyReminderPause(timed: Boolean) {
        val mode = AutoCloseStore.pauseMode(timed)
        if (mode == AutoClosePauseMode.NONE) return
        val paused = pauseCurrentVideo()
        if (mode == AutoClosePauseMode.STOP_TIMER) {
            state.hold(SystemClock.elapsedRealtime())
            LogUtil.info("自动关闭提醒：暂停视频并停止计时 | timed=$timed | videoPaused=$paused")
        } else {
            LogUtil.info("自动关闭提醒：暂停视频不停止计时 | timed=$timed | videoPaused=$paused")
        }
    }

    private fun playbackActivity(): Activity? {
        val current = Hooks.gCurrentActivity ?: return null
        if (current.isFinishing || current.isDestroyed) return null
        if (activities[current] == false) return null
        if (AutoClosePolicy.isPlaybackActivity(current.javaClass.name)) return current
        if (Hooks.currentShortVideoHolder() != null) return current
        return null
    }

    fun onVideoPlayback(paused: Boolean) {
        if (paused || !state.isHeld) return
        state.releaseHold(SystemClock.elapsedRealtime())
        LogUtil.info("自动关闭：视频恢复播放，继续计时")
        refresh()
    }

    private fun resetFromBar(timed: Boolean) {
        val title = if (timed) "定时关闭" else "无触控自动关闭"
        val minutes = AutoCloseStore.minutes(timed)
        refresh(restart = timed)
        if (AutoCloseStore.endStyle(timed) != AutoCloseEndStyle.DIALOG) {
            Toast.makeText(context, "${title}已重置为 $minutes 分钟", Toast.LENGTH_SHORT).show()
        }
        LogUtil.info("自动关闭已重置 | ${if (timed) "timed" else "idle"} | minutes=$minutes")
    }

    private fun close(reason: AutoCloseReason) {
        val app = context ?: return
        if (!Hooks.gMasterOn || !mainProcess() || app.packageName != expectedPackage()) return
        closing = true
        AutoCloseReminderDialog.dismiss()
        pendingReminder = null
        state.clear()
        activeTouchDownTime = null
        AutoCloseBar.dismiss()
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
        AutoCloseBar.clear()
        AutoCloseReminderDialog.clear()
        pendingReminder = null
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
