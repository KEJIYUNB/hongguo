package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.collapseNativeMainBottomFrame(v: View?) {
    if (v == null || (!isNativeMainBottomFrame(v) && !isMainBottomNavContainer(v)) || !isInsideCurrentActivityDecor(v)) return
    if (!bottomTabsHidden()) {
        restoreView(v)
        updateHomeTabReserves(v)
        return
    }
    try {
        synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews[v] = true }
        gUiHiddenTargets[v] = View.GONE
        if (v.visibility != View.GONE) {
            rememberViewState(v)
            val oldHeight = if (v.height > 0) v.height else v.measuredHeight
            setModuleVisibility(v, View.GONE)
            LogUtil.info("底部原生栏已折叠 | pkg=$gPkg | id=${viewEntryName(v)} | h=${oldHeight}px")
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
        }
        rememberNativeNavBarColor(gCurrentActivity)
        applyNavigationBarPolicy(gCurrentActivity)
        updateHomeTabReserves(v)
        LogUtil.incr("nativeBottomFrameCollapse")
    } catch (e: Throwable) {
        LogUtil.warn("collapse native BottomTabFrameLayout failed: $e")
    }
}

internal fun Hooks.collapseNativeVideoFeedBottomMask(v: View?) {
    if (v == null || !isNativeVideoFeedBottomMask(v)) return
    if (!bottomTabsHidden()) {
        restoreView(v)
        return
    }
    try {
        synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews[v] = true }
        gUiHiddenTargets[v] = View.GONE
        if (v.visibility != View.GONE) {
            rememberViewState(v)
            val oldHeight = if (v.height > 0) v.height else v.measuredHeight
            setModuleVisibility(v, View.GONE)
            LogUtil.info("短视频底部 mask 已折叠 | pkg=$gPkg | id=${viewEntryName(v)} | h=${oldHeight}px")
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
        }
        LogUtil.incr("nativeVideoFeedBottomMaskCollapse")
    } catch (e: Throwable) {
        LogUtil.warn("collapse VideoFeedTabBottomMask failed: $e")
    }
}

internal fun Hooks.isWatchBottomReserveView(v: View?): Boolean {
    if (v == null || v.javaClass.name != "android.view.View") return false
    if (!isNativeVideoFeedBottomMask(v)) return false
    val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
    val density = dm.density.coerceAtLeast(0.1f)
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return false
    if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.9f) return false
    val hDp = height / density
    if (hDp !in 2f..80f) return false
    val loc = IntArray(2)
    return try {
        v.getLocationOnScreen(loc)
        loc[1] + height >= dm.heightPixels * 0.85f
    } catch (_: Throwable) { false }
}

internal fun Hooks.collapseWatchBottomReserve(v: View?) {
    if (v == null || !gMasterOn || (!gControlOn && !gPlayerOn) ||
        (pauseRestoreActive())) return
    if (!isWatchBottomReserveView(v)) return
    try {
        synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews[v] = true }
        val control = if (gPlayerOn && ControlOpacityStore.isEnabled(OpacityControl.PLAYER)) OpacityControl.PLAYER else OpacityControl.BASIC
        if (applyOpacity(v, control)) return
        clearOpacity(v, control)
        gUiHiddenTargets[v] = View.GONE
        if (v.visibility != View.GONE) {
            rememberViewState(v)
            val oldHeight = if (v.height > 0) v.height else v.measuredHeight
            setModuleVisibility(v, View.GONE)
            LogUtil.info("联播页底部预留位已折叠 | id=arc | h=${oldHeight}px")
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
        }
        LogUtil.incr("watchBottomReserveCollapse")
    } catch (e: Throwable) {
        LogUtil.warn("collapse watch bottom reserve failed: $e")
    }
}

internal fun Hooks.findNativeMainBottomFrame(act: Activity?): View? {
    if (act == null || gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE)) return null
    val fieldCandidates = when (gPkg) {
        TargetNames.CN_PACKAGE -> listOf("Q", "P", "I", "H", "G")
        TargetNames.OVERSEA_PACKAGE -> listOf("K", "G", "H")
        else -> emptyList()
    }
    for (fieldName in fieldCandidates) {
        try {
            val byField = findFieldValue(act, fieldName) as? View
            if (isNativeMainBottomFrame(byField)) return byField
        } catch (_: Throwable) {}
    }
    val idCandidates = when (gPkg) {
        TargetNames.CN_PACKAGE -> if (isCnPlayerLayout()) listOf("apm") else listOf("ap7", "bottom_bar_layout")
        TargetNames.OVERSEA_PACKAGE -> listOf("bottom_bar_layout")
        else -> emptyList()
    }
    for (entry in idCandidates) {
        try {
            val id = act.resources.getIdentifier(entry, "id", gPkg)
            if (id != 0) {
                val byId = act.findViewById<View>(id)
                if (isNativeMainBottomFrame(byId)) return byId
            }
        } catch (_: Throwable) {}
    }
    fun walk(v: View?): View? {
        if (v == null) return null
        if (isNativeMainBottomFrame(v)) return v
        if (v is ViewGroup) for (i in 0 until v.childCount) {
            val hit = walk(v.getChildAt(i))
            if (hit != null) return hit
        }
        return null
    }
    return try { walk(act.window?.decorView) } catch (_: Throwable) { null }
}

internal fun Hooks.enforceNativeMainBottomHidden(act: Activity?) {
    if (act == null || act !== gCurrentActivity || act.isFinishing || act.isDestroyed) return
    collapseNativeMainBottomFrame(findNativeMainBottomFrame(act))
}

private var homeFeedProbeAt = 0L
private var homeFeedProbeValue = false
private var homeFeedProbeOwner: java.lang.ref.WeakReference<Activity>? = null
private var homeFeedProbeLogAt = 0L

private fun Hooks.findChannelTabLayout(root: View?): View? {
    if (root == null) return null
    if (root.javaClass.name == "com.dragon.read.widget.tab.SlidingTabLayout") return root
    if (root is ViewGroup) for (index in 0 until root.childCount) {
        val hit = findChannelTabLayout(root.getChildAt(index))
        if (hit != null) return hit
    }
    return null
}

internal fun Hooks.homeFeedPageVisible(): Boolean {
    val act = gCurrentActivity ?: return false
    val now = android.os.SystemClock.uptimeMillis()
    if (homeFeedProbeOwner?.get() === act && now - homeFeedProbeAt < 120L) return homeFeedProbeValue
    homeFeedProbeOwner = java.lang.ref.WeakReference(act)
    homeFeedProbeAt = now
    val result = runCatching {
        val decor = act.window?.decorView ?: return@runCatching false
        val metrics = decor.resources.displayMetrics
        val needArea = metrics.widthPixels.toLong() * metrics.heightPixels * 2L
        fun shown(view: View?): Boolean {
            if (view == null || !view.isAttachedToWindow || !view.isShown || view.width <= 0 || view.height <= 0) return false
            val rect = android.graphics.Rect()
            if (!view.getGlobalVisibleRect(rect)) return false
            return rect.width().toLong() * rect.height() * 5L >= needArea
        }
        val pager = findFeedViewport(decor)
        val pagerOk = shown(pager)
        if (pagerOk) return@runCatching true
        val channel = findChannelTabLayout(decor)
        val channelOk = shown(channel)
        if ((pagerOk || channelOk).not() && now - homeFeedProbeLogAt > 400L) {
            homeFeedProbeLogAt = now
            val pageInfo = if (pager == null) "pager=null" else
                "pager=${pager.javaClass.simpleName}/${viewEntryName(pager)} shown=${pager.isShown} attached=${pager.isAttachedToWindow} size=${pager.width}x${pager.height}"
            val channelInfo = if (channel == null) "channel=null" else
                "channel=${viewEntryName(channel)} shown=${channel.isShown} size=${channel.width}x${channel.height}"
            LogUtil.info("首页可见探测 | pager=$pagerOk channel=$channelOk | $pageInfo | $channelInfo")
        }
        pagerOk || channelOk
    }.getOrDefault(false)
    homeFeedProbeValue = result
    return result
}

internal fun Hooks.findFeedViewport(root: View?): View? {
    if (root == null) return null
    try {
        if (root.javaClass.name == "androidx.viewpager2.widget.ViewPager2") return root
        val idName = viewEntryName(root)

        if (root is ViewGroup && (idName == "view_pager_container" || isCnPlayerLayout() &&
                (idName == CnHost.PAGER || idName == "he5") && root.javaClass.name.endsWith("ViewPager2Container"))) return root
    } catch (_: Throwable) {}
    if (root is ViewGroup) {
        for (i in 0 until root.childCount) {
            val hit = findFeedViewport(root.getChildAt(i))
            if (hit != null) return hit
        }
    }
    return null
}

internal fun Hooks.reclaimFeedViewportBottomMargin(root: View?) {
    if (isOversea74332() || !gMasterOn || !gControlOn || (pauseRestoreActive())) return
    val pager = findFeedViewport(root) ?: return
    if (inCnHomeFeed(pager)) return
    try {
        synchronized(gKnownFeedViewportViews) { gKnownFeedViewportViews[pager] = true }
        val lp = pager.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        val nativeBottom = lp.bottomMargin
        if (nativeBottom > 0) {

            synchronized(gFeedViewportNativeBottomMargins) {
                gFeedViewportNativeBottomMargins[pager] = nativeBottom
            }
            lp.bottomMargin = 0
            pager.layoutParams = lp
            pager.requestLayout()
            (pager.parent as? View)?.requestLayout()
            LogUtil.info("首页视频底部占位已回收 | pkg=$gPkg | id=${viewEntryName(pager)} | ${nativeBottom}px -> 0")
            LogUtil.incr("feedViewportBottomMarginReclaim")
        }
    } catch (e: Throwable) {
        LogUtil.warn("reclaim feed viewport bottom margin failed: $e")
    }
}

internal fun Hooks.enforceKnownFeedViewportBottomMargin() {
    if (!gMasterOn || !gControlOn || (pauseRestoreActive())) return
    val views = synchronized(gKnownFeedViewportViews) { gKnownFeedViewportViews.keys.toList() }
    for (pager in views) reclaimFeedViewportBottomMargin(pager)
}

internal fun Hooks.reclaimWatchPlayerBottomMargin(v: View?) {
    if (v == null || !gMasterOn || !gPlayerOn || (pauseRestoreActive())) return
    if (isCommentLayoutFrozen()) return
    if (!isWatchPlayerNode(v)) return
    var node = v.parent as? View
    var hops = 0
    while (node != null && hops++ < 10) {
        if (node.id == android.R.id.content || node === gCurrentActivity?.window?.decorView) break
        val lp = try { node.layoutParams as? ViewGroup.MarginLayoutParams } catch (_: Throwable) { null }
        if (lp != null && lp.bottomMargin > 40) {
            try {
                synchronized(gFeedViewportNativeBottomMargins) {
                    if (!gFeedViewportNativeBottomMargins.containsKey(node)) {
                        gFeedViewportNativeBottomMargins[node] = lp.bottomMargin
                    }
                }
                val reclaimed = lp.bottomMargin
                lp.bottomMargin = 0
                node.layoutParams = lp
                node.requestLayout()
                (node.parent as? View)?.requestLayout()
                LogUtil.info("联播页播放器底边距已回收 | ${node.javaClass.name} id=${viewEntryName(node)} | ${reclaimed}px -> 0")
                LogUtil.incr("watchPlayerMarginReclaim")
            } catch (_: Throwable) {}
        }

        val pb = try { node.paddingBottom } catch (_: Throwable) { 0 }
        if (pb > 100) {
            try {
                synchronized(gWatchPlayerPaddingReserves) {
                    if (!gWatchPlayerPaddingReserves.containsKey(node)) {
                        gWatchPlayerPaddingReserves[node] = pb
                    }
                }
                val reclaimed = pb
                node.setPadding(node.paddingLeft, node.paddingTop, node.paddingRight, 0)
                node.requestLayout()
                LogUtil.info("联播页播放器底部padding已回收 | ${node.javaClass.name} id=${viewEntryName(node)} | ${reclaimed}px -> 0")
                LogUtil.incr("watchPlayerPaddingReclaim")
            } catch (_: Throwable) {}
        }
        node = node.parent as? View
    }
}
