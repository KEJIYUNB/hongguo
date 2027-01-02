package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.refreshVideoPauseState(reason: String, fallback: Boolean? = null, visibleHolder: Any? = null) {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        val session = pauseRecovery.session
        mainHandler.post {
            if (owner.get() === gCurrentActivity && session == pauseRecovery.session) refreshVideoPauseState(reason, fallback)
        }
        return
    }
    if (!gUiActive) {
        if (fallback != null) setVideoPaused(fallback, "$reason/inactive")
        return
    }
    if (fallback != null) {
        videoStateFallback = fallback
        videoStateFallbackHolder = (visibleHolder ?: currentShortVideoHolder()?.first)?.let { java.lang.ref.WeakReference(it) }
    }
    videoStateRefresh?.let { mainHandler.removeCallbacks(it) }
    val owner = java.lang.ref.WeakReference(gCurrentActivity)
    var attempt = 0
    val task = object : Runnable {
        override fun run() {
            if (videoStateRefresh !== this || !gUiActive || owner.get() !== gCurrentActivity) return
            val current = currentShortVideoHolder()
            val live = current?.let { liveHolderPaused(it.first) } ?: detectPausedFromVideoLayers()
            val hint = videoStateFallback?.takeIf {
                val target = videoStateFallbackHolder
                if (target == null) current == null else target.get()?.let { it === current?.first } == true
            }
            val detected = live ?: hint ?: current?.second?.let { when (it) { 1 -> false; 2 -> true; else -> null } }
            if (attempt == 0 || detected != null && detected != gVideoPaused) {
                setVideoPaused(detected ?: gVideoPaused, "$reason/reconcile-$attempt")
            }
            if (videoStateRefresh !== this) return
            if (current != null && gMasterOn && (gControlOn || gPlayerOn || gBottomTabsOn) && !pauseRestoreActive()) {
                syncShortVideoMask(current.first)
            }
            if (++attempt < 3) mainHandler.postDelayed(this, if (attempt == 1) 160L else 320L)
            else cancelVideoStateRefresh()
        }
    }
    videoStateRefresh = task
    mainHandler.post(task)
}

internal fun Hooks.restoreNativeSeriesProgressLayout() {
    if (gMasterOn && !gVideoPaused) return
    for ((holder, _) in listOfNotNull(currentShortVideoHolder())) {
        try {
            val root = shortVideoHolderRoot(holder) ?: continue
            scanTreeProgressRestore(root)
            root.requestLayout()
            (root.parent as? View)?.requestLayout()
            LogUtil.incr("nativeProgressLayoutRestore")
            LogUtil.info("原生视频进度条布局恢复 | root=${root.javaClass.name}")
        } catch (_: Throwable) {}
    }
}

internal fun Hooks.cancelPendingPause() {
    gPauseRevision++
    gPauseCandidate?.let { mainHandler.removeCallbacks(it) }
    gPauseCandidate = null
}

internal fun Hooks.setVideoPaused(paused: Boolean, reason: String = "callback") {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        val session = pauseRecovery.session
        mainHandler.post {
            if (owner.get() === gCurrentActivity && session == pauseRecovery.session) setVideoPaused(paused, reason)
        }
        return
    }
    if (!paused) {
        cancelPendingPause()
        commitVideoPaused(false, reason)
        return
    }
    if (!gUiActive) {
        cancelPendingPause()
        commitVideoPaused(true, reason)
        return
    }
    if (gVideoPaused) {
        commitVideoPaused(true, reason)
        return
    }
    val scrolling = gVideoScrolling.keys.any { it.isAttachedToWindow }
    val now = android.os.SystemClock.uptimeMillis()
    if (scrolling) {
        cancelPendingPause()
        return
    }
    val remaining = gVideoTransitionUntil - now
    if (remaining <= 0L) {
        cancelPendingPause()
        commitVideoPaused(true, reason)
        return
    }
    if (gPauseCandidate != null) return
    val revision = ++gPauseRevision
    val owner = java.lang.ref.WeakReference(gCurrentActivity)
    val candidateHolder = java.lang.ref.WeakReference(currentShortVideoHolder()?.first)
    val task = Runnable {
        gPauseCandidate = null
        if (revision != gPauseRevision || !gUiActive || owner.get() !== gCurrentActivity) return@Runnable
        if (gVideoScrolling.keys.any { it.isAttachedToWindow }) return@Runnable
        val current = currentShortVideoHolder()?.first
        if (current !== candidateHolder.get()) return@Runnable
        val actual = current?.let(::liveHolderPaused) ?: detectPausedFromVideoLayers()
        setVideoPaused(actual ?: true, "$reason/settled")
    }
    gPauseCandidate = task
    mainHandler.postDelayed(task, remaining.coerceAtLeast(16L))
}

internal fun Hooks.commitVideoPaused(paused: Boolean, reason: String) {
    val changed = gVideoPaused != paused
    gVideoPaused = paused
    gLastVideoStateAt = android.os.SystemClock.uptimeMillis()
    gLastVideoStateReason = reason
    if (gUiActive && gMasterOn && gStatusOn && gStatusPauseShowOn) applyStatusBarPolicy(gCurrentActivity)
    if (gUiActive && gStatusContrastOn) StatusBarContrast.refresh()
    PauseTopInsets.refresh()
    if (!gUiActive || !gMasterOn || !gRestoreControlsOnPause) {
        pauseRecovery.invalidate()
        return
    }
    if (paused && !gAppForeground) {
        pauseRecovery.invalidate()
        return
    }
    if (!pauseRecovery.needsApply(paused)) return
    pauseUiRetry?.let { mainHandler.removeCallbacks(it) }
    pauseUiRetry = null
    pauseRecovery.markApplied(paused)
    LogUtil.info("视频界面同步 | paused=$paused | changed=$changed | reason=$reason")
    if (isCnPlayerLayout() && homeTabReserves.isNotEmpty()) updateHomeTabReserves(findNativeMainBottomFrame(gCurrentActivity))
    if (paused) {
        restoreAllSavedViewsForPause()
        restoreShortVideoNativeControls()
        setVideoToolbarsVisible(true)
        restoreKnownSeriesBarsForPause()
        forcePauseRestoreControls(force = true)
        restoreNativeBottomWindowColor(gCurrentActivity)
        forceRestoreBottomChrome("pause-restore")
        if (!(isCnLegacy63599() && bottomTabsHidden())) restoreFoldedBottomReserve()
        val revision = pauseRecovery.revision
        val owner = java.lang.ref.WeakReference(gCurrentActivity)
        val holder = java.lang.ref.WeakReference(currentShortVideoHolder()?.first)
        var retry = 0
        val task = object : Runnable {
            override fun run() {
                pauseUiRetry = null
                if (!pauseRecovery.isCurrent(revision, true) || !gUiActive || !gMasterOn ||
                    !pauseRestoreActive() || owner.get() !== gCurrentActivity ||
                    holder.get() !== currentShortVideoHolder()?.first) return
                restoreShortVideoNativeControls()
                restoreAllSavedViewsForPause()
                restoreKnownSeriesBarsForPause()
                forcePauseRestoreControls(force = true)
                restoreFoldedBottomReserve()
                nudgePauseProgressLine()
                PlaybackRecoveryState.retryDelay(++retry)?.let {
                    pauseUiRetry = this
                    mainHandler.postDelayed(this, it)
                }
            }
        }
        pauseUiRetry = task
        mainHandler.postDelayed(task, PlaybackRecoveryState.retryDelay(0)!!)
    } else {
        restorePauseForcedViews()
        if (gPlayerOn) setVideoToolbarsVisible(false)
        refoldBottomReserve()
        rehideKnownSeriesBars()
        requestUiRefresh()
    }
}
