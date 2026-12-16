package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Rect
import android.os.Build
import android.view.View
import android.view.ViewGroup

internal fun Hooks.isWindowedMode(act: Activity?): Boolean {
    if (act == null) return false
    try {
        if (Build.VERSION.SDK_INT >= 24 && act.isInMultiWindowMode) return true
        if (Build.VERSION.SDK_INT >= 26 && act.isInPictureInPictureMode) return true

        if (Build.VERSION.SDK_INT >= 30) {
            val current = act.windowManager.currentWindowMetrics.bounds
            val maximum = act.windowManager.maximumWindowMetrics.bounds
            if (maximum.width() > 0 && maximum.height() > 0) {
                val widthReduced = current.width().toLong() * 100L < maximum.width().toLong() * 88L
                val heightReduced = current.height().toLong() * 100L < maximum.height().toLong() * 88L
                if (widthReduced || heightReduced) return true
            }
        }
    } catch (_: Throwable) {}
    return false
}

internal fun Hooks.isFullscreenPlaybackActivity(act: Activity?, landscapeOnly: Boolean = false): Boolean {
    if (act == null || act.packageName != gPkg || isWindowedMode(act)) return false
    val knownPlayback = FullscreenStatusPolicy.knownPlaybackActivity(act.javaClass.name)
    if (knownPlayback && !landscapeOnly) return true
    val decor = runCatching { act.window.decorView }.getOrNull() ?: return false
    val bounds = android.graphics.Rect()
    val visible = decor.getGlobalVisibleRect(bounds)
    val landscape = act.resources.configuration.orientation == android.content.res.Configuration.ORIENTATION_LANDSCAPE ||
        decor.width > 0 && decor.height > 0 && decor.width > decor.height
    if (!visible || !landscape) return false
    return knownPlayback || shortVideoHolderSnapshot().any { (holder, _) ->
        isShortVideoHolderVisible(holder) && isInsideCurrentActivityDecor(shortVideoHolderRoot(holder))
    } || gNames.structuralFullscreenWatch && findFeedViewport(decor) != null
}

internal fun Hooks.shouldShowStatusBarOnPause(act: Activity?): Boolean {
    if (act == null || act !== gCurrentActivity || NativeStatusBarState.creating) return false
    return FullscreenStatusPolicy.shouldShowOnPause(
        gMasterOn, gStatusOn, gStatusPauseShowOn, gVideoPaused,
        isFullscreenPlaybackActivity(act) || currentShortVideoHolder() != null,
        isWindowedMode(act),
    )
}

internal fun Hooks.shouldHideStatusBar(act: Activity? = gCurrentActivity): Boolean {
    if (!gMasterOn || NativeStatusBarState.creating || StatusScreenRules.keepVisible(act) || shouldShowStatusBarOnPause(act)) return false
    val fullscreen = isFullscreenPlaybackActivity(act)
    val domestic = isCnProfile()
    return FullscreenStatusPolicy.shouldHide(
        gMasterOn,
        gStatusOn,
        isWindowedMode(act),
        fullscreen,
        fullscreen && (!domestic || isFullscreenPlaybackActivity(act, landscapeOnly = true)),
        domestic,
    )
}

internal fun Hooks.applyStatusBarPolicy(act: Activity?) {
    if (act == null || NativeStatusBarState.creating) return
    NativeStatusBarState.capture(act)
    if (shouldHideStatusBar(act)) applyCleanTop(act) else showStatusBar(act)
    PauseTopInsets.refresh(act)
    StatusBarContrast.refresh(act)
}

internal fun Hooks.updateSeriesMallTopMargin(act: Activity, statusHidden: Boolean) {
    try {

        val entry = if (isCnPlayerLayout()) CnHost.HEADER else "is7"
        val topBarId = act.resources.getIdentifier(entry, "id", gPkg)
        if (topBarId == 0) return
        val topBar = act.findViewById<View>(topBarId) ?: return
        if (isCnPlayerLayout() && (topBar !is ViewGroup || direct(topBar, "j9i") == null)) return
        val params = topBar.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (statusHidden) {
            synchronized(gSavedTopMargins) {
                if (!gSavedTopMargins.containsKey(topBar)) gSavedTopMargins[topBar] = params.topMargin
            }
            if (params.topMargin != 0) {
                params.topMargin = 0
                topBar.layoutParams = params
                topBar.requestLayout()
            }
        } else {
            val original = synchronized(gSavedTopMargins) { gSavedTopMargins.remove(topBar) } ?: return
            if (params.topMargin != original) {
                params.topMargin = original
                topBar.layoutParams = params
                topBar.requestLayout()
            }
        }
    } catch (_: Exception) {}
}
