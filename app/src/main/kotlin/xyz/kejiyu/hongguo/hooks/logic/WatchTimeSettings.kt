package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

/**
 * 读取观看时长倍率。跨进程配置里同一个键可能被旧版本写成 Int（例如倍率存成 3 而不是 3f），
 * 直接 `getFloat` 会抛 ClassCastException；这里按 Float → Int → String 依次降级。
 */
internal fun Hooks.readWatchFactor(): Float {
    val prefs = gPrefs ?: return gWatchStatFactor
    return try {
        prefs.getFloat(WatchStatBoost.FACTOR_PREF, gWatchStatFactor)
    } catch (_: Throwable) {
        try {
            prefs.getInt(WatchStatBoost.FACTOR_PREF, gWatchStatFactor.toInt()).toFloat()
        } catch (_: Throwable) {
            prefs.getString(WatchStatBoost.FACTOR_PREF, null)?.trim()?.toFloatOrNull() ?: gWatchStatFactor
        }
    }
}

/** 当前观看时长倍率。每次上报都现场读，不依赖配置重载的缓存。 */
internal fun Hooks.currentWatchStatFactor(): Float =
    WatchStatBoost.clampFactor(readWatchFactor())

internal fun Hooks.watchFactorLabel(factor: Float = currentWatchStatFactor()): String {
    val value = WatchStatBoost.clampFactor(factor)
    return if (value <= WatchStatBoost.MIN_FACTOR) "1x（不放大）" else formatWatchFactor(value)
}

internal fun Hooks.watchFactorSummary(): String = "当前 ${watchFactorLabel()}"

private fun formatWatchFactor(factor: Float): String =
    if (kotlin.math.abs(factor - factor.toInt().toFloat()) < 0.001f) "${factor.toInt()}x"
    else ("%.1fx".format(java.util.Locale.US, factor))

internal fun Hooks.saveWatchFactor(value: Float) {
    val factor = WatchStatBoost.clampFactor(value)
    gWatchStatFactor = factor
    gPrefs?.edit()?.putFloat(WatchStatBoost.FACTOR_PREF, factor)?.apply()
}

internal fun Hooks.showWatchFactorEditor(act: Activity, p: PanelPalette, onSelected: (Float) -> Unit) {
    try {
        val dialog = SmoothDialog(act)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "观看时长倍率"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "1x–5x，只放大上报给宿主的观看时长；本地计时、进度条与倍速面板保持原生。"
            textSize = 11.5f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(0, dp(act, 6f), 0, dp(act, 10f))
        })

        val options = floatArrayOf(1f, 1.5f, 2f, 3f, 4f, 5f)
        val current = currentWatchStatFactor()
        options.forEach { factor ->
            val selected = kotlin.math.abs(factor - current) < 0.001f
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(act, 15f), dp(act, 12f), dp(act, 15f), dp(act, 12f))
                background = roundedBg(act, if (selected) p.accentSoft else p.surfaceAlt, 16f)
                minimumHeight = dp(act, 50f)
            }
            row.addView(TextView(act).apply {
                text = watchFactorLabel(factor)
                textSize = 15f
                setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) p.accent else p.text)
                includeFontPadding = false
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(act).apply {
                text = if (selected) "✓" else ""
                textSize = 18f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.accent)
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, LinearLayout.LayoutParams(dp(act, 30f), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.setOnClickListener {
                saveWatchFactor(factor)
                onSelected(factor)
                dialog.dismissAfter {
                    Toast.makeText(act, "观看时长倍率已设为 ${watchFactorLabel(factor)}", Toast.LENGTH_SHORT).show()
                }
            }
            root.addView(row, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(act, 7f) })
        }

        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
            addView(root)
        }
        root.background = null
        dialog.setContentView(scroll)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.82f, heightFraction = 0.84f, dimAmount = 0.60f)
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("观看时长倍率设置", e)
    }
}
