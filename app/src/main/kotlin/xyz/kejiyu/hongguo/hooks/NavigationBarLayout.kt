package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil

internal object NavigationInsetPolicy {
    fun requiredExtra(currentExtra: Int, overlap: Int, inset: Int, hidden: Boolean): Int =
        if (hidden) 0 else (currentExtra.toLong() + overlap).coerceIn(0L, inset.coerceAtLeast(0).toLong()).toInt()
}

internal object NavigationBarLayout {
    private val states = WeakHashMap<Window, State>()

    @Suppress("DEPRECATION")
    fun apply(activity: Activity, hidden: Boolean) {
        if (activity.isFinishing || activity.isDestroyed) return
        val window = activity.window
        val decor = window.decorView
        if (!hidden) {
            val state = states.remove(window) ?: return
            state.release(window)
            return
        }
        val state = states.getOrPut(window) { State(window).also { it.capture(window); it.observe(decor) } }
        state.hidden = true
        val topMask = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_FULLSCREEN
        val topFlags = decor.systemUiVisibility and topMask
        var flags = (decor.systemUiVisibility and topMask.inv()) or topFlags
        state.saveColors(window)
        window.navigationBarColor = Color.TRANSPARENT
        window.isNavigationBarContrastEnforced = false
        flags = flags or View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        if (decor.systemUiVisibility != flags) decor.systemUiVisibility = flags
        if (Build.VERSION.SDK_INT >= 30) {
            decor.windowInsetsController?.apply {
                hide(WindowInsets.Type.navigationBars())
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }
        state.recordApplied(decor)
        state.update()
        decor.requestApplyInsets()
        state.schedule()
    }

    private class State(window: Window) : ViewTreeObserver.OnGlobalLayoutListener, View.OnAttachStateChangeListener, Runnable {
        private val windowRef = WeakReference(window)
        private var contentRef: WeakReference<View>? = null
        private var extraLeft = 0
        private var extraRight = 0
        private var extraBottom = 0
        private var lastLeft = Int.MIN_VALUE
        private var lastRight = Int.MIN_VALUE
        private var lastBottom = Int.MIN_VALUE
        private var observer: ViewTreeObserver? = null
        private var queued = false
        private var applying = false
        private var savedColor: Int? = null
        private var savedContrast = true
        private var savedUi = 0
        private var appliedUi = 0
        private var savedBehavior = 0
        private var nativeHidden = false
        private val uiMask = View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_IMMERSIVE or View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        var hidden = false

        @Suppress("DEPRECATION")
        fun capture(window: Window) {
            val decor = window.decorView
            savedUi = decor.systemUiVisibility and uiMask
            nativeHidden = savedUi and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0 ||
                Build.VERSION.SDK_INT >= 30 && decor.rootWindowInsets?.isVisible(WindowInsets.Type.navigationBars()) == false
            if (Build.VERSION.SDK_INT >= 30) savedBehavior = decor.windowInsetsController?.systemBarsBehavior ?: 0
        }

        @Suppress("DEPRECATION")
        fun recordApplied(decor: View) { appliedUi = decor.systemUiVisibility and uiMask }

        @Suppress("DEPRECATION")
        fun release(window: Window) {
            val decor = window.decorView
            observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
            observer = null
            decor.removeOnAttachStateChangeListener(this)
            decor.removeCallbacks(this)
            queued = false
            val content = contentRef?.get()
            val lp = content?.layoutParams as? ViewGroup.MarginLayoutParams
            if (lp != null) {
                if (lp.leftMargin == lastLeft) lp.leftMargin -= extraLeft
                if (lp.rightMargin == lastRight) lp.rightMargin -= extraRight
                if (lp.bottomMargin == lastBottom) lp.bottomMargin -= extraBottom
                content.layoutParams = lp
            }
            restoreColors(window)
            val hostChanged = decor.systemUiVisibility and uiMask != appliedUi
            if (!hostChanged) {
                val flags = (decor.systemUiVisibility and uiMask.inv()) or savedUi
                if (decor.systemUiVisibility != flags) decor.systemUiVisibility = flags
                if (Build.VERSION.SDK_INT >= 30) decor.windowInsetsController?.apply {
                    if (nativeHidden) hide(WindowInsets.Type.navigationBars()) else show(WindowInsets.Type.navigationBars())
                }
            }
            if (Build.VERSION.SDK_INT >= 30) decor.windowInsetsController?.apply {
                if (systemBarsBehavior == WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE) systemBarsBehavior = savedBehavior
            }
            decor.requestApplyInsets()
        }

        fun observe(decor: View) {
            decor.addOnAttachStateChangeListener(this)
            attachObserver(decor)
        }

        private fun attachObserver(view: View) {
            val current = view.viewTreeObserver
            if (observer === current) return
            observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
            observer = current
            current.addOnGlobalLayoutListener(this)
        }

        override fun onViewAttachedToWindow(view: View) {
            attachObserver(view)
            view.requestApplyInsets()
            schedule()
        }

        override fun onViewDetachedFromWindow(view: View) {
            observer?.takeIf { it.isAlive }?.removeOnGlobalLayoutListener(this)
            observer = null
            view.removeCallbacks(this)
            queued = false
        }

        override fun onGlobalLayout() { schedule() }

        fun schedule() {
            val decor = windowRef.get()?.decorView ?: return
            if (queued || applying || !decor.isAttachedToWindow) return
            queued = true
            decor.postOnAnimation(this)
        }

        override fun run() {
            queued = false
            update()
        }

        @Suppress("DEPRECATION")
        fun saveColors(window: Window) {
            if (savedColor != null) return
            savedColor = window.navigationBarColor
            savedContrast = window.isNavigationBarContrastEnforced
        }

        @Suppress("DEPRECATION")
        fun restoreColors(window: Window) {
            val color = savedColor ?: return
            if (window.navigationBarColor == Color.TRANSPARENT) window.navigationBarColor = color
            if (!window.isNavigationBarContrastEnforced) window.isNavigationBarContrastEnforced = savedContrast
            savedColor = null
        }

        @Suppress("DEPRECATION")
        fun update() {
            if (applying) return
            val window = windowRef.get() ?: return
            val decor = window.decorView
            val content = decor.findViewById<View>(android.R.id.content) ?: return
            val lp = content.layoutParams as? ViewGroup.MarginLayoutParams ?: return
            val insets = decor.rootWindowInsets ?: return
            if (contentRef?.get() !== content) {
                contentRef = WeakReference(content)
                extraLeft = 0
                extraRight = 0
                extraBottom = 0
                lastLeft = Int.MIN_VALUE
                lastRight = Int.MIN_VALUE
                lastBottom = Int.MIN_VALUE
            }
            if (lp.leftMargin != lastLeft) extraLeft = 0
            if (lp.rightMargin != lastRight) extraRight = 0
            if (lp.bottomMargin != lastBottom) extraBottom = 0
            if (!hidden && (content.width <= 0 || content.height <= 0 || content.isLayoutRequested)) return
            applying = true
            try {
                val nav = if (Build.VERSION.SDK_INT >= 30) {
                    val values = insets.getInsets(WindowInsets.Type.navigationBars())
                    Rect(values.left, 0, values.right, values.bottom)
                } else {
                    Rect(
                        minOf(insets.systemWindowInsetLeft, insets.stableInsetLeft),
                        0,
                        minOf(insets.systemWindowInsetRight, insets.stableInsetRight),
                        minOf(insets.systemWindowInsetBottom, insets.stableInsetBottom),
                    )
                }
                val bounds = if (Build.VERSION.SDK_INT >= 30) window.windowManager.currentWindowMetrics.bounds else {
                    val origin = IntArray(2)
                    decor.getLocationOnScreen(origin)
                    Rect(origin[0], origin[1], origin[0] + decor.width, origin[1] + decor.height)
                }
                val location = IntArray(2)
                content.getLocationOnScreen(location)
                val left = NavigationInsetPolicy.requiredExtra(extraLeft, bounds.left + nav.left - location[0], nav.left, hidden)
                val right = NavigationInsetPolicy.requiredExtra(extraRight, location[0] + content.width - bounds.right + nav.right, nav.right, hidden)
                val bottom = NavigationInsetPolicy.requiredExtra(extraBottom, location[1] + content.height - bounds.bottom + nav.bottom, nav.bottom, hidden)
                val changed = left != extraLeft || right != extraRight || bottom != extraBottom
                lp.leftMargin += left - extraLeft
                lp.rightMargin += right - extraRight
                lp.bottomMargin += bottom - extraBottom
                extraLeft = left
                extraRight = right
                extraBottom = bottom
                lastLeft = lp.leftMargin
                lastRight = lp.rightMargin
                lastBottom = lp.bottomMargin
                if (changed) {
                    content.layoutParams = lp
                    content.requestLayout()
                    LogUtil.info("系统导航安全区 | hidden=$hidden | nav=${nav.left},${nav.right},${nav.bottom} | extra=$left,$right,$bottom")
                }
            } catch (error: Exception) {
                LogUtil.warn("系统导航安全区更新失败: ${error.javaClass.simpleName}: ${error.message}")
            } finally {
                applying = false
            }
        }
    }
}
