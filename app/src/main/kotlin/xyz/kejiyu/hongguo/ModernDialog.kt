package xyz.kejiyu.hongguo

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.TextView

object ModernDialog {

    fun showConfirm(
        activity: Activity,
        title: String,
        message: String,
        positiveText: String,
        negativeText: String = "取消",
        onNegative: (() -> Unit)? = null,
        onPositive: () -> Unit,
    ) {
        if (activity.isFinishing) return

        val dialog = SmoothDialog(activity)
        dialog.setCanceledOnTouchOutside(true)

        val root = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(activity, 22f), dp(activity, 22f), dp(activity, 22f), dp(activity, 18f))
            background = rounded(
                activity.getColor(R.color.surface),
                dp(activity, 26f).toFloat(),
                activity.getColor(R.color.border),
                dp(activity, 1f),
            )
        }

        root.addView(TextView(activity).apply {
            text = title
            textSize = 20f
            setTextColor(activity.getColor(R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            includeFontPadding = false
        })

        root.addView(TextView(activity).apply {
            text = message
            textSize = 14f
            setTextColor(activity.getColor(R.color.text_secondary))
            includeFontPadding = false
            setLineSpacing(0f, 1.12f)
            setPadding(0, dp(activity, 10f), 0, dp(activity, 20f))
        })

        val buttons = LinearLayout(activity).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
        }

        val cancel = TextView(activity).apply {
            text = negativeText
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(activity.getColor(R.color.text_primary))
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = rounded(activity.getColor(R.color.button_secondary), dp(activity, 15f).toFloat())
            isClickable = true
            isFocusable = true
            setOnClickListener {
                if (onNegative == null) dialog.dismiss() else dialog.dismissAfter(onNegative)
            }
        }

        val confirm = TextView(activity).apply {
            text = positiveText
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            setTypeface(typeface, android.graphics.Typeface.BOLD)
            background = rounded(activity.getColor(R.color.accent), dp(activity, 15f).toFloat())
            isClickable = true
            isFocusable = true
            setOnClickListener {
                dialog.dismissAfter(onPositive)
            }
        }

        buttons.addView(cancel, LinearLayout.LayoutParams(0, dp(activity, 48f), 1f).apply {
            marginEnd = dp(activity, 6f)
        })
        buttons.addView(confirm, LinearLayout.LayoutParams(0, dp(activity, 48f), 1f).apply {
            marginStart = dp(activity, 6f)
        })
        root.addView(buttons, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))

        dialog.setContentView(root)
        dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.52f)
        dialog.show()
    }

    private fun rounded(color: Int, radius: Float, strokeColor: Int? = null, strokeWidth: Int = 0): GradientDrawable =
        GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            setColor(color)
            cornerRadius = radius
            if (strokeColor != null && strokeWidth > 0) setStroke(strokeWidth, strokeColor)
        }

    private fun dp(activity: Activity, value: Float): Int =
        (value * activity.resources.displayMetrics.density + 0.5f).toInt()
}
