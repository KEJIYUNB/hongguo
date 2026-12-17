package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.graphics.Typeface
import android.os.Handler
import android.os.Looper
import android.view.View
import android.widget.TextView

internal class AutoCloseStatusText(
    context: Context, palette: PanelPalette, private val timed: Boolean, private val summary: Boolean = false,
) : TextView(context) {
    private val main = Handler(Looper.getMainLooper())
    private var ready = false
    private val tick = Runnable { update() }

    init {
        textSize = if (summary) 12f else 13f
        setTextColor(if (summary) palette.textSecondary else palette.accent)
        setTypeface(Typeface.DEFAULT, if (summary) Typeface.NORMAL else Typeface.BOLD)
        includeFontPadding = false
        setLineSpacing(0f, 1.16f)
        if (summary) setPadding(0, Hooks.dp(context, 5f), Hooks.dp(context, 8f), 0)
        ready = true
        update()
    }

    fun update() {
        if (!ready) return
        main.removeCallbacks(tick)
        val value = if (summary) {
            "${AutoCloseStore.minutes(timed)} 分钟 · ${AutoCloseStore.action(timed).title} · ${AutoClose.status(timed)} · 点击设置"
        } else "当前状态：${AutoClose.status(timed)}"
        if (text.toString() != value) text = value
        if (isAttachedToWindow && isShown && windowVisibility == View.VISIBLE && hasWindowFocus()) {
            main.postDelayed(tick, 1000L)
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        update()
    }

    override fun onDetachedFromWindow() {
        main.removeCallbacks(tick)
        super.onDetachedFromWindow()
    }

    override fun onVisibilityChanged(changedView: View, visibility: Int) {
        super.onVisibilityChanged(changedView, visibility)
        update()
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        update()
    }

    override fun onWindowFocusChanged(hasWindowFocus: Boolean) {
        super.onWindowFocusChanged(hasWindowFocus)
        update()
    }
}
