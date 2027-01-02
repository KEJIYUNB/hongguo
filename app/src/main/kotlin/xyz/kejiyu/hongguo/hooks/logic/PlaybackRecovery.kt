package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.nativeSpeedHoldActive(): Boolean {
    if (!gNativeSpeedHold) return false
    if (android.os.SystemClock.uptimeMillis() >= nativeSpeedHoldUntil) {
        gNativeSpeedHold = false
        return false
    }
    return true
}

internal fun Hooks.clearNativeSpeedHold() {
    nativeSpeedRelease?.let { mainHandler.removeCallbacks(it) }
    nativeSpeedRelease = null
    gNativeSpeedHold = false
    nativeSpeedHoldUntil = 0L
    LiquidGlassBar.onSpeedSource("PLAYER_RESTORE")
    speedUiRecovery.clear()
}

private fun Hooks.rememberNativeSpeedUi() {
    val holder = currentShortVideoHolder()?.first ?: return
    val identity = commentVideoIdentity(holder) ?: return
    val root = shortVideoHolderRoot(holder) ?: return
    if (!speedUiRecovery.begin(holder, identity)) return
    val targets = LinkedHashSet<View>()
    synchronized(gKnownVideoInfoViews) { targets.addAll(gKnownVideoInfoViews.keys) }
    synchronized(gKnownRightControlViews) { targets.addAll(gKnownRightControlViews.keys) }
    synchronized(gKnownRightRoots) { targets.addAll(gKnownRightRoots.keys) }
    for (view in targets) {
        if (!view.isAttachedToWindow || !isDescendantOf(view, root) || isNativeConditionalView(view)) continue
        var node: View? = view
        repeat(8) {
            val current = node ?: return@repeat
            if (current === root || isVideoRenderNode(current) || isNativeConditionalView(current)) {
                node = null
                return@repeat
            }
            val saved = synchronized(gSavedViewStates) { gSavedViewStates[current] }
            val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[current] }
            speedUiRecovery.remember(current, saved?.visibility ?: paused?.nativeVisibility ?: current.visibility,
                saved?.alpha ?: paused?.nativeAlpha ?: current.alpha)
            node = current.parent as? View
        }
    }
}

private fun Hooks.restoreNativeSpeedUi(): Int {
    val holder = currentShortVideoHolder()?.first ?: return 0
    val identity = commentVideoIdentity(holder) ?: return 0
    val root = shortVideoHolderRoot(holder) ?: return 0
    var restored = 0
    for ((view, state) in speedUiRecovery.snapshot(holder, identity)) {
        if (!view.isAttachedToWindow || !isDescendantOf(view, root) || isNativeConditionalView(view) ||
            state.visibility != View.VISIBLE || state.alpha <= 0f) continue
        if (view.visibility == state.visibility && view.alpha == state.alpha) continue
        internalViewMutation { view.visibility = state.visibility; view.alpha = state.alpha }
        view.requestLayout()
        view.invalidate()
        restored++
    }
    return restored
}

internal fun Hooks.onNativeSpeedSource(source: String, before: Boolean = false) {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        mainHandler.post { if (owner.get() === gCurrentActivity) onNativeSpeedSource(source, before) }
        return
    }
    LiquidGlassBar.onSpeedSource(source, before)
    val manual = source == "LONG_PRESS" || source == "HORIZONTAL_DRAG" || source == "SPEED_LOCK"
    val release = source == "LONG_PRESS_RELEASE" || source == "PLAYER_RESTORE" || source == "SPEED_LOCK"
    if (!manual && !release) return
    if (!gMasterOn || !gUiActive) {
        clearNativeSpeedHold()
        return
    }
    if (manual && before) {
        nativeSpeedRelease?.let { mainHandler.removeCallbacks(it) }
        nativeSpeedRelease = null
        rememberNativeSpeedUi()
        gNativeSpeedHold = true
        nativeSpeedHoldUntil = android.os.SystemClock.uptimeMillis() + 8000L
        return
    }
    if (!release) return
    nativeSpeedRelease?.let { mainHandler.removeCallbacks(it) }
    val owner = java.lang.ref.WeakReference(gCurrentActivity)
    val holder = java.lang.ref.WeakReference(currentShortVideoHolder()?.first)
    val identity = holder.get()?.let(::commentVideoIdentity)
    val session = pauseRecovery.session
    val generation = speedUiRecovery.generation
    var attempt = 0
    val task = object : Runnable {
        override fun run() {
            if (nativeSpeedRelease !== this) return
            val current = holder.get()
            if (!gMasterOn || !gUiActive || owner.get() !== gCurrentActivity || session != pauseRecovery.session ||
                current == null || currentShortVideoHolder()?.first !== current || identity == null ||
                commentVideoIdentity(current) != identity || generation != speedUiRecovery.generation) {
                clearNativeSpeedHold()
                return
            }
            gNativeSpeedHold = false
            nativeSpeedHoldUntil = 0L
            val paused = detectPausedFromShortVideoHolders() ?: detectPausedFromVideoLayers()
            if (paused != null) setVideoPaused(paused, "native-speed:$source/settled")
            recomputeUiAfterNativeSpeed(source)
            if (++attempt < 2) mainHandler.postDelayed(this, 450L) else {
                nativeSpeedRelease = null
                speedUiRecovery.clear()
            }
        }
    }
    nativeSpeedRelease = task
    mainHandler.postDelayed(task, 350L)
    LogUtil.info("原生长按倍速结束 | source=$source | paused=$gVideoPaused")
}

internal fun Hooks.recomputeUiAfterNativeSpeed(source: String) {
    if (!gMasterOn || !gUiActive || Looper.myLooper() != Looper.getMainLooper()) return
    if (gVideoScrolling.keys.any { it.isAttachedToWindow }) return
    val tracked = synchronized(gSavedViewStates) { gSavedViewStates.size }
    val restored = restoreNativeSpeedUi()
    if (pauseRestoreActive()) {
        pauseRecovery.invalidate()
        setVideoPaused(true, "native-speed:$source/repair")
    } else performFullUiRefresh()
    LogUtil.info("长按倍速后界面重算完成 | source=$source | paused=$gVideoPaused | tracked=$tracked | layers=$restored | retained=true")
}

internal fun Hooks.onPlaybackHolderRebound(holder: Any) {
    PreplayOverlayRecovery.onHolderRebound(holder)
    if (videoStateFallbackHolder?.get() === holder) cancelVideoStateRefresh()
    if (speedUiRecovery.owns(holder)) clearNativeSpeedHold()
}

internal fun Hooks.cancelVideoStateRefresh() {
    videoStateRefresh?.let { mainHandler.removeCallbacks(it) }
    videoStateRefresh = null
    videoStateFallback = null
    videoStateFallbackHolder = null
}
