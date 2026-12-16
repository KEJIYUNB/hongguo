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
    if (gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE) || v == null) return false
    return try {
        val idName = viewEntryName(v)
        (idName == if (gPkg == TargetNames.CN_PACKAGE) "arv" else "bottom_tab_mask") ||
            (isCnPlayerLayout() && idName == "asm" && v.javaClass == View::class.java &&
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
    if (lp.bottomMargin != state.base + state.applied) state.base = lp.bottomMargin
    val wanted = state.base + inset
    state.applied = inset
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
    val slot = direct(layer, "i19") ?: return
    val bar = direct(layer, "i9e")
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
        val dot = bar.findViewById<View>(bar.resources.getIdentifier("f81", "id", gPkg))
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
        tab == null || !tab.isShown || viewEntryName(tab) != "apk" || tab.rootView !== pager.rootView) return 0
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
            direct(layer, "i9e")?.let { it.isShown && it.height > 0 } == true
    }) gap else 0
}

internal fun Hooks.syncCnHomeVisibility(v: View) {
    if (!isCnPlayerLayout() || Looper.myLooper() != Looper.getMainLooper() || homeTabReserves.isEmpty()) return
    if (isNativeMainBottomFrame(v)) updateHomeTabReserves(v)
    else homeControlInsets[v.parent as? View]?.let { state ->
        if (viewEntryName(v) == "bottom_relate_series_container" || viewEntryName(v) == "i9e") state.owner.get()?.let { syncHomeTabReserve(it) }
    }
}

internal fun Hooks.forgetHomeControl(layer: View) {
    val state = homeControlInsets.remove(layer) ?: return
    if (isCnPlayerLayout() && layer is ViewGroup) {
        layer.removeOnLayoutChangeListener(cnGapLayout)
        applyCnHomeGap(layer, state, 0)
    }
    applyHomeControlInset(layer, state, 0)
    layer.removeOnAttachStateChangeListener(homeControlDetach)
}

internal fun Hooks.syncHomeControlLayer(layer: View) {
    if (layer !is ViewGroup || layer.id <= 0) return
    when {
        isCnPlayerLayout() -> if (viewEntryName(layer) != CnHost.CONTROLS || layer.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout") return
        isOversea74332() -> {
            val id = viewEntryName(layer)
            if (id != "series_controller_content_new" && id != "series_controller_content") return
        }
        else -> return
    }
    val holder = layer.parent as? FrameLayout ?: return
    if (!holder.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout")) return
    val pager = generateSequence(holder.parent as? View) { it.parent as? View }.firstOrNull(::isAdaptedHomePager) ?: return
    val lp = layer.layoutParams as? FrameLayout.LayoutParams ?: return
    if (lp.height != ViewGroup.LayoutParams.MATCH_PARENT) return
    val state = homeControlInsets.getOrPut(layer) {
        if (isCnPlayerLayout()) layer.addOnLayoutChangeListener(cnGapLayout)
        layer.addOnAttachStateChangeListener(homeControlDetach)
        HomeControlInset(java.lang.ref.WeakReference(pager), lp.bottomMargin)
    }
    if (state.owner.get() !== pager) state.owner = java.lang.ref.WeakReference(pager)
    if (isCnPlayerLayout()) syncHomeTabReserve(pager)
    applyHomeControlInset(layer, state, homeTabReserves[pager]?.inset ?: 0)
    if (isCnPlayerLayout()) applyCnHomeGap(layer, state, homeTabReserves[pager]?.gap ?: 0)
}

internal fun Hooks.isCnHomePager(view: View?): Boolean = isCnPlayerLayout() && view is FrameLayout &&
    view.javaClass.name == "com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container" &&
    viewEntryName(view) == CnHost.PAGER && viewEntryName(view.parent as? View) == "jbt" &&
    view.parent?.javaClass?.name == "com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView"

internal fun Hooks.inCnHomeFeed(view: View?): Boolean = isCnPlayerLayout() &&
    generateSequence(view) { it.parent as? View }.any(::isCnHomePager)

internal fun Hooks.isAdaptedHomePager(view: View?): Boolean = isCnHomePager(view) || isOverseaHomePager(view)

private fun Hooks.isOverseaHomePager(view: View?): Boolean = isOversea74332() && view is FrameLayout &&
    view.javaClass.name == "com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container" &&
    viewEntryName(view) == "view_pager_container" && viewEntryName(view.parent as? View) == "touch_listen_view"

private fun Hooks.shouldReleaseHomeTabReserve(tab: View?): Boolean {
    if (tab == null || !gMasterOn || !gBottomTabsOn || !isInsideCurrentActivityDecor(tab) ||
        currentShortVideoHolder() == null) return false
    val native = gSavedViewStates[tab]?.visibility ?: gPauseForcedStates[tab]?.nativeVisibility ?: tab.visibility
    return native != View.GONE && (!isCnPlayerLayout() || viewEntryName(tab) == "apk")
}

internal fun Hooks.syncHomeTabReserve(view: View, hostMargin: Int? = null) {
    val tab = findNativeMainBottomFrame(gCurrentActivity)?.takeIf { it.rootView === view.rootView }
    if (isCnPlayerLayout() && view.layoutParams is ViewGroup.MarginLayoutParams && !homeTabReserves.containsKey(view)) {
        view.addOnAttachStateChangeListener(homePagerDetach)
    }
    applyHomeTabReserve(view, shouldReleaseHomeTabReserve(tab), hostMargin, tab)
}

internal fun Hooks.applyHomeTabReserve(view: View, release: Boolean, hostMargin: Int?, tab: View? = null) {
    val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    val old = homeTabReserves[view]
    val native = hostMargin ?: old?.takeIf { lp.bottomMargin == it.pager }?.native ?: lp.bottomMargin
    val retained = !gAppForeground && gMasterOn && gBottomTabsOn && old?.pager == 0 &&
        tab != null && tab.rootView === view.rootView && isInsideCurrentActivityDecor(view)
    val expanded = release || retained
    val gap = if (expanded) 0 else cnPlayingGap(view, tab, native)
    val next = when {
        expanded && (native >= 0 || isCnPlayerLayout()) -> HomeReserve(native, 0, native, 0)
        gap > 0 -> HomeReserve(native, native, 0, gap)
        else -> null
    }
    homeTabReserves[view] = next
    if (old != next) for ((layer, state) in homeControlInsets.entries.toList()) {
        if (state.owner.get() !== view) continue
        applyHomeControlInset(layer, state, next?.inset ?: 0)
        if (isCnPlayerLayout() && layer is ViewGroup) applyCnHomeGap(layer, state, next?.gap ?: 0)
    }
    val wanted = next?.pager ?: native
    if (lp.bottomMargin != wanted) { lp.bottomMargin = wanted; view.layoutParams = lp }
}

internal fun Hooks.updateHomeTabReserves(tab: View?) {
    if ((!isOversea74332() && !isCnPlayerLayout()) || homeTabReserves.isEmpty()) return
    val release = shouldReleaseHomeTabReserve(tab)
    for (pager in homeTabReserves.keys.toList()) {
        if (isCnPlayerLayout() && tab != null && pager.rootView !== tab.rootView) continue
        applyHomeTabReserve(pager, release && pager.rootView === tab?.rootView, null, tab)
    }
}
