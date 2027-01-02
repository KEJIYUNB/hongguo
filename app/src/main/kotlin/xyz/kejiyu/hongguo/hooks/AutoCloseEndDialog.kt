package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object AutoCloseReminderDialog {
    const val TAG = "KEJIYU_AUTO_CLOSE_REMINDER_DIALOG"
    const val TITLE_TAG = "KEJIYU_AUTO_CLOSE_REMINDER_TITLE"
    const val COUNT_TAG = "KEJIYU_AUTO_CLOSE_REMINDER_COUNT"
    const val DETAIL_TAG = "KEJIYU_AUTO_CLOSE_REMINDER_DETAIL"
    const val RESET_TAG = "KEJIYU_AUTO_CLOSE_REMINDER_RESET"
    const val DISMISS_TAG = "KEJIYU_AUTO_CLOSE_REMINDER_DISMISS"
    private const val SUBTITLE = "关闭前提醒"
    private const val MAX_WIDTH_DP = 340f
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { dismiss() }
    private var dialog: SmoothDialog? = null
    internal var shows = 0
        private set
    internal var lastTitle = ""
        private set
    internal var lastCountdown = ""
        private set
    internal var lastDetail = ""
        private set

    fun show(
        activity: Activity, title: String, countdown: String, detail: String,
        displaySeconds: Int = AutoClosePolicy.DEFAULT_DISPLAY_SECONDS,
        onReset: () -> Unit,
    ): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { show(activity, title, countdown, detail, displaySeconds, onReset) }
            return true
        }
        if (activity.isFinishing || activity.isDestroyed) return false
        dismiss()
        return runCatching {
            val p = Hooks.panelPalette(activity)
            val dialog = SmoothDialog(activity)
            val card = LinearLayout(activity).apply {
                tag = TAG
                orientation = LinearLayout.VERTICAL
                background = PanelUi.background(activity, p.page, 26f, p.divider)
                clipToOutline = true
            }
            card.overlay.add(PanelWatermark(activity, p.textSecondary))
            val heading = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Hooks.dp(activity, 20f), Hooks.dp(activity, 22f), Hooks.dp(activity, 20f), 0)
            }
            heading.addView(PanelUi.text(activity, title, 21f, p.text, true).apply {
                tag = TITLE_TAG
                isAccessibilityHeading = true
            })
            heading.addView(PanelUi.text(activity, SUBTITLE, 12f, p.textSecondary), LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = Hooks.dp(activity, 8f) })
            card.addView(heading, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            card.addView(PanelUi.text(activity, countdown, 30f, p.accent, true).apply {
                tag = COUNT_TAG
                setPadding(Hooks.dp(activity, 20f), Hooks.dp(activity, 16f), Hooks.dp(activity, 20f), 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            card.addView(PanelUi.text(activity, detail, 13f, p.textSecondary).apply {
                tag = DETAIL_TAG
                setPadding(Hooks.dp(activity, 20f), Hooks.dp(activity, 6f), Hooks.dp(activity, 20f), Hooks.dp(activity, 4f))
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val footer = LinearLayout(activity).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(Hooks.dp(activity, 20f), Hooks.dp(activity, 12f), Hooks.dp(activity, 20f), Hooks.dp(activity, 20f))
            }
            footer.addView(action(activity, p, "重置时长", RESET_TAG, true) {
                dismiss()
                onReset()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            footer.addView(action(activity, p, "不再提示", DISMISS_TAG, false) {
                dismiss()
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Hooks.dp(activity, 10f)
            })
            card.addView(footer, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            dialog.setContentView(card)
            dialog.setCancelable(false)
            dialog.setCanceledOnTouchOutside(false)
            dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.45f)
            dialog.show()
            val metrics = activity.resources.displayMetrics
            val width = minOf(
                (metrics.widthPixels - Hooks.dp(activity, 48f)).coerceAtLeast(Hooks.dp(activity, 200f)),
                Hooks.dp(activity, MAX_WIDTH_DP),
            )
            dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            this.dialog = dialog
            lastTitle = title
            lastCountdown = countdown
            lastDetail = detail
            shows++
            main.removeCallbacks(expire)
            main.postDelayed(expire, displaySeconds.coerceAtLeast(1) * 1000L)
            true
        }.onFailure {
            LogUtil.warn("自动关闭提前提醒弹窗未显示: ${it.javaClass.simpleName}: ${it.message}")
            false
        }.getOrDefault(false)
    }

    private fun action(activity: Activity, p: PanelPalette, label: String, tagId: String, primary: Boolean, click: () -> Unit): TextView =
        PanelUi.text(activity, label, 15f, if (primary) p.text else p.textSecondary, true).apply {
            tag = tagId
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            minimumHeight = Hooks.dp(activity, 50f)
            setPadding(Hooks.dp(activity, 16f), Hooks.dp(activity, 12f), Hooks.dp(activity, 16f), Hooks.dp(activity, 12f))
            background = PanelUi.ripple(activity, if (primary) p.accentSoft else p.surfaceAlt, 16f, p)
            setOnClickListener { click() }
        }

    fun dismiss() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { dismiss() }
            return
        }
        main.removeCallbacks(expire)
        val current = dialog ?: return
        dialog = null
        runCatching { current.dismiss() }
    }

    internal fun clear() {
        dismiss()
        shows = 0
        lastTitle = ""
        lastCountdown = ""
        lastDetail = ""
    }
}
