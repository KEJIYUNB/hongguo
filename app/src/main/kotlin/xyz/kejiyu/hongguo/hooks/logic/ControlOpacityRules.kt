package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.widget.*

internal fun Hooks.opacityHideEnabled(control: OpacityControl): Boolean = when (control) {
    OpacityControl.BASIC -> gControlOn
    OpacityControl.AUTHOR -> gRightAuthorOn
    OpacityControl.LIKE -> gRightLikeOn
    OpacityControl.COMMENT -> gRightCommentOn
    OpacityControl.FAVORITE -> gRightFavoriteOn
    OpacityControl.SHARE -> gRightShareOn
    OpacityControl.RELATED -> gRightRelatedOn
    OpacityControl.HOME_TABS -> gHomeTabsOn
    OpacityControl.HOME_MENU -> gHomeMenuOn
    OpacityControl.HOME_SEARCH -> gHomeSearchOn
    OpacityControl.VIDEO_INFO -> gVideoInfoOn
    OpacityControl.DANMAKU -> gDanmakuOn
    OpacityControl.FULLSCREEN_WATCH -> gFullscreenWatchHideOn
    OpacityControl.PLAYER -> gPlayerOn
    OpacityControl.PROGRESS -> gProgressOff
}

internal fun Hooks.opacityEnabled(control: OpacityControl): Boolean =
    ControlOpacityPolicy.transparentVisible(
        gMasterOn && opacityHideEnabled(control),
        ControlOpacityStore.isEnabled(control),
        pauseRestoreActive(),
    )

internal fun Hooks.opacityValue(control: OpacityControl): Float = ControlOpacityStore.alpha(control)

internal fun Hooks.opacityControlForRight(kind: RightControlKind): OpacityControl = when (kind) {
    RightControlKind.AUTHOR -> OpacityControl.AUTHOR
    RightControlKind.LIKE -> OpacityControl.LIKE
    RightControlKind.COMMENT -> OpacityControl.COMMENT
    RightControlKind.FAVORITE -> OpacityControl.FAVORITE
    RightControlKind.SHARE -> OpacityControl.SHARE
    RightControlKind.RELATED -> OpacityControl.RELATED
}

internal fun Hooks.opacityControlForView(view: View): OpacityControl? {
    if (isVideoRenderNode(view)) return null
    if (HomeChannelControls.contains(view) || BottomTabControls.contains(view) ||
        isMainBottomNavContainer(view) || isNativeVideoFeedBottomMask(view)) return null
    synchronized(gKnownRightControlViews) { gKnownRightControlViews[view] }?.let { return opacityControlForRight(it) }
    if (synchronized(gKnownHomeTabViews) { gKnownHomeTabViews.containsKey(view) }) return OpacityControl.HOME_TABS
    if (synchronized(gKnownHomeMenuViews) { gKnownHomeMenuViews.containsKey(view) }) return OpacityControl.HOME_MENU
    if (synchronized(gKnownHomeSearchViews) { gKnownHomeSearchViews.containsKey(view) }) return OpacityControl.HOME_SEARCH
    if (synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews.containsKey(view) }) return OpacityControl.VIDEO_INFO
    if (synchronized(gKnownDanmakuViews) { gKnownDanmakuViews.containsKey(view) }) return OpacityControl.DANMAKU
    if (synchronized(gKnownFullscreenWatchViews) { gKnownFullscreenWatchViews.containsKey(view) }) return OpacityControl.FULLSCREEN_WATCH
    if (synchronized(gUiProgressTargets) { gUiProgressTargets.containsKey(view) }) return OpacityControl.PROGRESS
    if (gPlayerOn && isCnSeriesTitleContainer(view)) rememberSeriesToolbar(view, 1)
    if (synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars.containsKey(view) } || isKnownSeriesBarAny(view)) return OpacityControl.PLAYER
    if (synchronized(gSavedViewStates) { gSavedViewStates.containsKey(view) } || gUiHiddenTargets.containsKey(view)) return OpacityControl.BASIC
    return null
}

internal fun Hooks.isNativeConditionalView(view: View): Boolean = generateSequence(view) { it.parent as? View }.take(12).any { node ->
    generateSequence<Class<*>>(node.javaClass) { it.superclass }.any { PauseRestorePolicy.nativeConditional(it.name) } ||
        synchronized(gKnownRightControlViews) { gKnownRightControlViews[node] }?.let {
            it == RightControlKind.AUTHOR || it == RightControlKind.RELATED
        } == true || node is ImageView && (viewEntryName(node) == "iv_pugc_follow_status" ||
            isCnPlayerLayout() && viewEntryName(node) == CnHost.AUTHOR_STATUS)
}

internal fun Hooks.recordConditionalNativeVisibility(view: View, visibility: Int) {
    val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
    val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[view] }
    if (saved == null && paused == null ||
        !isNativeConditionalView(view) && opacityControlForView(view) != OpacityControl.HOME_TABS &&
        !isMainBottomNavContainer(view) && !isNativeVideoFeedBottomMask(view)) return
    if (saved != null) synchronized(gSavedViewStates) { saved.visibility = visibility }
    if (paused != null) synchronized(gPauseForcedStates) {
        gPauseForcedStates[view] = paused.copy(visibility = visibility, nativeVisibility = visibility)
    }
}

internal fun Hooks.recordConditionalNativeAlpha(view: View, alpha: Float) {
    val saved = synchronized(gSavedViewStates) { gSavedViewStates[view] }
    val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[view] }
    if (saved == null && paused == null ||
        !isNativeConditionalView(view) && opacityControlForView(view) != OpacityControl.HOME_TABS &&
        !isMainBottomNavContainer(view) && !isNativeVideoFeedBottomMask(view)) return
    if (saved != null) synchronized(gSavedViewStates) { gSavedViewStates[view] = saved.copy(alpha = alpha) }
    if (paused != null) synchronized(gPauseForcedStates) {
        gPauseForcedStates[view] = paused.copy(alpha = alpha, nativeAlpha = alpha)
    }
}

internal fun Hooks.preserveHostVisibility(control: OpacityControl, view: View): Boolean =
    control == OpacityControl.HOME_TABS || isNativeConditionalView(view) || isOversea74332() && when (control) {
    OpacityControl.HOME_TABS, OpacityControl.HOME_MENU, OpacityControl.HOME_SEARCH, OpacityControl.VIDEO_INFO, OpacityControl.DANMAKU, OpacityControl.FULLSCREEN_WATCH -> true
    OpacityControl.PLAYER -> gKnownSeriesToolbars[view] == OVERSEA_EPISODE_STRIP || gKnownFeedSeriesEntryViews.containsKey(view)
    else -> false
}

internal fun Hooks.applyOpacity(view: View, control: OpacityControl): Boolean {
    if (isVideoRenderNode(view) || BottomTabControls.contains(view) ||
        isMainBottomNavContainer(view) || isNativeVideoFeedBottomMask(view)) return false
    if (!opacityEnabled(control)) return false
    rememberViewState(view)
    gUiHiddenTargets.remove(view)
    val visibility = if (preserveHostVisibility(control, view)) gSavedViewStates[view]?.visibility ?: view.visibility else View.VISIBLE
    internalViewMutation {
        view.visibility = visibility
        view.alpha = opacityValue(control)
    }
    return true
}

internal fun Hooks.clearOpacity(view: View, control: OpacityControl? = opacityControlForView(view)) {
    if (isVideoRenderNode(view)) return
    if (control == null || opacityEnabled(control)) return
    if (!gMasterOn || !opacityHideEnabled(control) || pauseRestoreActive()) {
        restoreView(view)
        return
    }
    val state = synchronized(gSavedViewStates) { gSavedViewStates[view] } ?: return
    internalViewMutation { view.alpha = state.alpha }
}
