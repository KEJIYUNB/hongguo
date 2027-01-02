package xyz.kejiyu.hongguo.hooks

import android.os.SystemClock

internal val LONG_PRESS_SPEED_OPTIONS = floatArrayOf(1.5f, 2.0f, 3.0f, 4.0f, 5.0f)

internal fun normalizeLongPressSpeed(value: Float): Float {
    if (!value.isFinite() || value <= 0f) return 0f
    return roundSpeedValue(value.coerceIn(SPEED_MIN, SPEED_MAX))
}

internal fun Hooks.longPressSpeedPercent(): Int = (normalizeLongPressSpeed(gLongPressSpeed) * 100f + 0.5f).toInt()

internal fun Hooks.longPressSpeedSelected(): Boolean = gMasterOn && normalizeLongPressSpeed(gLongPressSpeed) > 0f

internal fun Hooks.longPressSpeedOverride(source: String): Int? =
    if (source == "LONG_PRESS" && longPressSpeedSelected()) longPressSpeedPercent() else null

internal fun Hooks.recordLongPressSpeedOverride(hostPercent: Int, percent: Int) {
    gLongPressHostSpeed = hostPercent / 100f
    gLongPressSpeedUntil = SystemClock.uptimeMillis() + 700L
}

internal fun Hooks.clearLongPressSpeedUi() {
    gLongPressHostSpeed = 0f
    gLongPressSpeedUntil = 0L
}

internal fun Hooks.longPressSpeedUiValue(hostSpeed: Float?): Float? {
    if (hostSpeed == null || normalizeLongPressSpeed(gLongPressSpeed) <= 0f) return null
    val until = gLongPressSpeedUntil
    if (until == 0L || SystemClock.uptimeMillis() > until) return null
    if (kotlin.math.abs(hostSpeed - gLongPressHostSpeed) > 0.001f) return null
    return normalizeLongPressSpeed(gLongPressSpeed)
}

internal fun Hooks.longPressSpeedSummary(): String =
    if (normalizeLongPressSpeed(gLongPressSpeed) > 0f) "长按速度 ${formatSpeedValue(normalizeLongPressSpeed(gLongPressSpeed))}" else "跟随红果原生手势"

internal fun Hooks.saveLongPressSpeed(value: Float) {
    clearLongPressSpeedUi()
    gLongPressSpeed = normalizeLongPressSpeed(value)
    gPrefs?.edit()?.putFloat(LONG_PRESS_SPEED_PREF, gLongPressSpeed)?.apply()
}

internal fun Hooks.speedGestureTracked(source: String): Boolean {
    if (gManualSpeedPriority) return true
    return normalizeLongPressSpeed(gLongPressSpeed) > 0f && (source == "LONG_PRESS" || source == "LONG_PRESS_RELEASE")
}
