package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.WindowInsetsController
import android.widget.*

internal fun Hooks.safeRgb(r: Int, g: Int, b: Int): Int = Color.rgb(r, g, b)
internal fun Hooks.transparentCaptionBarAppearance(): Int = try {
    WindowInsetsController::class.java.getField("APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND").getInt(null)
} catch (_: Throwable) {
    0
}

internal fun Hooks.safeArgb(a: Int, r: Int, g: Int, b: Int): Int = Color.argb(a, r, g, b)
internal fun Hooks.dp(ctx: Context, value: Float): Int = (value * ctx.resources.displayMetrics.density + 0.5f).toInt()

internal fun Hooks.panelPalette(ctx: Context): PanelPalette {
    val night = ((ctx.resources.configuration.uiMode and 0x30) == 0x20)
    gIsNight = night
    return if (night) {
        PanelPalette(
            page = safeRgb(15, 17, 20),
            surface = safeRgb(25, 28, 32),
            surfaceAlt = safeRgb(35, 39, 45),
            text = safeRgb(245, 247, 250),
            textSecondary = safeRgb(167, 175, 186),
            accent = safeRgb(255, 107, 74),
            accentSoft = safeRgb(52, 35, 31),
            divider = safeArgb(30, 255, 255, 255),
            switchOffThumb = safeRgb(210, 214, 220),
            switchOffTrack = safeRgb(84, 90, 99),
            switchOnTrack = safeRgb(151, 72, 55),
        )
    } else {
        PanelPalette(
            page = safeRgb(246, 247, 249),
            surface = safeRgb(255, 255, 255),
            surfaceAlt = safeRgb(241, 243, 246),
            text = safeRgb(23, 25, 28),
            textSecondary = safeRgb(91, 99, 111),
            accent = safeRgb(255, 90, 60),
            accentSoft = safeRgb(255, 237, 232),
            divider = safeArgb(20, 0, 0, 0),
            switchOffThumb = safeRgb(247, 247, 248),
            switchOffTrack = safeRgb(194, 199, 206),
            switchOnTrack = safeRgb(255, 168, 150),
        )
    }
}

internal fun Hooks.roundedBg(ctx: Context, color: Int, radiusDp: Float, strokeColor: Int? = null, strokeDp: Float = 0f): GradientDrawable {
    return GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        setColor(color)
        cornerRadius = dp(ctx, radiusDp).toFloat()
        if (strokeColor != null && strokeDp > 0f) setStroke(dp(ctx, strokeDp), strokeColor)
    }
}

internal fun Hooks.styleSwitch(sw: Switch, p: PanelPalette) {
    try {
        val states = arrayOf(
            intArrayOf(android.R.attr.state_checked),
            intArrayOf(-android.R.attr.state_checked),
        )
        sw.thumbTintList = ColorStateList(states, intArrayOf(p.accent, p.switchOffThumb))
        sw.trackTintList = ColorStateList(states, intArrayOf(p.switchOnTrack, p.switchOffTrack))
    } catch (_: Throwable) {

    }
}
