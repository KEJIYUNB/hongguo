package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View

internal fun Hooks.onVideoScroll(view: View, state: Int) {
    LegacySwipeViewport.update(view, state)
    if (state == 0) ProgressPin.idle(view)
    if ((state != 0) == gVideoScrolling.containsKey(view)) return
    if (!isVideoEventView(view)) return
    var parent = view.parent as? View
    var pagerFound = false
    repeat(6) {
        val current = parent ?: return@repeat
        val name = current.javaClass.name
        if (name == "androidx.viewpager2.widget.ViewPager2" || name.contains("SingleViewPager2Container")) pagerFound = true
        parent = current.parent as? View
    }
    if (!pagerFound) return
    if (state != 0) {
        resetManualSpeed()
        gVideoScrolling[view] = true
        gVideoTransitionUntil = android.os.SystemClock.uptimeMillis() + 300L
        clearNativeSpeedHold()
        cancelVideoStateRefresh()
        cancelPendingPause()
        if (gVideoPaused) commitVideoPaused(false, "video-scroll")
        ProgressPin.start(view)
    } else {
        gVideoScrolling.remove(view)
        gVideoTransitionUntil = android.os.SystemClock.uptimeMillis() + 240L
        enqueueUiRoot(view.parent as? View ?: view)
        refreshVideoPauseState("video-scroll-idle")
        PreplayOverlayRecovery.schedule()
    }
}

internal fun Hooks.startPeriodicScan() {
    val activity = gCurrentActivity ?: return
    AutoFullscreen.resume(activity)
    if (gUiActive && gUiOwner?.get() === activity) return
    val changed = gUiOwner?.get() !== activity
    if (changed) {
        stopPeriodicScan()
        gUiOwner = java.lang.ref.WeakReference(activity)
    }
    gUiActive = true
    if (activity.javaClass.name == "com.dragon.read.pages.main.MainFragmentActivity" &&
        gStartupGraceOwner?.get() !== activity) {
        gStartupGraceOwner = java.lang.ref.WeakReference(activity)
        gStartupGraceUntil = android.os.SystemClock.uptimeMillis() + 2500L
        mainHandler.postDelayed({
            if (gUiActive && gCurrentActivity === activity) requestUiRefresh()
        }, 2600L)
    }
    pauseRecovery.start()
    val decor = activity.window?.decorView
    val owner = java.lang.ref.WeakReference(activity)
    if (decor != null) {
        val observer = decor.viewTreeObserver
        val listener = android.view.ViewTreeObserver.OnWindowFocusChangeListener { focused ->
            if (focused && gUiActive && gCurrentActivity === owner.get()) {
                owner.get()?.let { AutoFullscreen.resume(it) }
                pauseRecovery.invalidate()
                refreshVideoPauseState("window-focus")
                PreplayOverlayRecovery.schedule()
                StartupPlaybackBlock.schedule()
            }
        }
        gUiFocusObserver = observer
        gUiFocusListener = listener
        observer.addOnWindowFocusChangeListener(listener)
    }
    val observed = currentShortVideoHolder()?.let { liveHolderPaused(it.first) } ?: detectPausedFromVideoLayers()
    commitVideoPaused(observed ?: (!changed && gVideoPaused), "ui-session-start")
    StatusBarContrast.refresh(activity, invalidate = true)
    refreshVideoPauseState("ui-session-start")
    PreplayOverlayRecovery.schedule()
    StartupPlaybackBlock.schedule()
    requestUiRefresh()
    if (changed) {
        val owner = java.lang.ref.WeakReference(activity)
        for (delay in longArrayOf(0L, 60L, 120L, 200L, 300L, 450L, 650L, 900L, 1250L, 1700L, 2300L, 3000L)) {
            mainHandler.postDelayed({
                val act = owner.get()
                if (gUiActive && gCurrentActivity === act && gMasterOn && gBottomTabsOn && bottomTabsHidden()) {
                    val frame = findNativeMainBottomFrame(act)
                    if (frame == null || frame.visibility != View.GONE) requestUiRefresh()
                }
            }, delay)
        }
    }
}

internal fun Hooks.keepPausedViewport(activity: Activity?): Boolean {
    if (activity == null || activity !== gCurrentActivity || !gMasterOn || activity.isFinishing ||
        activity.isDestroyed || activity.isChangingConfigurations) return false
    if (LiquidGlassBar.retainingDock(activity.window.decorView)) return true
    return VideoBackground.hasCurrentBackdrop() || gBottomTabsOn && homeTabReserves.any { (pager, reserve) ->
        reserve?.pager == 0 && isInsideCurrentActivityDecor(pager)
    }
}

internal fun Hooks.stopPlaybackViewport(pausing: Activity?) {
    if (keepPausedViewport(pausing)) return
    VideoBackground.restore()
    updateHomeTabReserves(null)
    for (layer in homeControlInsets.keys.toList()) forgetHomeControl(layer)
    for (pager in homeTabReserves.keys.toList()) pager.removeOnAttachStateChangeListener(homePagerDetach)
    homeTabReserves.clear()
}

internal fun Hooks.stopPeriodicScan(pausing: Activity? = null) {
    removeStartupDrawGuard()
    LegacySwipeViewport.stop()
    ProgressPin.stop()
    PauseTopInsets.stop(pausing)
    StatusBarContrast.stop()
    StartupPlaybackBlock.onUiStopped()
    PreplayOverlayRecovery.onUiStopped()
    stopPlaybackViewport(pausing)
    resetManualSpeed()
    val observer = gUiFocusObserver?.takeIf { it.isAlive } ?: gUiOwner?.get()?.window?.decorView?.viewTreeObserver
    gUiFocusListener?.let { if (observer?.isAlive == true) observer.removeOnWindowFocusChangeListener(it) }
    gUiFocusObserver = null
    gUiFocusListener = null
    gUiActive = false
    pauseRecovery.stop()
    clearNativeSpeedHold()
    cancelDefaultSpeedApply()
    cancelVideoStateRefresh()
    pauseUiRetry?.let { mainHandler.removeCallbacks(it) }
    pauseUiRetry = null
    gUiFrameRoot?.get()?.removeCallbacks(gUiFrameTask)
    mainHandler.removeCallbacks(gUiFrameTask)
    gUiFrameRoot = null
    gUiScheduled = false
    gUiFullRefresh = false
    gUiPendingRoots.clear()
    val guards = gUiDrawGuards.values.toList()
    for (guard in guards) guard.run()
    gUiDrawGuards.clear()
    gVideoScrolling.clear()
    gVideoTransitionUntil = 0L
    gPlaybackControlTouches.clear()
    gPlaybackControlTouchOwner = null
    cancelPendingPause()
}

internal fun Hooks.reapplyOpacityTargets() {
    fun applyViews(control: OpacityControl, views: Collection<View>) {
        for (view in views) if (opacityEnabled(control)) applyOpacity(view, control) else clearOpacity(view, control)
    }
    applyViews(OpacityControl.HOME_TABS, synchronized(gKnownHomeTabViews) { gKnownHomeTabViews.keys.toList() })
    applyViews(OpacityControl.HOME_MENU, synchronized(gKnownHomeMenuViews) { gKnownHomeMenuViews.keys.toList() })
    applyViews(OpacityControl.HOME_SEARCH, synchronized(gKnownHomeSearchViews) { gKnownHomeSearchViews.keys.toList() })
    applyViews(OpacityControl.VIDEO_INFO, synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews.keys.toList() })
    applyViews(OpacityControl.DANMAKU, synchronized(gKnownDanmakuViews) { gKnownDanmakuViews.keys.toList() })
    applyViews(OpacityControl.FULLSCREEN_WATCH, synchronized(gKnownFullscreenWatchViews) { gKnownFullscreenWatchViews.keys.toList() })
    applyViews(OpacityControl.PROGRESS, synchronized(gUiProgressTargets) { gUiProgressTargets.keys.toList() })
    val series = mutableSetOf<View>()
    synchronized(gKnownFeedSeriesEntryViews) { series.addAll(gKnownFeedSeriesEntryViews.keys) }
    synchronized(gKnownFullSeriesEntryViews) { series.addAll(gKnownFullSeriesEntryViews.keys) }
    synchronized(gKnownSeriesToolbars) { series.addAll(gKnownSeriesToolbars.keys) }
    applyViews(OpacityControl.PLAYER, series)
    val right = synchronized(gKnownRightControlViews) { gKnownRightControlViews.entries.map { it.key to it.value } }
    for ((view, kind) in right) {
        val control = opacityControlForRight(kind)
        if (opacityEnabled(control)) applyOpacity(view, control) else clearOpacity(view, control)
    }
    val basic = synchronized(gSavedViewStates) { gSavedViewStates.keys.toList() }.filter {
        opacityControlForView(it) == OpacityControl.BASIC
    }
    applyViews(OpacityControl.BASIC, basic)
    HomeChannelControls.refresh()
    BottomTabControls.refresh()
}

internal fun Hooks.applyToCurrent() {
    gCurrentActivity?.window?.decorView?.let { PlayerLayoutEditor.attach(it) }
    LiquidGlassButtons.refresh()
    if (LiquidGlassBar.enabled) LiquidGlassBar.sync(findNativeMainBottomFrame(gCurrentActivity))
    else LiquidGlassBar.restoreAll()
    LiquidGlassBar.refreshReserve()
    if (!gMasterOn || !gBottomTabsOn) LegacySwipeViewport.stop()
    ProgressPin.stop()
    VideoBackground.refresh()
    StatusBarContrast.refresh(invalidate = true)
    AutoFullscreen.refresh()
    reapplyOpacityTargets()
    requestUiRefresh()
}
