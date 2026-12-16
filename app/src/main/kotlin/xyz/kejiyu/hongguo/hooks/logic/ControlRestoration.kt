package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.restoreCnQualityTitle(act: Activity?) {
    if (!isCnPlayerLayout() || act == null || cnQualityPanelOwner?.get() !== act || act !== gCurrentActivity ||
        !gMasterOn || !gPlayerOn || !pauseRestoreActive() || !act.hasWindowFocus() ||
        act.isFinishing || act.isDestroyed || act.isInPictureInPictureMode || isCommentLayoutFrozen()) return
    val id = act.resources.getIdentifier(CnHost.TITLE, "id", gPkg)
    val title = if (id != 0) act.findViewById<View>(id) as? FrameLayout else null
    if (title == null || !isCnSeriesTitleContainer(title) ||
        (title.parent as? View)?.isShown != true || title.visibility == View.VISIBLE && title.alpha == 1f) return
    val saved = gSavedViewStates[title]
    synchronized(gPauseForcedStates) {
        if (!gPauseForcedStates.containsKey(title)) gPauseForcedStates[title] = PauseForcedState(
            title.visibility, title.alpha, title.translationX, PauseTopInsets.nativeTranslationY(title),
            saved?.visibility ?: title.visibility, saved?.alpha ?: title.alpha)
    }
    title.animate().cancel()
    internalViewMutation { title.visibility = View.VISIBLE; title.alpha = 1f }
}

internal fun Hooks.forcePauseRestoreControls(force: Boolean = false) {
    if (!gMasterOn || !pauseRestoreActive()) return
    val stampNow = android.os.SystemClock.uptimeMillis()
    if (!force && stampNow - gPauseRestoreStamp < 700L) return
    gPauseRestoreStamp = stampNow
    restorePausedVideoInfo()
    refreshRightControlVisibility()

    val knownRightViews = synchronized(gKnownRightControlViews) { gKnownRightControlViews.keys.toList() }
    for (view in knownRightViews) {
        if (rightBindingRecovery.visibility(view)?.let { it != View.VISIBLE } == true) continue
        if (isInsideCurrentActivityDecor(view)) forcePauseShowView(view, 0)
    }
    val knownRightRoots = synchronized(gKnownRightRoots) { gKnownRightRoots.keys.toList() }
    for (root in knownRightRoots) {
        if (isInsideCurrentActivityDecor(root)) forcePauseShowView(root, 1)
    }

    if (gPlayerOn) {
        for ((toolbar, _) in knownSeriesToolbarSnapshot()) {
            if (isInsideCurrentActivityDecor(toolbar)) forceOnePauseRestoreView(toolbar)
        }
        val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null }
        forcePauseEpisodeSelector(decor)
    }

    if (gControlOn || gBottomTabsOn || anyRightControlEnabled()) {
        for (root in collectAllWindows()) scanTreePauseRestore(root)

        for (agency in rightViewAgencySnapshot()) {
            try {
                forcePauseRightAgencyTree(agency)
            } catch (_: Throwable) {}
        }
    }
    restoreCnQualityTitle(gCurrentActivity)
    for (root in knownRightRoots) {
        if (isInsideCurrentActivityDecor(root)) forcePauseShowView(root, 1)
    }
    restorePausedRightBindings(repair = force)
    HomeChannelControls.refresh()
    BottomTabControls.refresh()
}

internal fun Hooks.restorePauseForcedViews(
    restoreHidden: Boolean = gMasterOn && gRestoreControlsOnPause && !gVideoPaused,
) {
    val entries = synchronized(gPauseForcedStates) {
        val copy = gPauseForcedStates.entries.map { Pair(it.key, it.value) }
        gPauseForcedStates.clear()
        copy
    }
    for ((v, state) in entries) {
        if (isVideoRenderNode(v)) continue
        try {
            val saved = synchronized(gSavedViewStates) { gSavedViewStates[v] }
            if (!restoreHidden) gUiHiddenTargets.remove(v)
            internalViewMutation {
                val rehide = restoreHidden && (!isMainBottomNavContainer(v) ||
                    isInsideCurrentActivityDecor(v) && bottomTabsHidden())
                v.visibility = if (rehide) state.visibility else saved?.visibility ?: state.nativeVisibility
                v.alpha = if (rehide) state.alpha else saved?.alpha ?: state.nativeAlpha
                v.translationX = state.translationX
                v.translationY = state.translationY
            }
            v.requestLayout()
        } catch (_: Throwable) {}
    }
    if (entries.isNotEmpty()) LogUtil.info("暂停临时状态处理 | count=${entries.size} | restoreHidden=$restoreHidden")
}

internal fun Hooks.isRedGuoAd(v: View?): Boolean {
    if (v == null) return false
    try { if (v is TextView && (v.text?.toString() ?: "").contains("红果")) return true } catch (_: Exception) {}
    if (v is ViewGroup) for (i in 0 until v.childCount) if (isRedGuoAd(v.getChildAt(i))) return true
    return false
}
internal fun Hooks.scanTreeQuick(v: View?) {
    if (v == null || !gMasterOn || !gControlOn || (pauseRestoreActive())) return
    LogUtil.incr("scanTree")
    if (isAdaptedHomePager(v)) syncHomeTabReserve(v) else syncHomeControlLayer(v)

    if (isRightContainer(v)) { applyRightControlRoot(v); return }

    if (isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v)) { scanTreeBottomTabs(v); return }
    if (isWatchBottomReserveView(v)) { collapseWatchBottomReserve(v); return }
    if (isHomeBottomBackdropMarker(v)) { collapseHomeBottomBackdrop(v); return }
    if (isKnownBottomBackdrop(v)) { blindView(v); return }

    if (isMainBottomNavContainer(v)) { blindView(v); return }
    if (quickMatch(v)) { blindView(v); return }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeQuick(v.getChildAt(i))
    syncCnSeriesBottomReserve(v)
}
internal fun Hooks.forceShowAllWindowViews() {
    val targets = LinkedHashSet<View>()
    synchronized(gSavedViewStates) { targets.addAll(gSavedViewStates.keys) }
    synchronized(gForcedShortMaskVisibility) { targets.addAll(gForcedShortMaskVisibility.keys) }
    for (view in targets) forceOnePauseRestoreView(view)
}

internal fun Hooks.restoreAllControls(force: Boolean = false) {
    mainHandler.post {
        if (!gMasterOn || !pauseRestoreActive() || !gUiActive) return@post
        val now = android.os.SystemClock.uptimeMillis()

        if (!force && now - gLastHeavyRestoreAt < 800L) return@post
        gLastHeavyRestoreAt = now
        if (gVideoPaused) {
            restoreAllSavedViewsForPause()
            forceShowAllWindowViews()
        } else restoreAllSavedViews()
        restoreRefreshAccessories()
        restoreFeedViewportBottomMargins(clear = false)
        restoreBottomLayoutReclaim()
        restoreShortVideoNativeControls()
        val roots = collectAllWindows()
        for (root in roots) {
            scanTreeRestore(root)
            scanTreePlayerRestore(root)
            scanTreeProgressRestore(root)
        }
        forceRestoreBottomChrome("pause-all-controls")
        forceRestoreBottomNavTree()
        if (pauseRestoreActive()) {
            forcePauseRestoreControls()
        }
        LogUtil.info("暂停恢复全部模块隐藏控件完成")
    }
}
