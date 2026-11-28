package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import java.util.WeakHashMap

internal object NativeStatusBarState {
    private val states = WeakHashMap<Window, Snapshot>()
    private val createDepth = ThreadLocal<Int>()
    val creating: Boolean get() = (createDepth.get() ?: 0) > 0

    fun beginCreate() { createDepth.set((createDepth.get() ?: 0) + 1) }
    fun endCreate() { createDepth.set(((createDepth.get() ?: 0) - 1).coerceAtLeast(0)) }

    private data class Snapshot(
        val flags: Int,
        val ui: Int,
        val color: Int,
        val contrast: Boolean,
        val cutout: Int,
        val appearance: Int,
        val hidden: Boolean,
    )

    private val flagMask = WindowManager.LayoutParams.FLAG_FULLSCREEN or WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS or
        WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
    private val uiMask = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR

    @Suppress("DEPRECATION")
    fun capture(activity: Activity) {
        if (creating || activity.isFinishing || activity.isDestroyed) return
        val window = activity.window
        if (states.containsKey(window)) return
        val decor = window.decorView
        val flags = window.attributes.flags
        val ui = decor.systemUiVisibility
        states[window] = Snapshot(
            flags and flagMask,
            ui and uiMask,
            window.statusBarColor,
            window.isStatusBarContrastEnforced,
            window.attributes.layoutInDisplayCutoutMode,
            if (Build.VERSION.SDK_INT >= 30) decor.windowInsetsController?.systemBarsAppearance ?: 0 else 0,
            flags and WindowManager.LayoutParams.FLAG_FULLSCREEN != 0 || ui and View.SYSTEM_UI_FLAG_FULLSCREEN != 0,
        )
    }

    @Suppress("DEPRECATION")
    fun restore(activity: Activity) {
        if (creating || activity.isFinishing || activity.isDestroyed) return
        val window = activity.window
        val snapshot = states[window] ?: return
        val decor = window.decorView
        window.setFlags(snapshot.flags, flagMask)
        window.statusBarColor = snapshot.color
        window.isStatusBarContrastEnforced = snapshot.contrast
        val attributes = window.attributes
        if (attributes.layoutInDisplayCutoutMode != snapshot.cutout) {
            attributes.layoutInDisplayCutoutMode = snapshot.cutout
            window.attributes = attributes
        }
        val ui = (decor.systemUiVisibility and uiMask.inv()) or snapshot.ui
        if (decor.systemUiVisibility != ui) decor.systemUiVisibility = ui
        if (Build.VERSION.SDK_INT >= 30) {
            decor.windowInsetsController?.apply {
                setSystemBarsAppearance(snapshot.appearance, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
                if (snapshot.hidden) hide(WindowInsets.Type.statusBars()) else show(WindowInsets.Type.statusBars())
            }
        }
        decor.requestApplyInsets()
    }
}
