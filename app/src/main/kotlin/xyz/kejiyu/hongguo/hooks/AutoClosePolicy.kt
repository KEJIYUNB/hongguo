package xyz.kejiyu.hongguo.hooks

internal object AutoClosePolicy {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 1440
    const val DEFAULT_MINUTES = 30
    const val MAX_REMINDER_SECONDS = 86_400
    const val DEFAULT_DISPLAY_SECONDS = 5
    const val MAX_DISPLAY_SECONDS = 60
    const val DIALOG_RETRY_MS = 1_000L

    fun parseDisplaySeconds(text: String): Int? = text.trim().takeIf { it.matches(Regex("[0-9]+")) }
        ?.toIntOrNull()?.takeIf { it in 1..MAX_DISPLAY_SECONDS }

    fun parseReminderSeconds(text: String): Int? = text.trim().takeIf { it.matches(Regex("[0-9]+")) }
        ?.toIntOrNull()?.takeIf { it in 0..MAX_REMINDER_SECONDS }

    fun parseMinutes(text: String): Int? = text.trim().takeIf { it.matches(Regex("[0-9]+")) }
        ?.toIntOrNull()?.takeIf { it in MIN_MINUTES..MAX_MINUTES }

    fun normalize(minutes: Int): Int = minutes.takeIf { it in MIN_MINUTES..MAX_MINUTES } ?: DEFAULT_MINUTES

    fun countdown(seconds: Long): String {
        val total = seconds.coerceAtLeast(0L)
        val minutes = total / 60L
        val rest = total % 60L
        return when {
            minutes <= 0L -> "$rest 秒"
            rest <= 0L -> "$minutes 分钟"
            else -> "$minutes 分 $rest 秒"
        }
    }

    fun reminderText(timed: Boolean, remainingSeconds: Long, action: AutoCloseAction): String =
        "${if (timed) "定时关闭" else "无触控自动关闭"}：还有 ${countdown(remainingSeconds)}就${
            if (action == AutoCloseAction.HOME) "退出到桌面" else "结束红果进程"
        }"

    fun isPlaybackActivity(name: String?): Boolean = name != null && FullscreenStatusPolicy.knownPlaybackActivity(name)
}

internal enum class AutoCloseReason { TIMED, IDLE }

internal enum class AutoClosePauseMode(val value: String, val title: String) {
    NONE("none", "不暂停视频"),
    STOP_TIMER("stop_timer", "暂停视频并且停止计时"),
    KEEP_TIMER("keep_timer", "暂停视频不停止计时");

    companion object {
        fun parse(value: String?): AutoClosePauseMode = entries.firstOrNull { it.value == value } ?: NONE
    }
}

internal enum class AutoCloseEndStyle(val value: String, val title: String) {
    TOAST("toast", "toast 样式"),
    DIALOG("dialog", "弹窗");

    companion object {
        fun parse(value: String?): AutoCloseEndStyle = entries.firstOrNull { it.value == value } ?: TOAST
    }
}

internal enum class AutoCloseAction(val value: String, val title: String) {
    KILL_PROCESS("kill_process", "直接结束进程"),
    HOME("home", "退出到桌面");

    companion object {
        fun parse(value: String?): AutoCloseAction = entries.firstOrNull { it.value == value } ?: KILL_PROCESS
    }
}

internal class AutoCloseState {
    private var timedMinutes = 0
    private var idleMinutes = 0
    private var timedDeadline: Long? = null
    private var idleDeadline: Long? = null
    private var pausedAt: Long? = null
    private var heldAt: Long? = null
    private val reminded = HashSet<AutoCloseReason>()

    val isForeground: Boolean get() = pausedAt == null

    val isHeld: Boolean get() = heldAt != null

    fun hold(now: Long) {
        if (heldAt == null) heldAt = now
    }

    fun releaseHold(now: Long) {
        val at = heldAt ?: return
        val elapsed = (now - at).coerceAtLeast(0L)
        timedDeadline = timedDeadline?.plus(elapsed)
        idleDeadline = idleDeadline?.plus(elapsed)
        heldAt = null
    }

    fun setForeground(foreground: Boolean, now: Long) {
        if (isHeld || foreground == isForeground) return
        val paused = pausedAt
        if (paused != null) {
            val elapsed = (now - paused).coerceAtLeast(0L)
            timedDeadline = timedDeadline?.plus(elapsed)
            idleDeadline = idleDeadline?.plus(elapsed)
        }
        pausedAt = if (foreground) null else now
    }

    fun configure(master: Boolean, timed: Boolean, timedValue: Int, idle: Boolean, idleValue: Int, now: Long) {
        val nextTimed = if (master && timed) AutoClosePolicy.normalize(timedValue) else 0
        val nextIdle = if (master && idle) AutoClosePolicy.normalize(idleValue) else 0
        if (nextTimed != timedMinutes || nextIdle != idleMinutes) heldAt = null
        val clock = pausedAt ?: now
        if (nextTimed != timedMinutes) {
            timedMinutes = nextTimed
            resetReminder(true)
            timedDeadline = if (nextTimed == 0) null else clock + nextTimed * 60_000L
        }
        if (nextIdle != idleMinutes) {
            idleMinutes = nextIdle
            resetReminder(false)
            idleDeadline = if (nextIdle == 0) null else clock + nextIdle * 60_000L
        }
    }

    fun touch(now: Long, reminderSeconds: Int = 0) {
        if (isForeground && !isHeld && idleMinutes > 0) {
            idleDeadline = now + idleMinutes * 60_000L
            if (idleMinutes * 60 > reminderSeconds) resetReminder(false)
        }
    }

    fun restart(timed: Boolean, now: Long) {
        val clock = pausedAt ?: now
        heldAt = null
        resetReminder(timed)
        if (timed && timedMinutes > 0) timedDeadline = clock + timedMinutes * 60_000L
        if (!timed && idleMinutes > 0) idleDeadline = clock + idleMinutes * 60_000L
    }

    fun nextReason(): AutoCloseReason? = when {
        timedDeadline != null && (idleDeadline == null || timedDeadline!! <= idleDeadline!!) -> AutoCloseReason.TIMED
        idleDeadline != null -> AutoCloseReason.IDLE
        else -> null
    }

    fun due(now: Long): AutoCloseReason? = nextReason()?.takeIf {
        isForeground && !isHeld && remaining(it == AutoCloseReason.TIMED, now) == 0L
    }

    fun resetReminder(timed: Boolean) {
        reminded.remove(if (timed) AutoCloseReason.TIMED else AutoCloseReason.IDLE)
    }

    fun reminderDelay(reason: AutoCloseReason, seconds: Int, now: Long): Long? {
        if (!isForeground || isHeld || seconds <= 0 || reason in reminded) return null
        return remaining(reason == AutoCloseReason.TIMED, now)?.let { (it - seconds * 1000L).coerceAtLeast(0L) }
    }

    fun takeReminder(reason: AutoCloseReason, seconds: Int, now: Long): Long? {
        if (reminderDelay(reason, seconds, now) != 0L) return null
        val remaining = remaining(reason == AutoCloseReason.TIMED, now) ?: return null
        if (remaining <= 0L) return null
        reminded.add(reason)
        return (remaining + 999L) / 1000L
    }

    fun delay(now: Long): Long? = if (!isForeground || isHeld) null else listOfNotNull(
        timedDeadline, idleDeadline,
    ).minOrNull()?.let { (it - now).coerceAtLeast(0L) }

    fun remaining(timed: Boolean, now: Long): Long? =
        (if (timed) timedDeadline else idleDeadline)?.let { (it - (heldAt ?: pausedAt ?: now)).coerceAtLeast(0L) }

    fun clear() {
        timedMinutes = 0
        idleMinutes = 0
        timedDeadline = null
        idleDeadline = null
        pausedAt = null
        heldAt = null
        reminded.clear()
    }
}
