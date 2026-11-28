package xyz.kejiyu.hongguo

import android.app.Activity
import android.app.Dialog
import android.content.Context
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.Window
import android.view.WindowManager
import android.view.animation.AccelerateInterpolator
import android.view.animation.DecelerateInterpolator

class SmoothDialog(
    context: Context,
    private val enterOffsetDp: Float = 10f,
    private val enterScale: Float = 0.98f,
) : Dialog(context) {

    private var animationRoot: View? = null
    private var targetWidth = ViewGroup.LayoutParams.WRAP_CONTENT
    private var targetHeight = ViewGroup.LayoutParams.WRAP_CONTENT
    private var targetDimAmount = 0.56f
    private var targetSoftInputMode: Int? = null
    private var dismissing = false
    private var dismissCompleted = false
    private var afterDismiss: (() -> Unit)? = null

    init {
        requestWindowFeature(Window.FEATURE_NO_TITLE)
        window?.setWindowAnimations(0)
    }

    override fun setContentView(view: View) {
        view.clipToOutline = true
        (view as? ViewGroup)?.clipChildren = true
        animationRoot = view
        super.setContentView(view)
    }

    override fun setContentView(view: View, params: ViewGroup.LayoutParams?) {
        view.clipToOutline = true
        (view as? ViewGroup)?.clipChildren = true
        animationRoot = view
        super.setContentView(view, params)
    }

    fun configureWindow(
        widthFraction: Float,
        heightFraction: Float? = null,
        dimAmount: Float = 0.56f,
        softInputMode: Int? = null,
    ) {
        val dm = context.resources.displayMetrics
        targetWidth = (dm.widthPixels * widthFraction.coerceIn(0.50f, 1f)).toInt()
        targetHeight = heightFraction?.let {
            (dm.heightPixels * it.coerceIn(0.30f, 1f)).toInt()
        } ?: ViewGroup.LayoutParams.WRAP_CONTENT
        targetDimAmount = dimAmount.coerceIn(0f, 1f)
        targetSoftInputMode = softInputMode
        applyWindowConfig(applySize = isShowing)
    }

    override fun show() {
        if (isShowing) return

        dismissing = false
        dismissCompleted = false
        prepareEnterState()
        applyWindowConfig(applySize = false)
        super.show()
        applyWindowConfig(applySize = true)

        animationRoot?.post {
            val root = animationRoot ?: return@post
            if (!isShowing || dismissing) return@post
            root.animate().cancel()
            root.animate()
                .alpha(1f)
                .translationY(0f)
                .scaleX(1f)
                .scaleY(1f)
                .setDuration(190L)
                .setInterpolator(DecelerateInterpolator(1.7f))
                .start()
        }
    }

    fun dismissAfter(action: () -> Unit) {
        afterDismiss = action
        dismiss()
    }

    override fun dismiss() {
        if (dismissCompleted) return
        if (!isShowing || activityIsClosing()) {
            completeDismiss()
            return
        }
        if (dismissing) return
        dismissing = true

        val root = animationRoot
        if (root == null || !root.isAttachedToWindow) {
            completeDismiss()
            return
        }

        root.animate().cancel()
        root.animate()
            .alpha(0f)
            .translationY(dp(6f))
            .scaleX(0.985f)
            .scaleY(0.985f)
            .setDuration(120L)
            .setInterpolator(AccelerateInterpolator(1.25f))
            .withEndAction { completeDismiss() }
            .start()
    }

    private fun prepareEnterState() {
        animationRoot?.apply {
            animate().cancel()
            alpha = 0f
            translationY = dp(enterOffsetDp)
            scaleX = enterScale
            scaleY = enterScale
        }
    }

    private fun applyWindowConfig(applySize: Boolean) {
        window?.apply {
            setBackgroundDrawable(ColorDrawable(Color.TRANSPARENT))
            addFlags(WindowManager.LayoutParams.FLAG_DIM_BEHIND)
            attributes = attributes.apply {
                dimAmount = targetDimAmount
                gravity = Gravity.CENTER
                windowAnimations = 0
            }
            targetSoftInputMode?.let(::setSoftInputMode)
            if (applySize) setLayout(targetWidth, targetHeight)
        }
    }

    private fun completeDismiss() {
        if (dismissCompleted) return
        dismissCompleted = true
        animationRoot?.animate()?.cancel()
        try {
            super.dismiss()
        } catch (_: Throwable) {}
        val callback = afterDismiss
        afterDismiss = null
        callback?.invoke()
    }

    private fun activityIsClosing(): Boolean {
        val activity = context as? Activity ?: return false
        return activity.isFinishing || (Build.VERSION.SDK_INT >= 17 && activity.isDestroyed)
    }

    private fun dp(value: Float): Float = value * context.resources.displayMetrics.density
}
