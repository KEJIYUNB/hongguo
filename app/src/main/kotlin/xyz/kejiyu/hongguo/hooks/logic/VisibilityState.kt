package xyz.kejiyu.hongguo.hooks

import android.graphics.Rect
import android.os.Looper
import android.view.View
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.cachedUiVisibility(view: View): Int? {
    if (!gMasterOn || isVideoRenderNode(view)) return null
    try {
        if (gRelatedSearchHideOn && view.id > 0 && gAlwaysHideIdSet.contains(view.id)) return View.GONE
    } catch (_: Exception) {
    }
    if (isMainBottomNavContainer(view) || isNativeVideoFeedBottomMask(view)) return if (bottomTabsHidden()) View.GONE else null
    if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(view)) return View.GONE
    if (pauseRestoreActive()) return null
    val right = synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] }
    if (right != null) return if (rightControlEnabled(right)) View.GONE else null
    if (gKnownHomeTabViews.containsKey(view)) return if (gHomeTabsOn) View.INVISIBLE else null
    if (gKnownHomeMenuViews.containsKey(view)) return if (gHomeMenuOn) View.GONE else null
    if (gKnownHomeSearchViews.containsKey(view)) return if (gHomeSearchOn) View.GONE else null
    if (gNames.hostUiFamily == "native_views" && view.javaClass.name == gNames.videoInfoHeaderClass &&
        (gVideoInfoOn || gControlOn)) {
        synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews[view] = true }
        return View.GONE
    }
    if (gKnownVideoInfoViews.containsKey(view)) return if (gVideoInfoOn) View.GONE else null
    if (gKnownDanmakuViews.containsKey(view)) return if (gDanmakuOn) View.GONE else null
    if (gKnownFullscreenWatchViews.containsKey(view)) return if (gFullscreenWatchHideOn) View.GONE else null
    if (gKnownRefreshAccessoryViews.containsKey(view)) return if (gRefreshOff) View.GONE else null
    if (gUiProgressTargets.containsKey(view)) return if (gProgressOff) View.GONE else null
    if (gPlayerOn && isCnSeriesTitleContainer(view)) rememberSeriesToolbar(view, 1)
    if (gKnownSeriesToolbars.containsKey(view) || isKnownSeriesBarAny(view)) {
        val hidden = if (gKnownSeriesToolbars[view] == 1) View.INVISIBLE else View.GONE
        return if (gPlayerOn) gUiHiddenTargets[view] ?: hidden else null
    }
    return if (gControlOn) gUiHiddenTargets[view] else null
}

internal fun Hooks.setModuleVisibility(v: View, visibility: Int) {
    if (isVideoRenderNode(v)) return
    if ((isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v)) && !bottomTabsHidden()) return
    if (BottomTabControls.contains(v)) {
        if (BottomTabControls.blocked(v)) internalViewMutation { v.visibility = View.GONE }
        return
    }
    if (visibility != View.VISIBLE && blockVideoRenderHide(v, "setModuleVisibility")) return
    val restoreInfo = gMasterOn && pauseRestoreActive() && gVideoInfoOn &&
        !isNativeConditionalView(v) && isVideoInfoBlock(v)
    val desired = if (restoreInfo) View.VISIBLE else visibility
    val control = opacityControlForView(v)
    if (desired != View.VISIBLE && control != null && applyOpacity(v, control)) return
    clearOpacity(v, control)
    if (desired != View.VISIBLE) gUiHiddenTargets[v] = desired
    else gUiHiddenTargets.remove(v)
    if (v.visibility != desired) internalViewMutation { v.visibility = desired }
}

internal fun Hooks.blindView(v: View?) {
    if (v == null || !gMasterOn || !gControlOn || (pauseRestoreActive()) ||
        isVideoRenderNode(v) || BottomTabControls.contains(v) || isMainBottomNavContainer(v) ||
        isNativeVideoFeedBottomMask(v)) return
    try {
        val collapse = shouldCollapseControl(v)
        val desired = if (collapse) View.GONE else View.INVISIBLE
        if (applyOpacity(v, OpacityControl.BASIC)) return
        clearOpacity(v, OpacityControl.BASIC)
        gUiHiddenTargets[v] = desired
        rememberViewState(v)
        val changed = v.visibility != desired
        if (changed) setModuleVisibility(v, desired)
        if (collapse && changed) {
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
            LogUtil.incr("collapseControl")
        }
        LogUtil.incr("blindOK")
    } catch (_: Exception) {}
}

internal fun Hooks.recordInterceptedRightHide(view: View, hidden: Int) {
    if (hidden == View.GONE && gKnownRightControlViews.containsKey(view)) gUiHiddenTargets[view] = hidden
}

internal fun Hooks.shouldShowPausedSeriesAction(view: View): Boolean {
    if (!gMasterOn || !pauseRestoreActive() || !isCnPlayerLayout() ||
        Looper.myLooper() != Looper.getMainLooper() || !isInsideCurrentActivityDecor(view)) return false
    if (isNativeConditionalView(view)) return false
    val kind = gKnownRightControlViews[view] ?: rightBindingKinds[view.javaClass]
        ?: rightKindByClassName(view.javaClass) ?: return false
    if (kind == RightControlKind.AUTHOR || kind == RightControlKind.RELATED || !rightControlEnabled(kind)) return false
    if (rightBindingRecovery.visibility(view)?.let { it != View.VISIBLE } == true) return false
    val tracked = rightBindingRecovery.visibility(view) == View.VISIBLE || gUiHiddenTargets.containsKey(view) ||
        synchronized(gSavedViewStates) { gSavedViewStates.containsKey(view) } ||
        synchronized(gPauseForcedStates) { gPauseForcedStates.containsKey(view) }
    if (!tracked) return false
    fun visiblePage(page: View): Boolean {
        if (page.width <= 0 || page.height <= 0) return false
        val rect = Rect()
        return page.getGlobalVisibleRect(rect) && rect.width().toLong() * rect.height() * 2L >
            page.width.toLong() * page.height
    }
    var page: View? = view
    while (page != null) {
        val parent = page.parent as? View ?: break
        if ((parent.parent as? View)?.javaClass?.name == "androidx.viewpager2.widget.ViewPager2") {
            return visiblePage(page)
        }
        page = parent
    }
    return shortVideoHolderSnapshot().any { (holder, _) ->
        val root = shortVideoHolderRoot(holder)
        root != null && isDescendantOf(view, root) && visiblePage(root)
    }
}

internal fun Hooks.keepPauseRestored(view: View): Boolean {
    if (!gUiActive || !gMasterOn || !pauseRestoreActive() ||
        Looper.myLooper() != Looper.getMainLooper() || !isInsideCurrentActivityDecor(view)) return false
    if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(view)) return false
    val control = opacityControlForView(view) ?: return false
    if (!opacityHideEnabled(control) || preserveHostVisibility(control, view)) return false
    if (gKnownRightControlViews.containsKey(view)) return shouldShowPausedSeriesAction(view)
    val visibility = gSavedViewStates[view]?.visibility ?: gPauseForcedStates[view]?.nativeVisibility
    if (visibility != View.VISIBLE) return false
    var page: View? = view
    while (page != null) {
        val parent = page.parent as? View ?: break
        if ((parent.parent as? View)?.javaClass?.name == "androidx.viewpager2.widget.ViewPager2") {
            val rect = Rect()
            return page.getGlobalVisibleRect(rect) && rect.width().toLong() * rect.height() * 2L >
                page.width.toLong() * page.height
        }
        page = parent
    }
    return true
}

internal fun Hooks.restoreView(v: View?) {
    if (v == null || isVideoRenderNode(v) || BottomTabControls.contains(v)) return
    if (bottomTabsHidden() && (isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v))) return
    if (keepPauseRestored(v) || shouldShowPausedSeriesAction(v)) {
        forceOnePauseRestoreView(v)
        return
    }
    if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(v)) return
    val saved = synchronized(gSavedViewStates) { gSavedViewStates.remove(v) }
    val paused = synchronized(gPauseForcedStates) { gPauseForcedStates.remove(v) }
    gUiHiddenTargets.remove(v)
    val visibility = saved?.visibility ?: paused?.nativeVisibility ?: return
    val alpha = saved?.alpha ?: paused?.nativeAlpha ?: return
    try {
        internalViewMutation {
            v.alpha = alpha
            v.visibility = visibility
        }
    } catch (_: Exception) {}
    try { v.requestLayout() } catch (_: Exception) {}
    try { (v.parent as? View)?.requestLayout() } catch (_: Exception) {}
}

internal fun Hooks.restoreAllSavedViewsForPause() {
    val views = synchronized(gSavedViewStates) { gSavedViewStates.keys.toList() }
        .filter { it.isAttachedToWindow && isInsideCurrentActivityDecor(it) }
    for (view in views) forceOnePauseRestoreView(view)
    if (views.isNotEmpty()) LogUtil.info("暂停按记录恢复模块控件: ${views.size}")
}
