package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.ColorStateList
import android.graphics.Color
import android.graphics.drawable.RippleDrawable
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.TextView
import xyz.kejiyu.hongguo.LogUtil

internal object AutoCloseBar {
    const val TAG = "KEJIYU_AUTO_CLOSE_BAR"
    const val TEXT_TAG = "KEJIYU_AUTO_CLOSE_BAR_TEXT"
    const val RESET_TAG = "KEJIYU_AUTO_CLOSE_BAR_RESET"
    const val DISMISS_TAG = "KEJIYU_AUTO_CLOSE_BAR_DISMISS"
    private const val ANIM_MS = 180L
    private const val BAR_COLOR = 0xF0222326.toInt()
    private const val BAR_STROKE = 0x33FFFFFF.toInt()
    private const val ACTION_COLOR = 0xFF64B5F6.toInt()
    private val main = Handler(Looper.getMainLooper())
    private val expire = Runnable { dismiss() }
    private val drop = Runnable { detach() }
    private var bar: View? = null
    internal var shows = 0
        private set
    internal var lastMessage = ""
        private set

    fun show(
        activity: Activity?, message: String, resetLabel: String, dismissLabel: String,
        displaySeconds: Int = AutoClosePolicy.DEFAULT_DISPLAY_SECONDS, onReset: () -> Unit,
    ): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { show(activity, message, resetLabel, dismissLabel, displaySeconds, onReset) }
            return true
        }
        val owner = activity ?: return false
        if (owner.isFinishing || owner.isDestroyed) return false
        val decor = owner.window?.decorView as? ViewGroup ?: return false
        detach()
        main.removeCallbacks(expire)
        val view = build(owner, message, resetLabel, dismissLabel, onReset)
        try {
            decor.addView(view, FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply {
                leftMargin = Hooks.dp(owner, 12f)
                rightMargin = Hooks.dp(owner, 12f)
                bottomMargin = Hooks.dp(owner, 88f)
            })
        } catch (error: Throwable) {
            LogUtil.warn("自动关闭提示条未显示: ${error.javaClass.simpleName}: ${error.message}")
            return false
        }
        bar = view
        lastMessage = message
        shows++
        val offset = Hooks.dp(owner, 16f).toFloat()
        view.translationY = offset
        view.animate().translationY(0f).setDuration(ANIM_MS).start()
        main.postDelayed(expire, displaySeconds.coerceIn(1, AutoClosePolicy.MAX_DISPLAY_SECONDS) * 1000L)
        return view.parent != null
    }

    fun dismiss() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            main.post { dismiss() }
            return
        }
        main.removeCallbacks(expire)
        main.removeCallbacks(drop)
        val leaving = bar ?: return
        main.postDelayed(drop, ANIM_MS + 80L)
        leaving.animate().cancel()
        leaving.animate().alpha(0f).setDuration(ANIM_MS).start()
    }

    internal fun clear() {
        main.removeCallbacks(expire)
        detach()
        shows = 0
        lastMessage = ""
    }

    private fun detach() {
        main.removeCallbacks(drop)
        val leaving = bar ?: return
        bar = null
        leaving.animate().cancel()
        (leaving.parent as? ViewGroup)?.removeView(leaving)
    }

    private fun build(
        activity: Activity, message: String, resetLabel: String, dismissLabel: String, onReset: () -> Unit,
    ): View {
        val root = LinearLayout(activity).apply {
            tag = TAG
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.END
            setPadding(Hooks.dp(activity, 12f), Hooks.dp(activity, 10f), Hooks.dp(activity, 12f), 0)
            background = Hooks.roundedBg(activity, BAR_COLOR, 16f, BAR_STROKE, 1f)
            elevation = Hooks.dp(activity, 6f).toFloat()
        }
        val text = PanelUi.text(activity, message, 12.5f, Color.WHITE).apply {
            tag = TEXT_TAG
            maxWidth = Hooks.dp(activity, 264f)
        }
        root.addView(text, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        val actions = LinearLayout(activity).apply { orientation = LinearLayout.HORIZONTAL }
        actions.addView(action(activity, resetLabel, RESET_TAG) {
            dismiss()
            onReset()
        }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
            marginStart = Hooks.dp(activity, 4f)
        })
        actions.addView(action(activity, dismissLabel, DISMISS_TAG) { dismiss() }, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(actions, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return root
    }

    private fun action(activity: Activity, label: String, tagId: String, click: () -> Unit): TextView =
        PanelUi.text(activity, label, 12.5f, ACTION_COLOR, true).apply {
            tag = tagId
            gravity = Gravity.CENTER
            isClickable = true
            isFocusable = true
            minWidth = Hooks.dp(activity, 48f)
            minHeight = Hooks.dp(activity, 48f)
            setPadding(Hooks.dp(activity, 10f), 0, Hooks.dp(activity, 10f), 0)
            background = RippleDrawable(ColorStateList.valueOf(Color.argb(56, 255, 255, 255)), null, null)
            setOnClickListener { click() }
        }
}
