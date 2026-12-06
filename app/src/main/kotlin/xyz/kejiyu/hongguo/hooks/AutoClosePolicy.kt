package xyz.kejiyu.hongguo.hooks

internal object AutoClosePolicy {
    const val MIN_MINUTES = 1
    const val MAX_MINUTES = 1440
    const val DEFAULT_MINUTES = 30

    fun parseMinutes(text: String): Int? = text.trim().takeIf { it.matches(Regex("[0-9]+")) }
        ?.toIntOrNull()?.takeIf { it in MIN_MINUTES..MAX_MINUTES }

    fun normalize(minutes: Int): Int = minutes.takeIf { it in MIN_MINUTES..MAX_MINUTES } ?: DEFAULT_MINUTES
}

internal enum class AutoCloseReason { TIMED, IDLE }

internal class AutoCloseState {
    private var timedMinutes = 0
    private var idleMinutes = 0
    private var timedDeadline: Long? = null
    private var idleDeadline: Long? = null

    fun configure(master: Boolean, timed: Boolean, timedValue: Int, idle: Boolean, idleValue: Int, now: Long) {
        val nextTimed = if (master && timed) AutoClosePolicy.normalize(timedValue) else 0
        val nextIdle = if (master && idle) AutoClosePolicy.normalize(idleValue) else 0
        if (nextTimed != timedMinutes) {
            timedMinutes = nextTimed
            timedDeadline = if (nextTimed == 0) null else now + nextTimed * 60_000L
        }
        if (nextIdle != idleMinutes) {
            idleMinutes = nextIdle
            idleDeadline = if (nextIdle == 0) null else now + nextIdle * 60_000L
        }
    }

    fun touch(now: Long) {
        if (idleMinutes > 0) idleDeadline = now + idleMinutes * 60_000L
    }

    fun restart(timed: Boolean, now: Long) {
        if (timed && timedMinutes > 0) timedDeadline = now + timedMinutes * 60_000L
        if (!timed && idleMinutes > 0) idleDeadline = now + idleMinutes * 60_000L
    }

    fun due(now: Long): AutoCloseReason? = when {
        timedDeadline?.let { now >= it } == true -> AutoCloseReason.TIMED
        idleDeadline?.let { now >= it } == true -> AutoCloseReason.IDLE
        else -> null
    }

    fun delay(now: Long): Long? = listOfNotNull(
        timedDeadline, idleDeadline,
    ).minOrNull()?.let { (it - now).coerceAtLeast(0L) }

    fun remaining(timed: Boolean, now: Long): Long? =
        (if (timed) timedDeadline else idleDeadline)?.let { (it - now).coerceAtLeast(0L) }

    fun clear() {
        timedMinutes = 0
        idleMinutes = 0
        timedDeadline = null
        idleDeadline = null
    }
}
