package xyz.kejiyu.hongguo.hooks

internal class PlaybackRecoveryState {
    companion object {
        fun retryDelay(attempt: Int): Long? = when (attempt) {
            0 -> 360L
            1 -> 440L
            else -> null
        }
    }

    var revision: Long = 0L
        private set
    @Volatile var session: Long = 0L
        private set
    private var active = false
    private var appliedPaused: Boolean? = null

    fun start() {
        session++
        active = true
        invalidate()
    }

    fun stop() {
        session++
        active = false
        invalidate()
    }

    fun invalidate() {
        revision++
        appliedPaused = null
    }

    fun needsApply(paused: Boolean): Boolean = active && appliedPaused != paused

    fun markApplied(paused: Boolean) {
        if (!active) return
        if (appliedPaused != paused) revision++
        appliedPaused = paused
    }

    fun isCurrent(ticket: Long, paused: Boolean): Boolean =
        active && revision == ticket && appliedPaused == paused
}
