package xyz.kejiyu.hongguo.hooks

internal object AutoClosePolicy {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 1440
    const val DEFAULT_MINUTES = 30
    const val MAX_REMINDER_SECONDS = 86_400

    fun parseReminderSeconds(text: String): Int? = text.trim().takeIf { it.matches(Regex("[0-9]+")) }
        ?.toIntOrNull()?.takeIf { it in 0..MAX_REMINDER_SECONDS }

    fun parseMinutes(text: String): Int? = text.trim().takeIf { it.matches(Regex("[0-9]+")) }
        ?.toIntOrNull()?.takeIf { it in MIN_MINUTES..MAX_MINUTES }

    fun normalize(minutes: Int): Int = minutes.takeIf { it in MIN_MINUTES..MAX_MINUTES } ?: DEFAULT_MINUTES
}

internal enum class AutoCloseReason { TIMED, IDLE }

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
    private val reminded = HashSet<AutoCloseReason>()

    val isForeground: Boolean get() = pausedAt == null

    fun setForeground(foreground: Boolean, now: Long) {
        if (foreground == isForeground) return
        val paused = pausedAt
        if (paused != null) {
            val elapsed = (now - paused).coerceAtLeast(0L)
            timedDeadline = timedDeadline?.plus(elapsed)
            idleDeadline = idleDeadline?.plus(elapsed)
        }
        pausedAt = if (foreground) null else now
    }

    fun configure(master: Boolean, timed: Boolean, timedValue: Int, idle: Boolean, idleValue: Int, now: Long) {
        val clock = pausedAt ?: now
        val nextTimed = if (master && timed) AutoClosePolicy.normalize(timedValue) else 0
        val nextIdle = if (master && idle) AutoClosePolicy.normalize(idleValue) else 0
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
        if (isForeground && idleMinutes > 0) {
            idleDeadline = now + idleMinutes * 60_000L
            if (idleMinutes * 60 > reminderSeconds) resetReminder(false)
        }
    }

    fun restart(timed: Boolean, now: Long) {
        val clock = pausedAt ?: now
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
        isForeground && remaining(it == AutoCloseReason.TIMED, now) == 0L
    }

    fun resetReminder(timed: Boolean) {
        reminded.remove(if (timed) AutoCloseReason.TIMED else AutoCloseReason.IDLE)
    }

    fun reminderDelay(reason: AutoCloseReason, seconds: Int, now: Long): Long? {
        if (!isForeground || seconds <= 0 || reason in reminded) return null
        return remaining(reason == AutoCloseReason.TIMED, now)?.let { (it - seconds * 1000L).coerceAtLeast(0L) }
    }

    fun takeReminder(reason: AutoCloseReason, seconds: Int, now: Long): Long? {
        if (reminderDelay(reason, seconds, now) != 0L) return null
        val remaining = remaining(reason == AutoCloseReason.TIMED, now) ?: return null
        if (remaining <= 0L) return null
        reminded.add(reason)
        return (remaining + 999L) / 1000L
    }

    fun delay(now: Long): Long? = if (!isForeground) null else listOfNotNull(
        timedDeadline, idleDeadline,
    ).minOrNull()?.let { (it - now).coerceAtLeast(0L) }

    fun remaining(timed: Boolean, now: Long): Long? =
        (if (timed) timedDeadline else idleDeadline)?.let { (it - (pausedAt ?: now)).coerceAtLeast(0L) }

    fun clear() {
        timedMinutes = 0
        idleMinutes = 0
        timedDeadline = null
        idleDeadline = null
        pausedAt = null
        reminded.clear()
    }
}
