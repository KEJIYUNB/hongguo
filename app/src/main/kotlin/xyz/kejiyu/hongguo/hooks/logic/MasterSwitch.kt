package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Looper
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.restoreMasterDisabledUi(activity: Activity, reason: String) {
    if (gMasterOn || gMasterRestoreApplying || activity.isFinishing || activity.isDestroyed || activity !== gCurrentActivity) return
    gMasterRestoreApplying = true
    try {
        PauseTopInsets.stop()
        HistoryEditLayout.stop()
        StatusScreenRules.stopWatching()
        showStatusBar(activity)
        restoreNativeBottomWindowColor(activity)
        restoreWatchPlayerForComment()
        restoreShortVideoNativeControls()
        restoreAllSavedViews()
        restoreRefreshAccessories()
        restoreFeedSeriesEntryBars(false)
        restoreKnownSeriesBarsForPause()
        setVideoToolbarsVisible(true)
        val decor = activity.window.decorView
        scanTreeRestore(decor)
        scanTreePlayerRestore(decor)
        scanTreeProgressRestore(decor)
        refreshRightControlVisibility()
        forceRestoreBottomChrome(reason)
        forceRestoreBottomNavTree()
        refreshShortVideoWindowLayout(activity)
        restoreNativePagerLayouts()
        restoreNativeSeriesProgressLayout()
        showStatusBar(activity)
        applyNavigationBarPolicy(activity)
        decor.requestLayout()
        decor.requestApplyInsets()
        gMasterRestorePending = !activity.hasWindowFocus()
        LogUtil.info("总开关关闭：原生界面恢复 | reason=$reason | focus=${activity.hasWindowFocus()}")
    } catch (error: Throwable) {
        gMasterRestorePending = true
        LogUtil.error("总开关关闭恢复失败", error)
    } finally {
        gMasterRestoreApplying = false
    }
}

internal fun Hooks.setMasterEnabled(enabled: Boolean, ctx: Context?, reason: String) {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { setMasterEnabled(enabled, ctx, reason) }
        return
    }
    gMasterOn = enabled
    MineSidebarControls.refresh()
    HomeMenuControls.refresh()
    MineCardsControls.refresh()
    MineBannerHide.refresh()
    AutoClose.refresh()
    VideoBackground.refresh()
    StartupPlaybackBlock.refreshAudio()
    AutoFullscreen.refresh()
    savePref("master_on", enabled)
    val revision = ++gMasterSwitchRevision
    gMasterRestorePending = !enabled
    cancelPendingPause()
    if (!enabled) clearNativeSpeedHold()
    val activity = gCurrentActivity
    if (!enabled && activity != null) {
        restoreMasterDisabledUi(activity, reason)
        val owner = java.lang.ref.WeakReference(activity)
        for (delay in longArrayOf(80L, 240L, 480L)) mainHandler.postDelayed({
            val current = owner.get()
            if (!gMasterOn && revision == gMasterSwitchRevision && current != null && current === gCurrentActivity) {
                restoreMasterDisabledUi(current, "$reason/settled")
            }
        }, delay)
    } else if (enabled) {
        val paused = detectPausedFromShortVideoHolders() ?: detectPausedFromVideoLayers()
        if (paused != null) setVideoPaused(paused, "master-enabled")
        if (pauseRestoreActive()) restoreAllControls(force = true)
        activity?.let {
            applyStatusBarPolicy(it)
            applyNavigationBarPolicy(it)
        }
        if (gDefaultSpeedOn) scheduleDefaultSpeedApply("master-enabled")
    }
    val notificationContext = ctx?.applicationContext ?: appCtx ?: activity?.applicationContext
    if (notificationContext != null) createNotification(notificationContext)
    applyToCurrent()
    LogUtil.info("总开关 → $enabled | source=$reason")
}

internal fun Hooks.doToggle(ctx: Context) {
    setMasterEnabled(!gMasterOn, ctx, "notification")
}
internal fun Hooks.restartApp(ctx: Context) { try { val i = ctx.packageManager.getLaunchIntentForPackage(gPkg); if (i != null) { i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK); ctx.startActivity(i) }; mainHandler.postDelayed({ android.os.Process.killProcess(android.os.Process.myPid()) }, 1000) } catch (_: Exception) {} }
