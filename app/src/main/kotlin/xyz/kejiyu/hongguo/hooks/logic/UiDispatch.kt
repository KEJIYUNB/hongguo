package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.resolveUiResources(root: View) {
    if (gUiResourcesReady) return
    gNames.hideIdNames.forEach { resolveEntryId(it, root) }
    gNames.alwaysHideIdNames.forEach { resolveEntryId(it, root, gAlwaysHideIdSet, "始终隐藏资源") }
    gNames.rightContainerIdNames.forEach { resolveEntryId(it, root, gRightContainerIdSet, "右侧互动资源") }
    gNames.progressIdNames.forEach { resolveEntryId(it, root, gProgressIdSet, "进度条资源") }
    resolvePauseRestoreIds(root)
    gUiResourcesReady = true
    LogUtil.info("界面资源查询 | profile=${gNames.profileId} | 基础=${gTargetIdSet.size}/${gNames.hideIdNames.size} | 始终=${gAlwaysHideIdSet.size}/${gNames.alwaysHideIdNames.size} | 互动=${gRightContainerIdSet.size}/${gNames.rightContainerIdNames.size} | 进度=${gProgressIdSet.size}/${gNames.progressIdNames.size} | 暂停=${gPauseRestoreIdSet.size}")
}

internal fun Hooks.uiFeaturesEnabled(): Boolean = gMasterOn && (
    VideoBackgroundStore.enabled || gControlOn || gPlayerOn || gProgressOff || gHomeTabsOn || gHomeChannelsIndividual || gBottomTabsOn ||
        gBottomTabsIndividual || PlayerLayoutEditor.hasSaved() || LiquidGlassBar.enabled || LiquidGlassButtons.enabled || gHomeMenuOn ||
        (gRelatedSearchHideOn && gNames.alwaysHideIdNames.isNotEmpty()) ||
        gHomeSearchOn || gVideoInfoOn || gDanmakuOn || gFullscreenWatchHideOn || gRefreshOff || anyRightControlEnabled() ||
        qualityNoticeBlockingEnabled() || OpacityControl.entries.any(::opacityEnabled)
    )

internal fun Hooks.isModulePanelView(view: View): Boolean {
    var node: View? = view
    repeat(24) {
        val current = node ?: return false
        if (current.tag == "KEJIYU_PANEL_ROOT" || current.tag == gKejiyuBtnTag) return true
        node = current.parent as? View
    }
    return false
}

internal fun Hooks.isVideoEventView(view: View?): Boolean {
    var node = view
    repeat(14) {
        val current = node ?: return false
        if (gUiVideoRoots.containsKey(current)) return true
        val name = current.javaClass.name
        if (name.startsWith("com.dragon.read.component.shortvideo.") ||
            name == "com.dragon.read.widget.BottomTabFrameLayout") return true
        node = current.parent as? View
    }
    return false
}

internal fun Hooks.enqueueUiRoot(view: View?) {
    if (view == null || !uiFeaturesEnabled() || gInternalViewMutation.get() == true) return
    if (Looper.myLooper() != Looper.getMainLooper()) {
        val weak = java.lang.ref.WeakReference(view)
        mainHandler.post { enqueueUiRoot(weak.get()) }
        return
    }
    if (gUiFullRefresh) { scheduleUiFrame(); return }
    if (isModulePanelView(view)) return
    var target: View = view
    var ancestor: View? = view
    for (depth in 0 until 14) {
        val current = ancestor ?: break
        if (isRightContainer(current)) target = current
        ancestor = current.parent as? View
    }
    if (!gUiPendingRoots.offer(target)) gUiFullRefresh = true
    scheduleUiFrame()
}

internal fun Hooks.requestUiRefresh() {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { requestUiRefresh() }
        return
    }
    gUiFullRefresh = true
    scheduleUiFrame()
}

private fun Hooks.scheduleUiFrame() {
    if (!gUiActive || gUiScheduled || gUiApplying.get() == true) return
    val activity = gCurrentActivity ?: return
    if (activity.isFinishing || activity.isDestroyed) return
    val decor = activity.window.decorView
    gUiScheduled = true
    gUiFrameRoot = java.lang.ref.WeakReference(decor)
    decor.postOnAnimation(gUiFrameTask)
}

internal fun Hooks.drainUiRefresh() {
    if (Looper.myLooper() != Looper.getMainLooper()) {
        mainHandler.post { drainUiRefresh() }
        return
    }
    gUiScheduled = false
    gUiFrameRoot = null
    if (!gUiActive) return
    val activity = gCurrentActivity ?: return
    if (activity.isFinishing || activity.isDestroyed) return
    val full = gUiFullRefresh
    gUiFullRefresh = false
    val roots = gUiPendingRoots.drain()
    val started = android.os.SystemClock.elapsedRealtimeNanos()
    if (full) {
        performFullUiRefresh()
    } else {
        for (view in roots) {
            if (view.isAttachedToWindow && isInsideCurrentActivityDecor(view) &&
                roots.none { it !== view && isDescendantOf(view, it) }) applyUiSubtree(view)
        }
    }
    LogUtil.incr("uiEventBatch")
    if (android.os.SystemClock.elapsedRealtimeNanos() - started > 8000000L) LogUtil.incr("uiEventBatchOver8ms")
    if (gUiFullRefresh || gUiPendingRoots.isNotEmpty()) scheduleUiFrame()
}

internal fun Hooks.applyUiSubtree(root: View) {
    if (!uiFeaturesEnabled() || isModulePanelView(root) || gUiApplying.get() == true) return
    if (Looper.myLooper() != Looper.getMainLooper()) {
        enqueueUiRoot(root)
        return
    }
    gUiApplying.set(true)
    try {
        PlayerLayoutEditor.attach(root.rootView)
        if (!gUiResourcesReady) resolveUiResources(root)
        if (LiquidGlassButtons.enabled) LiquidGlassButtons.scan(root)
        if (VideoBackgroundStore.enabled) VideoBackground.refresh(root)
        val restoring = pauseRestoreActive()
        if (gBottomTabsOn || gBottomTabsIndividual || PlayerLayoutEditor.hasSaved() || LiquidGlassBar.enabled) scanTreeBottomTabs(root)
        if (gHomeTabsOn || gHomeChannelsIndividual || gHomeMenuOn || gHomeSearchOn || gVideoInfoOn || gDanmakuOn || gFullscreenWatchHideOn) scanTreeHomeCompact(root)
        if (!restoring) {
            if (gControlOn) scanTreeQuick(root)
            if (gPlayerOn) {
                scanTreePlayer(root)
                scanTreeFeedSeriesEntryBar(root)
            }
            if (gProgressOff) scanTreeProgress(root)
            if (gRefreshOff) scanTreeRefreshAccessory(root)
        }
        scanTreeAlwaysHide(root)
        syncShortVideoMasks(root)
        scanRightControlRoots(root)
        reapplyOpacityTargets()
        LogUtil.incr("uiSubtreeApply")
    } finally {
        gUiApplying.set(false)
    }
}

internal fun Hooks.guardUiFirstDraw(view: View?) {
    if (view !is ViewGroup || !uiFeaturesEnabled() || gUiApplying.get() == true ||
        gInternalViewMutation.get() == true || isModulePanelView(view) ||
        Looper.myLooper() != Looper.getMainLooper() || !view.isAttachedToWindow ||
        gUiDrawGuards.containsKey(view)) return
    if (gUiDrawGuards.keys.any { isDescendantOf(view, it) }) return
    val nested = gUiDrawGuards.keys.filter { isDescendantOf(it, view) }
    for (child in nested) gUiDrawGuards[child]?.run()
    if (gUiDrawGuards.size >= 8) return
    val owner = java.lang.ref.WeakReference(view)
    val observer = view.viewTreeObserver
    val listener = object : android.view.ViewTreeObserver.OnPreDrawListener {
        var finished = false
        var cleanup: Runnable? = null
        fun finish(apply: Boolean) {
            if (finished) return
            finished = true
            val target = owner.get()
            val currentObserver = if (observer.isAlive) observer else target?.viewTreeObserver
            if (currentObserver?.isAlive == true) currentObserver.removeOnPreDrawListener(this)
            cleanup?.let { mainHandler.removeCallbacks(it) }
            if (target != null) {
                gUiDrawGuards.remove(target)
                if (apply && gUiActive && target.isAttachedToWindow && isInsideCurrentActivityDecor(target)) {
                    gUiPendingRoots.removeCoveredBy(target)
                    applyUiSubtree(target)
                    if (gUiPendingRoots.isNotEmpty()) scheduleUiFrame()
                }
            }
        }
        override fun onPreDraw(): Boolean {
            finish(true)
            return true
        }
    }
    val cleanup = Runnable { listener.finish(false) }
    listener.cleanup = cleanup
    gUiDrawGuards[view] = cleanup
    observer.addOnPreDrawListener(listener)
    mainHandler.postDelayed(cleanup, 500L)
}

internal fun Hooks.onVideoViewBound(view: View?) {
    if (view == null || Looper.myLooper() != Looper.getMainLooper()) return
    gUiVideoRoots[view] = true
    ProgressPin.attached(view)
    if (gMasterOn && (isCnPlayerLayout() || isCnLegacy63599()) && view is FrameLayout && view.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout")) {
        direct(view, if (isCnLegacy63599()) "f2p" else CnHost.CONTROLS)?.let(::syncHomeControlLayer)
    }
    applyUiSubtree(view)
    if (view.isAttachedToWindow) guardUiFirstDraw(view)
    else enqueueUiRoot(view)
}

internal fun Hooks.markStartupTreeDirty() {
    if (android.os.SystemClock.uptimeMillis() <= gStartupDrawUntil) gStartupTreeDirty = true
}

internal fun Hooks.removeStartupDrawGuard() {
    val listener = gStartupDrawListener
    gStartupDrawListener = null
    val host = gStartupDrawHost?.get()
    gStartupDrawHost = null
    gStartupTreeDirty = false
    if (listener != null && host != null) try {
        val tree = host.viewTreeObserver
        if (tree.isAlive) tree.removeOnPreDrawListener(listener)
    } catch (_: Throwable) {}
}

internal fun Hooks.armStartupDrawGuard(view: View, windowMs: Long) {
    if (view !is ViewGroup || !uiFeaturesEnabled() || Looper.myLooper() != Looper.getMainLooper()) return
    if (!view.isAttachedToWindow) return
    if (gStartupDrawListener != null && gStartupDrawHost?.get() === view) {
        gStartupDrawUntil = android.os.SystemClock.uptimeMillis() + windowMs
        gStartupTreeDirty = true
        return
    }
    removeStartupDrawGuard()
    val tree = view.viewTreeObserver
    if (!tree.isAlive) return
    val listener = object : android.view.ViewTreeObserver.OnPreDrawListener {
        override fun onPreDraw(): Boolean {
            if (!gUiActive || gStartupDrawHost?.get() !== view ||
                android.os.SystemClock.uptimeMillis() > gStartupDrawUntil) {
                removeStartupDrawGuard()
                return true
            }
            if (!gStartupTreeDirty || gUiApplying.get() == true) return true
            gStartupTreeDirty = false
            LogUtil.incr("startupDrawRefresh")
            try {
                performFullUiRefresh()
            } catch (e: Throwable) {
                LogUtil.warn("首屏预绘制刷新失败: ${e.javaClass.simpleName}")
            }
            return true
        }
    }
    gStartupDrawHost = java.lang.ref.WeakReference(view)
    gStartupDrawListener = listener
    gStartupDrawUntil = android.os.SystemClock.uptimeMillis() + windowMs
    gStartupTreeDirty = true
    tree.addOnPreDrawListener(listener)
}
