package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.hooks.Hooks.HomeReserve
import xyz.kejiyu.hongguo.hooks.Hooks.HomeControlInset

internal fun Hooks.isKnownBottomBackdrop(v: View?): Boolean = if (v == null) false else
    synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews.containsKey(v) }

internal fun Hooks.isNativeMainBottomFrame(v: View?): Boolean =
    v is ViewGroup && v.javaClass.name == "com.dragon.read.widget.BottomTabFrameLayout"

internal fun Hooks.isNativeVideoFeedBottomMask(v: View?): Boolean {
    if (v == null || gPkg != TargetNames.CN_PACKAGE && gPkg != TargetNames.OVERSEA_PACKAGE) return false
    return try {
        val idName = viewEntryName(v)
        if (isCnLegacy63599()) return v.javaClass == View::class.java && idName == "adv" &&
            v.parent?.javaClass?.name == "com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout"
        (idName == if (gPkg == TargetNames.CN_PACKAGE) "arx" else "bottom_tab_mask") ||
            (isCnPlayerLayout() && idName == "aso" && v.javaClass == View::class.java &&
                v.parent?.javaClass?.name == "com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout")
    } catch (_: Throwable) { false }
}

internal fun Hooks.rememberNativeNavBarColor(act: Activity?) {
    if (act == null) return
    try {
        synchronized(gSavedNativeNavBarColors) {
            if (!gSavedNativeNavBarColors.containsKey(act)) {
                gSavedNativeNavBarColors[act] = act.window.navigationBarColor
            }
        }
    } catch (_: Throwable) {}
}

internal fun Hooks.updateNativeNavBarRestoreColor(act: Activity?) {
    if (act == null) return
    try { synchronized(gSavedNativeNavBarColors) { gSavedNativeNavBarColors[act] = act.window.navigationBarColor } }
    catch (_: Throwable) {}
}

internal fun Hooks.restoreNativeBottomWindowColor(act: Activity?) {
    if (act == null || gMasterOn && gNavBarOff) return
    try {
        synchronized(gSavedNativeNavBarColors) { gSavedNativeNavBarColors.remove(act) }?.let {
            act.window.navigationBarColor = it
        }
        applyNavigationBarPolicy(act)
    } catch (_: Throwable) {}
}

private fun Hooks.applyHomeControlInset(layer: View, state: HomeControlInset, inset: Int) {
    val lp = layer.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val previous = state.base + state.applied
    val retained = !gAppForeground && homeControlInsets[layer] === state &&
        state.owner.get()?.let { LiquidGlassBar.reclaimsReserve(it) } == true &&
        LiquidGlassBar.retainingDock(layer.rootView)
    if (lp.bottomMargin != previous) state.base = lp.bottomMargin
    val wanted = if (retained) previous else state.base + inset
    state.applied = wanted - state.base
    if (lp.bottomMargin != wanted) {
        lp.bottomMargin = wanted
        layer.layoutParams = lp
    }
}

internal fun Hooks.direct(layer: ViewGroup, name: String): View? {
    for (i in 0 until layer.childCount) layer.getChildAt(i).let { if (viewEntryName(it) == name) return it }
    return null
}

internal fun Hooks.applyCnHomeGap(layer: ViewGroup, state: HomeControlInset, gap: Int) {
    if (gap == 0 && state.slotApplied == null) return
    val guide = direct(layer, "bottom_guide_line") ?: return
    val slot = direct(layer, "i2g") ?: return
    val bar = direct(layer, "i_s")
    val guideLp = guide.layoutParams ?: return
    val slotLp = slot.layoutParams ?: return
    val end = reflectIntField(guideLp, "guideEnd") ?: return
    val baseEnd = state.guideBase?.takeIf { end == state.guideApplied } ?: end
    val baseHeight = state.slotBase?.takeIf { slotLp.height == state.slotApplied } ?: slotLp.height
    val active = gap > 0 && baseEnd >= 0 && baseHeight >= 0 && bar != null && bar.isShown && bar.height > 0 &&
        direct(layer, "bottom_relate_series_container")?.isShown == true &&
        reflectIntField(bar.layoutParams, "bottomToBottom") == slot.id &&
        reflectIntField(slotLp, "topToTop") == guide.id
    val desiredEnd = if (active) baseEnd + gap else baseEnd
    val desiredHeight = if (active && bar != null) {
        val dot = bar.findViewById<View>(bar.resources.getIdentifier("f7r", "id", gPkg))
        var center = bar.height / 2f
        if (dot != null && dot.isShown && dot.height > 0) {
            var y = dot.height / 2f
            var node: View? = dot
            while (node != null && node !== bar) { y += node.y; node = node.parent as? View }
            if (node === bar && y in 0f..bar.height.toFloat()) center = y
        }
        kotlin.math.round(bar.height - center + (gap + baseEnd) / 2f).toInt()
    } else baseHeight
    state.guideBase = if (active) baseEnd else null
    state.slotBase = if (active) baseHeight else null
    state.guideApplied = if (active) desiredEnd else null
    state.slotApplied = if (active) desiredHeight else null
    if (end != desiredEnd && setReflectIntField(guideLp, "guideEnd", desiredEnd)) guide.layoutParams = guideLp
    if (slotLp.height != desiredHeight) { slotLp.height = desiredHeight; slot.layoutParams = slotLp }
}

private fun Hooks.cnPlayingGap(pager: View, tab: View?, native: Int): Int {
    if (!isCnPlayerLayout() || !gMasterOn || gVideoPaused || opacityEnabled(OpacityControl.BASIC) || native <= 0 ||
        tab == null || !tab.isShown || viewEntryName(tab) != "apm" || tab.rootView !== pager.rootView) return 0
    val parent = pager.parent as? ViewGroup ?: return 0
    if (tab.height == 0 || parent.height == 0) return 0
    val xy = IntArray(2)
    parent.getLocationInWindow(xy)
    val bottom = xy[1] + parent.height - parent.paddingBottom
    tab.getLocationInWindow(xy)
    val gap = xy[1] - (bottom - native)
    if (gap !in 1..native) return 0
    return if (homeControlInsets.any { (layer, state) ->
        state.owner.get() === pager && layer is ViewGroup &&
            direct(layer, "bottom_relate_series_container")?.let { it.isShown && it.getGlobalVisibleRect(Rect()) } == true &&
            direct(layer, "i_s")?.let { it.isShown && it.height > 0 } == true
    }) gap else 0
}

internal fun Hooks.syncCnHomeVisibility(v: View) {
    if ((!isCnPlayerLayout() && !isCnLegacy63599() && !isOversea74332()) || Looper.myLooper() != Looper.getMainLooper() || homeTabReserves.isEmpty()) return
    if (isNativeMainBottomFrame(v)) updateHomeTabReserves(v)
    else homeControlInsets[v.parent as? View]?.let { state ->
        val entry = viewEntryName(v)
        if (entry == "bottom_relate_series_container" || entry == "i_s" ||
            isOversea74332() && entry == "short_series_seek_bar_view") state.owner.get()?.let { syncHomeTabReserve(it) }
    }
}

internal fun Hooks.forgetHomeControl(layer: View) {
    val state = homeControlInsets.remove(layer) ?: return
    if (isCnPlayerLayout() && layer is ViewGroup) {
        applyCnHomeGap(layer, state, 0)
    }
    applyHomeControlInset(layer, state, 0)
    layer.removeOnLayoutChangeListener(cnGapLayout)
    layer.removeOnAttachStateChangeListener(homeControlDetach)
}

private fun Hooks.homeControlBottomInset(layer: View, owner: View): Int {
    val native = if (isCnLegacy63599()) generateSequence(layer.parent as? View) { it.parent as? View }
        .sumOf { homeTabReserves[it]?.inset ?: 0 }
    else homeTabReserves[owner]?.inset ?: 0
    return LiquidGlassBar.controlInset(layer, owner, native)
}

private fun Hooks.trackHomeControl(layer: View, pager: View, lp: ViewGroup.MarginLayoutParams): HomeControlInset {
    val state = homeControlInsets.getOrPut(layer) {
        if (isCnPlayerLayout() || isCnLegacy63599() || isOversea74332()) layer.addOnLayoutChangeListener(cnGapLayout)
        layer.addOnAttachStateChangeListener(homeControlDetach)
        HomeControlInset(java.lang.ref.WeakReference(pager), lp.bottomMargin)
    }
    if (state.owner.get() !== pager) state.owner = java.lang.ref.WeakReference(pager)
    return state
}

private fun Hooks.syncCnDragPanel(panel: ViewGroup, pager: View? = null) {
    val drag = panel.parent as? FrameLayout ?: return
    val overlay = drag.parent as? RelativeLayout ?: return
    if (viewEntryName(overlay) != "i5b" || direct(panel, "htw") == null || direct(panel, "j52") == null) return
    val holder = overlay.parent as? FrameLayout ?: return
    if (!holder.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout")) return
    val lp = drag.layoutParams as? RelativeLayout.LayoutParams ?: return
    if (lp.getRule(RelativeLayout.ALIGN_PARENT_BOTTOM) == 0) return
    val owner = pager ?: generateSequence(holder.parent as? View) { it.parent as? View }.firstOrNull(::isCnHomePager) ?: return
    val state = trackHomeControl(drag, owner, lp)
    applyHomeControlInset(drag, state, homeControlBottomInset(drag, owner))
}

internal fun Hooks.syncHomeControlLayer(layer: View) {
    if (layer !is ViewGroup || layer.id <= 0) return
    val id = viewEntryName(layer)
    when {
        isCnLegacy63599() -> if (id != "f2p" || layer !is RelativeLayout) return
        isCnPlayerLayout() -> {
            if (CnHost.supportsFeedViewport(gTargetVersionCode) && id == "th") return syncCnDragPanel(layer)
            if (id != CnHost.CONTROLS || layer.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout") return
        }
        isOversea74332() -> {
            if (id != "series_controller_content_new" && id != "series_controller_content") return
        }
        else -> return
    }
    val holder = layer.parent as? FrameLayout ?: return
    if (!holder.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout")) return
    val pager = generateSequence(holder.parent as? View) { it.parent as? View }.firstOrNull(::isAdaptedHomePager) ?: return
    val lp = layer.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT) return
    val state = trackHomeControl(layer, pager, lp)
    if (isCnLegacy63599()) {
        syncLegacyHomeGradient(layer)
        generateSequence(holder.parent as? View) { it.parent as? View }
            .filter(::isAdaptedHomePager).forEach { syncHomeTabReserve(it) }
    } else if (isCnPlayerLayout() || isOversea74332()) {
        syncHomeTabReserve(pager)
        if (isCnPlayerLayout() && CnHost.supportsFeedViewport(gTargetVersionCode)) {
            val overlay = direct(holder, "i5b") as? RelativeLayout
            if (overlay != null) for (i in 0 until overlay.childCount) {
                val drag = overlay.getChildAt(i) as? FrameLayout ?: continue
                val panel = direct(drag, "th") as? ViewGroup ?: continue
                syncCnDragPanel(panel, pager)
            }
        }
    }
    applyHomeControlInset(layer, state, homeControlBottomInset(layer, pager))
    if (isCnPlayerLayout()) applyCnHomeGap(layer, state, homeTabReserves[pager]?.gap ?: 0)
}

internal fun Hooks.isLegacyHomePager(view: View?): Boolean {
    if (!isCnLegacy63599() || view !is FrameLayout || viewEntryName(view) != "gyq" ||
        view.javaClass != FrameLayout::class.java ||
        view.parent?.javaClass?.name != "com.dragon.read.component.shortvideo.impl.v2.widget.PullToRefreshDetectLayout") return false
    val pager = direct(view, "l9") ?: return false
    return pager.javaClass.name == "androidx.viewpager2.widget.ViewPager2" &&
        generateSequence(view.parent as? View) { it.parent as? View }.any {
            it.javaClass.name == "com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout"
        }
}

internal fun Hooks.isLegacyHomeOuter(view: View?): Boolean {
    if (!isCnLegacy63599() || view !is FrameLayout || view.javaClass != FrameLayout::class.java) return false
    fun ownsPager(container: ViewGroup): Boolean = (0 until container.childCount).any {
        container.getChildAt(it).javaClass.name == "com.dragon.read.widget.viewpager.CustomScrollViewPager"
    }
    if (viewEntryName(view) == "gyr") return ownsPager(view)
    if (view.id == View.NO_ID && direct(view, "a_a")?.javaClass?.name == "com.dragon.read.widget.viewpager.CustomScrollViewPager") {
        val content = view.parent as? FrameLayout ?: return false
        return viewEntryName(content) == "cd3"
    }
    if (viewEntryName(view) != "a4q") return false
    val coordinator = direct(view, "ddm") as? ViewGroup ?: return false
    val content = direct(coordinator, "gyr") as? FrameLayout ?: return false
    return ownsPager(content)
}

internal fun Hooks.isCnHomePager(view: View?): Boolean = isCnPlayerLayout() && view is FrameLayout &&
    view.javaClass.name == "com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container" &&
    viewEntryName(view) == CnHost.PAGER && viewEntryName(view.parent as? View) == "jdb" &&
    view.parent?.javaClass?.name == "com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView"

internal fun Hooks.inCnHomeFeed(view: View?): Boolean = (isCnPlayerLayout() || isCnLegacy63599()) &&
    generateSequence(view) { it.parent as? View }.any { isCnHomePager(it) || isLegacyHomePager(it) || isLegacyHomeOuter(it) }

internal fun Hooks.isAdaptedHomePager(view: View?): Boolean = isCnHomePager(view) || isLegacyHomePager(view) || isLegacyHomeOuter(view) || isOverseaHomePager(view)

internal fun Hooks.isOverseaHomePager(view: View?): Boolean = isOversea74332() && view is FrameLayout &&
    view.javaClass.name == "com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container" &&
    viewEntryName(view) == "view_pager_container" && viewEntryName(view.parent as? View) == "touch_listen_view"

private fun Hooks.shouldReleaseHomeTabReserve(tab: View?): Boolean {
    if (tab == null || !gMasterOn || !gBottomTabsOn || !isInsideCurrentActivityDecor(tab)) return false
    val legacyFeed = isCnLegacy63599() && bottomTabsHidden() &&
        (homeFeedPageVisible() || android.os.SystemClock.uptimeMillis() <= gStartupGraceUntil)
    if (currentShortVideoHolder() == null && !legacyFeed) return false
    val native = gSavedViewStates[tab]?.visibility ?: gPauseForcedStates[tab]?.nativeVisibility ?: tab.visibility
    return native != View.GONE && when {
        isCnLegacy63599() -> viewEntryName(tab) == "ac6"
        isCnPlayerLayout() -> viewEntryName(tab) == "apm"
        else -> true
    }
}

internal fun Hooks.syncHomeTabReserve(view: View, hostMargin: Int? = null) {
    val tab = findNativeMainBottomFrame(gCurrentActivity)?.takeIf { it.rootView === view.rootView }
    if ((isCnPlayerLayout() || isCnLegacy63599()) && view.layoutParams is ViewGroup.MarginLayoutParams && !homeTabReserves.containsKey(view)) {
        view.addOnAttachStateChangeListener(homePagerDetach)
    }
    applyHomeTabReserve(view, shouldReleaseHomeTabReserve(tab), hostMargin, tab)
}

private fun Hooks.cnControlReserve(tab: View?, native: Int): Int {
    val height = tab?.height?.takeIf { it > 0 } ?: gOriginalMainBottomHeightPx
    if (height <= 0 || native < 0) return native
    return if (native < height / 2) native + height else maxOf(native, height)
}

internal fun Hooks.applyHomeTabReserve(view: View, release: Boolean, hostMargin: Int?, tab: View? = null) {
    val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val old = homeTabReserves[view]
    val native = hostMargin ?: old?.takeIf { lp.bottomMargin == it.pager }?.native ?: lp.bottomMargin
    val retained = gMasterOn && gBottomTabsOn && old?.pager == 0 && tab != null &&
        tab.rootView === view.rootView && isInsideCurrentActivityDecor(view) &&
        when {
            isCnLegacy63599() -> LegacySwipeViewport.keepExpanded(view, tab)
            !gAppForeground -> true
            isCnPlayerLayout() && CnHost.supportsFeedViewport(gTargetVersionCode) ->
                gVideoScrolling.keys.any { it.isAttachedToWindow && isDescendantOf(it, view) }
            else -> false
        }
    val hiddenFeed = !release && !retained && gMasterOn && gBottomTabsOn && gAppForeground &&
        CnHost.supportsFeedViewport(gTargetVersionCode) && isCnHomePager(view) && view.isShown &&
        tab != null && tab.rootView === view.rootView && viewEntryName(tab) == "apm" &&
        tab.visibility == View.GONE && gUiHiddenTargets[tab] == View.GONE &&
        gSavedViewStates[tab]?.visibility == View.VISIBLE && isInsideCurrentActivityDecor(view)
    val expanded = release || retained || hiddenFeed
    val gap = if (expanded) 0 else cnPlayingGap(view, tab, native)
    val inset = if (expanded && isCnPlayerLayout() && CnHost.supportsFeedViewport(gTargetVersionCode)) {
        cnControlReserve(tab, native)
    } else native
    val base = when {
        expanded && (native >= 0 || isCnPlayerLayout()) -> HomeReserve(native, 0, inset, 0)
        gap > 0 -> HomeReserve(native, native, 0, gap)
        else -> null
    }
    val next = if (LiquidGlassBar.reclaimsReserve(view)) {
        HomeReserve(base?.native ?: native, 0, base?.inset ?: inset, base?.gap ?: gap)
    } else base
    homeTabReserves[view] = next
    for ((layer, state) in homeControlInsets.entries.toList()) {
        val owner = state.owner.get() ?: continue
        if (owner !== view && (!isCnLegacy63599() || !isDescendantOf(layer, view))) continue
        applyHomeControlInset(layer, state, homeControlBottomInset(layer, owner))
        if (isCnPlayerLayout() && layer is ViewGroup) applyCnHomeGap(layer, state, next?.gap ?: 0)
    }
    val wanted = next?.pager ?: native
    if (lp.bottomMargin != wanted) { lp.bottomMargin = wanted; view.layoutParams = lp }
}

internal fun Hooks.updateHomeTabReserves(tab: View?) {
    if ((!isOversea74332() && !isCnPlayerLayout() && !isCnLegacy63599()) || homeTabReserves.isEmpty()) return
    if (isCnPlayerLayout() && CnHost.supportsFeedViewport(gTargetVersionCode) && tab != null && viewEntryName(tab) != "apm") return
    val release = shouldReleaseHomeTabReserve(tab)
    for (pager in homeTabReserves.keys.toList()) {
        if ((isCnPlayerLayout() || isCnLegacy63599()) && tab != null && pager.rootView !== tab.rootView) continue
        applyHomeTabReserve(pager, release && pager.rootView === tab?.rootView, null, tab)
    }
}
