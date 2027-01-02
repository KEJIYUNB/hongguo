package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.Window
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil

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
        val hidden = flags and WindowManager.LayoutParams.FLAG_FULLSCREEN != 0 || ui and View.SYSTEM_UI_FLAG_FULLSCREEN != 0
        states[window] = Snapshot(
            flags and flagMask,
            ui and uiMask,
            window.statusBarColor,
            window.isStatusBarContrastEnforced,
            window.attributes.layoutInDisplayCutoutMode,
            if (Build.VERSION.SDK_INT >= 30) decor.windowInsetsController?.systemBarsAppearance ?: 0 else 0,
            hidden,
        )
        LogUtil.info("状态栏原生快照 | hidden=$hidden | activity=${activity.javaClass.simpleName}")
    }

    @Suppress("DEPRECATION")
    fun restore(activity: Activity, forceVisible: Boolean = false, transparentOverlay: Boolean = false) {
        if (creating || activity.isFinishing || activity.isDestroyed) return
        val window = activity.window
        val snapshot = states[window] ?: return
        val decor = window.decorView
        val overlay = forceVisible && transparentOverlay
        var flags = if (forceVisible) snapshot.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN.inv() else snapshot.flags
        if (overlay) flags = (flags and WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS.inv()) or
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
        if (window.attributes.flags and flagMask != flags) window.setFlags(flags, flagMask)
        val color = if (overlay) Color.TRANSPARENT else snapshot.color
        val contrast = !overlay && snapshot.contrast
        if (window.statusBarColor != color) window.statusBarColor = color
        if (window.isStatusBarContrastEnforced != contrast) window.isStatusBarContrastEnforced = contrast
        val cutout = if (overlay) {
            if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        } else snapshot.cutout
        val attributes = window.attributes
        if (attributes.layoutInDisplayCutoutMode != cutout) {
            attributes.layoutInDisplayCutoutMode = cutout
            window.attributes = attributes
        }
        var nativeUi = if (forceVisible) snapshot.ui and View.SYSTEM_UI_FLAG_FULLSCREEN.inv() else snapshot.ui
        if (overlay) nativeUi = (nativeUi or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN) and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR.inv()
        val ui = (decor.systemUiVisibility and uiMask.inv()) or nativeUi
        if (decor.systemUiVisibility != ui) decor.systemUiVisibility = ui
        if (Build.VERSION.SDK_INT >= 30) {
            decor.windowInsetsController?.apply {
                val light = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                val appearance = if (overlay) snapshot.appearance and light.inv() else snapshot.appearance
                if ((systemBarsAppearance and light) != (appearance and light)) setSystemBarsAppearance(appearance, light)
                val hidden = snapshot.hidden && !forceVisible
                val visible = decor.rootWindowInsets?.isVisible(WindowInsets.Type.statusBars())
                if (visible == null || visible == hidden) {
                    if (hidden) hide(WindowInsets.Type.statusBars()) else show(WindowInsets.Type.statusBars())
                    LogUtil.info("状态栏原生快照恢复 | hidden=$hidden | forceVisible=$forceVisible | overlay=$overlay | activity=${activity.javaClass.simpleName}")
                }
            }
        }
        decor.requestApplyInsets()
    }
}
