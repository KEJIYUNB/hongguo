package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.os.Build
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.WindowManager
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.refreshOneShortVideoHolder(
    holder: Any,
    configuration: android.content.res.Configuration,
) {
    try {
        holder.javaClass.getMethod(gNames.shortConfigMethod, android.content.res.Configuration::class.java)
            .invoke(holder, configuration)
    } catch (_: Throwable) {}
    shortVideoHolderRoot(holder)?.requestLayout()
}

internal fun Hooks.refreshShortVideoWindowLayout(act: Activity) {
    if (act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return
    val configuration = act.resources.configuration
    val holders = LinkedHashSet<Any>()

    for (fragment in shortSeriesFragmentSnapshot().asReversed()) {
        if (activityFromFragment(fragment) !== act) continue
        for (fieldName in gNames.seriesLayoutFields) {
            val view = findFieldValue(fragment, fieldName) as? View ?: continue
            try { view.requestLayout() } catch (_: Throwable) {}
        }
        try {
            val pager = fragment.javaClass.getMethod(gNames.seriesPagerGetter).invoke(fragment) ?: continue
            val holder = pager.javaClass.getMethod(gNames.seriesHolderGetter).invoke(pager) ?: continue
            registerShortVideoHolder(holder)
            holders.add(holder)
        } catch (_: Throwable) {}
    }

    for ((holder, _) in shortVideoHolderSnapshot().asReversed()) {
        if (!isShortVideoHolderVisible(holder) || !isInsideCurrentActivityDecor(shortVideoHolderRoot(holder))) continue
        holders.add(holder)
    }
    for (holder in holders) refreshOneShortVideoHolder(holder, configuration)
}

internal fun Hooks.applyWindowedTop(act: Activity) {
    try {
        val window = act.window ?: return
        val decor = window.decorView

        fun applyOnce() {

            window.clearFlags(
                WindowManager.LayoutParams.FLAG_FULLSCREEN or
                    WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS
            )
            window.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
            if (Build.VERSION.SDK_INT >= 28) {
                val attrs = window.attributes
                attrs.layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_DEFAULT
                window.attributes = attrs
            }

            if (Build.VERSION.SDK_INT >= 30) {

                @Suppress("DEPRECATION")
                decor.systemUiVisibility = decor.systemUiVisibility and
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN.inv() and
                    View.SYSTEM_UI_FLAG_FULLSCREEN.inv() and
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY.inv()
                applyNavigationBarPolicy(act)
                window.statusBarColor = Color.TRANSPARENT
                decor.windowInsetsController?.apply {
                    setSystemBarsAppearance(
                        0,
                        WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or
                            if (Build.VERSION.SDK_INT >= 35) transparentCaptionBarAppearance() else 0,
                    )
                    var topTypes = WindowInsets.Type.statusBars() or WindowInsets.Type.captionBar()
                    if (Build.VERSION.SDK_INT >= 34) {
                        topTypes = topTypes or WindowInsets.Type.systemOverlays()
                    }
                    hide(topTypes)
                    systemBarsBehavior =
                        WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                }
            } else {

                @Suppress("DEPRECATION")
                decor.systemUiVisibility = decor.systemUiVisibility or
                    View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
                    View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_FULLSCREEN or
                    View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
                window.statusBarColor = Color.BLACK
            }
            decor.requestApplyInsets()
            updateSeriesMallTopMargin(act, true)
        }

        applyOnce()

        for (delay in longArrayOf(120L, 360L)) mainHandler.postDelayed({
            if (!act.isFinishing && isWindowedMode(act) && shouldHideStatusBar(act)) {
                applyOnce()
                refreshShortVideoWindowLayout(act)
            }
        }, delay)
    } catch (e: Throwable) {
        LogUtil.warn("apply windowed mode failed: $e")
    }
}

internal fun Hooks.reapplyAfterWindowModeChange(
    act: Activity?,
    reason: String,
    refreshLayout: Boolean = true,
) {
    if (act == null || !gMasterOn) return
    for (delay in longArrayOf(0L, 180L)) mainHandler.postDelayed({
        if (act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return@postDelayed
        val windowed = isWindowedMode(act)
        if (gLastWindowedMode != windowed) {
            gLastWindowedMode = windowed
            LogUtil.info("window mode -> ${if (windowed) "windowed" else "fullscreen"}, reason=$reason")
        }
        applyStatusBarPolicy(act)
        applyNavigationBarPolicy(act)
        if (refreshLayout) refreshShortVideoWindowLayout(act)
    }, delay)
}

internal fun Hooks.reapplySeriesPageState(
    owner: Any?,
    reason: String,
    refreshLayout: Boolean = true,
) {
    val act = owner as? Activity ?: activityFromFragment(owner) ?: return
    reapplyAfterWindowModeChange(act, reason, refreshLayout)
    mainHandler.postDelayed({
        if (act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return@postDelayed
        if (gRestoreControlsOnPause && gAppForeground) {
            refreshVideoPauseState("series-window:$reason")
        }
        scanAllWindows()
    }, 80L)
}

internal fun Hooks.applyCleanTop(act: Activity?) {
    if (act == null || NativeStatusBarState.creating || !shouldHideStatusBar(act)) return
    NativeStatusBarState.capture(act)
    if (isWindowedMode(act)) {
        applyWindowedTop(act)
        return
    }
    try {
        val window = act.window ?: return
        val decor = window.decorView

        if (Build.VERSION.SDK_INT >= 30) {
            applyNavigationBarPolicy(act)
        }
        if (Build.VERSION.SDK_INT >= 28) {
            val attrs = window.attributes
            attrs.layoutInDisplayCutoutMode = if (Build.VERSION.SDK_INT >= 30) {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS
            } else {
                WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
            window.attributes = attrs
        }

        window.clearFlags(WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        if (Build.VERSION.SDK_INT >= 29) {
            runCatching { window.isStatusBarContrastEnforced = false }
        }
        window.addFlags(
            WindowManager.LayoutParams.FLAG_FULLSCREEN or
                WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS
        )
        window.statusBarColor = Color.TRANSPARENT

        if (Build.VERSION.SDK_INT >= 30) {
            decor.windowInsetsController?.apply {
                setSystemBarsAppearance(0, WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
                var topTypes = WindowInsets.Type.statusBars() or WindowInsets.Type.captionBar()
                if (Build.VERSION.SDK_INT >= 34) topTypes = topTypes or WindowInsets.Type.systemOverlays()
                hide(topTypes)
                systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            }
        }

        @Suppress("DEPRECATION")
        decor.systemUiVisibility = decor.systemUiVisibility or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or
            View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_FULLSCREEN or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY
        decor.requestApplyInsets()
        updateSeriesMallTopMargin(act, true)
    } catch (_: Exception) {}
}
internal fun Hooks.showStatusBar(act: Activity?) {
    if (act == null || NativeStatusBarState.creating) return
    try {
        NativeStatusBarState.capture(act)
        applyNavigationBarPolicy(act)
        val keepVisible = StatusScreenRules.keepVisible(act)
        val paused = shouldShowStatusBarOnPause(act)
        NativeStatusBarState.restore(act, forceVisible = keepVisible || paused,
            transparentOverlay = paused && !keepVisible && isFullscreenPlaybackActivity(act, landscapeOnly = true))
        updateSeriesMallTopMargin(act, false)
        StatusBarContrast.refresh(act)
    } catch (error: Exception) {
        LogUtil.warn("原生顶部状态恢复失败: ${error.javaClass.simpleName}: ${error.message}")
    }
}

internal fun Hooks.applyNavigationBarPolicy(act: Activity?) {
    if (act == null || NativeStatusBarState.creating) return
    val hidden = NavigationBarPolicy.shouldHide(gMasterOn, gNavBarOff, isWindowedMode(act),
        isFullscreenPlaybackActivity(act, landscapeOnly = true))
    try {
        NavigationBarLayout.apply(act, hidden)
    } catch (error: Throwable) {
        LogUtil.error("系统导航栏策略应用失败 | activity=${act.javaClass.name} | hidden=$hidden", error)
    }
}

internal fun Hooks.qualityNoticeBlockingEnabled(): Boolean {
    return gMasterOn && gMaxQualityOn && gHideQualityNoticeOn
}

internal fun Hooks.isKnownQualityNoticeView(view: View?): Boolean {
    if (view == null) return false
    return synchronized(gKnownQualityNoticeViews) { gKnownQualityNoticeViews.containsKey(view) } ||
        synchronized(gQualityNoticeInlineViews) { gQualityNoticeInlineViews.containsKey(view) }
}
