package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.restoreAllSavedViews() {
    restorePauseForcedViews(restoreHidden = false)
    restoreFeedViewportBottomMargins(clear = true)
    restoreBottomLayoutReclaim()
    gUiHiddenTargets.clear()
    val entries = synchronized(gSavedViewStates) {
        val copy = gSavedViewStates.entries.map { Pair(it.key, SavedViewState(it.value.visibility, it.value.alpha)) }
        gSavedViewStates.clear()
        copy
    }
    for ((v, state) in entries) {
        if (isVideoRenderNode(v)) continue
        if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(v)) {
            setModuleVisibility(v, View.GONE)
            continue
        }
        if (bottomTabsHidden() && (isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v))) {
            rememberViewState(v, state.visibility)
            setModuleVisibility(v, View.GONE)
            continue
        }

        if (gMasterOn && gFullscreenWatchHideOn &&
            synchronized(gKnownFullscreenWatchViews) { gKnownFullscreenWatchViews.containsKey(v) } &&
            !(pauseRestoreActive())) {
            rememberViewState(v, state.visibility)
            if (!applyOpacity(v, OpacityControl.FULLSCREEN_WATCH)) setModuleVisibility(v, View.GONE)
            continue
        }
        if (gMasterOn && gPlayerOn && !(pauseRestoreActive()) &&
            !opacityEnabled(OpacityControl.PLAYER) && isKnownSeriesBarAny(v)) {
            rememberViewState(v, state.visibility)
            setModuleVisibility(v, View.GONE)
            continue
        }
        try {
            internalViewMutation {
                v.alpha = state.alpha
                v.visibility = state.visibility
            }
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
        } catch (_: Throwable) {}
    }
    val masks = synchronized(gForcedShortMaskVisibility) {
        gForcedShortMaskVisibility.entries.map { it.key to it.value }.also { gForcedShortMaskVisibility.clear() }
    }
    for ((view, visibility) in masks) if (!isVideoRenderNode(view)) internalViewMutation { view.visibility = visibility }
    synchronized(gCleanMaskViews) { gCleanMaskViews.clear() }
    if (entries.isNotEmpty()) LogUtil.info("restore saved views: ${entries.size}")
}

internal fun Hooks.forceRestoreBottomChrome(reason: String = "toggle") {
    if (isCnLegacy63599() && bottomTabsHidden()) {
        forceRestoreBottomNavTree()
        LogUtil.info("底部布局保持隐藏，跳过恢复重排 | reason=$reason")
        return
    }
    forceRestoreBottomNavTree()
    updateHomeTabReserves(findNativeMainBottomFrame(gCurrentActivity))
    val masks = synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews.keys.toList() }
    for (view in masks) {
        if (gMasterOn && pauseRestoreActive()) forceOnePauseRestoreView(view)
        else restoreView(view)
    }
    restoreFeedViewportBottomMargins(clear = true)
    restoreBottomLayoutReclaim()
    LogUtil.info("底部布局按原生状态恢复 | reason=$reason")
}

internal fun Hooks.forceRestoreBottomNavTree() {
    val known = synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews.keys.toList() }
    val targets = LinkedHashSet<View>()
    for (view in known) {
        if (isMainBottomNavContainer(view)) targets.add(view)
        else synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews.remove(view) }
    }
    findNativeMainBottomFrame(gCurrentActivity)?.let { targets.add(it) }
    for (view in targets) {
        if (gMasterOn && bottomTabsHidden()) collapseNativeMainBottomFrame(view)
        else if (gMasterOn && pauseRestoreActive()) forceOnePauseRestoreView(view)
        else restoreView(view)
    }
}

internal fun Hooks.forceOnePauseRestoreView(v: View?) {
    if (v == null || v is android.view.ViewStub || HomeChannelControls.contains(v) || BottomTabControls.contains(v) || isVideoRenderNode(v)) return
    if (qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(v)) return
    if (bottomTabsHidden() && (isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v))) return
    val saved = synchronized(gSavedViewStates) { gSavedViewStates[v] }
    val maskVisibility = synchronized(gForcedShortMaskVisibility) { gForcedShortMaskVisibility[v] }
    val paused = synchronized(gPauseForcedStates) { gPauseForcedStates[v] }
    val nativeVisibility = saved?.visibility ?: paused?.nativeVisibility ?: maskVisibility ?: return
    val visibility = PauseRestorePolicy.targetVisibility(saved?.visibility, paused?.nativeVisibility,
        maskVisibility, shouldShowPausedSeriesAction(v)) ?: return
    val alpha = saved?.alpha ?: paused?.nativeAlpha ?: v.alpha
    if (v.visibility == visibility && v.alpha == alpha) return
    try {
        synchronized(gPauseForcedStates) {
            if (!gPauseForcedStates.containsKey(v)) {
                gPauseForcedStates[v] = PauseForcedState(
                    v.visibility, v.alpha, v.translationX, PauseTopInsets.nativeTranslationY(v), nativeVisibility, alpha,
                )
            }
        }
        internalViewMutation {
            v.visibility = visibility
            v.alpha = alpha
        }
        v.requestLayout()
    } catch (_: Throwable) {}
}

internal fun Hooks.scanTreePauseRestore(v: View?) {
    if (v == null) return
    try {
        if (v.id > 0 && gPauseRestoreIdSet.contains(v.id)) {
            forceOnePauseRestoreView(v)
        }
    } catch (_: Throwable) {}
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreePauseRestore(v.getChildAt(i))
}

internal fun Hooks.forcePauseEpisodeSelector(root: View?) {
    if (root == null || (isOversea74332() && isOverseaHomeCatalog(root))) return
    if (isOverseaEpisodeStrip(root)) {
        forceOnePauseRestoreView(root)
        return
    }
    if (root is TextView) {
        val text = try { root.text?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
        val hit = text.contains("选集") || text.equals("Episodes", true) || text.startsWith("Episode", true)
        if (hit) {
            forceOnePauseRestoreView(root)

            var node: View? = root.parent as? View
            var depth = 0
            var candidate: View? = null
            while (node != null && depth++ < 4) {
                if (node is ViewGroup && node.width > 0 && node.height > 0) {
                    val density = try { node.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { 1f }
                    val h = node.height / density
                    if (h in 30f..64f) { candidate = node; break }
                }
                node = node.parent as? View
            }
            if (candidate != null) {
                forceOnePauseRestoreView(candidate)
                rememberSeriesToolbar(candidate, 2)
            }
        }
    }
    if (root is ViewGroup) for (i in 0 until root.childCount) forcePauseEpisodeSelector(root.getChildAt(i))
}

private fun Hooks.isPauseOverlayView(v: View): Boolean {
    val name = try { v.javaClass.name.lowercase(java.util.Locale.ROOT) } catch (_: Throwable) { "" }
    return name.contains("mask") || name.contains("cover") || name.contains("shade") ||
        name.contains("backdrop") || name.contains("advert") || name.contains(".ad.") ||
        name.contains("blacklayer") || name.contains("videocontainer") || name.contains("surfacecontainer")
}

private fun Hooks.forcePauseShowOne(current: View) {
    if (isVideoRenderNode(current) || isModulePanelView(current) || !current.isAttachedToWindow) return
    if (isPauseOverlayView(current) || qualityNoticeBlockingEnabled() && isKnownQualityNoticeView(current)) return
    val visibility = current.visibility
    val alpha = current.alpha
    forceOnePauseRestoreView(current)
    if (current.visibility != visibility || current.alpha != alpha) {
        LogUtil.incr("pauseRecordedRestore")
        LogUtil.info("暂停按原生记录还原 | id=${viewEntryName(current)} | class=${current.javaClass.name} | from=$visibility/$alpha | to=${current.visibility}/${current.alpha}")
    }
}

internal fun Hooks.forcePauseShowView(v: View?, maxUp: Int = 0) {
    if (v == null || v is android.view.ViewStub) return
    if (!gMasterOn || !pauseRestoreActive()) return
    if (Looper.myLooper() != Looper.getMainLooper() || !isInsideCurrentActivityDecor(v)) return
    val holderRoot = currentShortVideoHolder()?.first?.let(::shortVideoHolderRoot)
    val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null }
    var node: View? = v
    var depth = 0
    while (node != null && depth <= maxUp) {
        val current = node
        if (current === decor) break
        forcePauseShowOne(current)
        if (holderRoot != null && current === holderRoot) break
        node = current.parent as? View
        depth++
    }
}

internal fun Hooks.logPauseRightChain(agency: Any) {
    val now = android.os.SystemClock.uptimeMillis()
    if (now - gLastPauseChainLogAt < 800L) return
    gLastPauseChainLogAt = now
    val root = rightViewAgencyRoot(agency)
    if (root == null) {
        LogUtil.info("暂停右侧链 | root=null | agency=${agency.javaClass.name}")
        return
    }
    if (!isInsideCurrentActivityDecor(root)) {
        LogUtil.info("暂停右侧链 | root 不在当前窗口 | w=${root.width} h=${root.height} shown=${root.isShown} attached=${root.isAttachedToWindow}")
        return
    }
    val chain = StringBuilder()
    var node: View? = root
    var depth = 0
    while (node != null && depth++ < 10) {
        val current = node
        chain.append(" <- ").append(viewEntryName(current)).append(':').append(current.javaClass.simpleName)
            .append('(').append(current.visibility).append('/').append(current.alpha)
            .append('/').append(current.width).append('x').append(current.height).append(')')
        if (current === gCurrentActivity?.window?.decorView) break
        node = current.parent as? View
    }
    LogUtil.info("暂停右侧链 |$chain")
}

internal fun Hooks.forcePauseRightAgencyTree(agency: Any) {
    val rightRoot = rightViewAgencyRoot(agency) ?: return
    if (!isInsideCurrentActivityDecor(rightRoot)) return
    logPauseRightChain(agency)
    forceOnePauseRestoreView(rightRoot)
    scanTreePauseRestore(rightRoot)
    forcePauseShowView(rightRoot, 1)
}

internal fun Hooks.startPauseWatchdog() {
    LogUtil.info("事件驱动界面模式已启用：无常驻布局扫描与暂停恢复轮询")
}

internal fun Hooks.restorePausedVideoInfoView(view: View) {
    if (!gMasterOn || !pauseRestoreActive() || !gVideoInfoOn) return
    synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews[view] = true }
    val visibility = view.visibility
    val alpha = view.alpha
    forcePauseShowView(view, 2)
    forceOnePauseRestoreView(view)
    if (view.visibility != visibility || view.alpha != alpha) {
        view.requestLayout()
        view.invalidate()
        (view.parent as? View)?.requestLayout()
        LogUtil.incr("pauseVideoInfoRestored")
        LogUtil.info("暂停恢复作品信息 | id=${viewEntryName(view)}")
    }
}

internal fun Hooks.restorePausedVideoInfo() {
    if (!gMasterOn || !pauseRestoreActive() || !gVideoInfoOn) return
    fun walk(view: View) {
        if (isVideoInfoBlock(view)) {
            val tracked = synchronized(gKnownVideoInfoViews) { gKnownVideoInfoViews.containsKey(view) } ||
                synchronized(gSavedViewStates) { gSavedViewStates.containsKey(view) }
            if (tracked) restorePausedVideoInfoView(view)
            return
        }
        if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index))
    }
    gCurrentActivity?.window?.decorView?.let { walk(it) }
}
