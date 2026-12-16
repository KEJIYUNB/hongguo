package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.isInsideHomeHeader(view: View?): Boolean {
    var node = view
    var depth = 0
    while (node != null && depth++ < 10) {
        val entryName = viewEntryName(node)
        if (entryName in setOf("j0t", "j0u")) return true
        if (gPkg == TargetNames.OVERSEA_PACKAGE && entryName == "top_header_container") return true
        node = node.parent as? View
    }
    return false
}

internal fun Hooks.isOverseaHomeHeaderContainer(view: View?): Boolean {
    return gPkg == TargetNames.OVERSEA_PACKAGE &&
        viewEntryName(view) == "top_header_container"
}

internal fun Hooks.isOverseaHomeHeaderDirectChild(view: View?): Boolean {
    return view != null && isOverseaHomeHeaderContainer(view.parent as? View)
}

internal fun Hooks.isOversea74332(): Boolean = gPkg == TargetNames.OVERSEA_PACKAGE && gTargetVersionCode == 74332L

private fun Hooks.hasParentPath(view: View, vararg entries: String): Boolean {
    var node = view
    for (entry in entries) {
        node = node.parent as? View ?: return false
        if (viewEntryName(node) != entry) return false
    }
    return true
}

private fun Hooks.isOverseaHeaderAction(view: View?, entry: String): Boolean =
    view != null && viewEntryName(view) == entry && hasParentPath(view, "top_header_constraint_layout", "top_header_container")

internal fun Hooks.isOverseaHomeTopTab(view: View?): Boolean {
    if (isOversea74332()) return view is ViewGroup && isOverseaHeaderAction(view, "series_mall_tab")
    if (view !is ViewGroup || !isOverseaHomeHeaderDirectChild(view)) return false
    return HomeChannelControls.hasTabs(view)
}

internal fun Hooks.isOverseaHomeSearchButton(view: View?): Boolean {
    if (isOversea74332()) return isOverseaHeaderAction(view, "search_tool_container") ||
        (view != null && viewEntryName(view) == "scroll_search_bar" && hasParentPath(view, "new_search_area", "top_header_container"))
    if (!isOverseaHomeHeaderDirectChild(view) || isOverseaHomeTopTab(view)) return false
    val target = view ?: return false
    val header = target.parent as? View ?: return false
    val width = if (target.width > 0) target.width else target.measuredWidth
    val height = if (target.height > 0) target.height else target.measuredHeight
    val headerWidth = if (header.width > 0) header.width else header.measuredWidth
    val density = try { target.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { return false }
    if (width <= 0 || height <= 0 || headerWidth <= 0) return false
    val location = IntArray(2)
    val headerLocation = IntArray(2)
    try {
        target.getLocationOnScreen(location)
        header.getLocationOnScreen(headerLocation)
    } catch (_: Throwable) {
        return false
    }
    val rightAligned = location[0] >= headerLocation[0] + headerWidth * 0.72f
    val compact = width / density in 20f..88f && height / density in 20f..60f
    return rightAligned && compact
}

internal fun Hooks.isCnProfile(): Boolean = gPkg == TargetNames.CN_PACKAGE

internal fun Hooks.isCnPlayerLayout(): Boolean = isCnProfile()

internal fun Hooks.isCnHomeHeightRequest(): Boolean = isCnPlayerLayout() && Thread.currentThread().stackTrace.any {
    it.className == "com.dragon.read.component.biz.impl.bookmall.fc" && it.methodName == "sb"
}

private fun Hooks.isCnFeedHeaderChild(view: View?, id: String): Boolean {
    if (!isCnPlayerLayout() || view == null) return false
    val parent = view.parent as? ViewGroup ?: return false
    val known = viewEntryName(view) == id && viewEntryName(parent) == "j9i" && viewEntryName(parent.parent as? View) == CnHost.HEADER
    if (known) return true
    if (parent.childCount !in 2..8 || parent.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout" ||
        parent.parent !is FrameLayout) return false
    val expected = when (id) {
        "i51" -> "com.dragon.read.widget.tab.SlidingTabLayout"
        "ewa" -> view.javaClass.name.takeIf { it.endsWith(".ScaleImageView") } ?: return false
        "hz6" -> if (view is FrameLayout) FrameLayout::class.java.name else return false
        else -> return false
    }
    if (view.javaClass.name != expected) return false
    var tabs = 0
    var matching = 0
    for (index in 0 until parent.childCount) {
        val type = parent.getChildAt(index).javaClass.name
        if (type == "com.dragon.read.widget.tab.SlidingTabLayout") tabs++
        if (type == expected) matching++
    }
    return tabs == 1 && matching == 1 && (parent.parent as View).parent.let { outer ->
        outer is ViewGroup && (0 until outer.childCount).any { outer.getChildAt(it).javaClass.name.endsWith(".CustomScrollViewPager") }
    }
}

internal fun Hooks.isHomeTopTab(view: View?): Boolean {
    if (view == null) return false
    if (isCnProfile()) {
        return (viewEntryName(view) == "hyd" && isInsideHomeHeader(view)) ||
            (isCnFeedHeaderChild(view, "i51") && view.javaClass.name.endsWith(".SlidingTabLayout"))
    }
    return isOverseaHomeTopTab(view)
}

internal fun Hooks.isHomeMenuButton(view: View?): Boolean {
    if (isOversea74332()) return isOverseaHeaderAction(view, "iv_drawer")
    return (isCnProfile() && viewEntryName(view) == "eqp" && isInsideHomeHeader(view)) ||
        isCnFeedHeaderChild(view, "ewa")
}

internal fun Hooks.isHomeSearchButton(view: View?): Boolean {
    if (isCnProfile()) {
        val idName = viewEntryName(view)
        return ((idName == "hs9" || idName == "ho5") && isInsideHomeHeader(view)) ||
            isCnFeedHeaderChild(view, "hz6")
    }
    return isOverseaHomeSearchButton(view)
}

internal fun Hooks.isVideoInfoBlock(view: View?): Boolean {
    if (isOversea74332()) {
        if (view !is ViewGroup) return false
        return when (viewEntryName(view)) {
            in overseaInfoSections -> hasParentPath(view, "series_info_panel_container", "series_info_panel")
            "root_view" -> view.javaClass.name.endsWith(".infoheader.WrapWidthLinearLayout") &&
                hasParentPath(view, "", "series_info_header_view", "info_header_container", "series_info_panel_container")
            "series_info_bottom_root" -> view.parent.let { it is View && it.javaClass.name.endsWith(".infobottom.ShortSeriesInfoBottomView") &&
                hasParentPath(it, "info_bottom_container", "series_info_panel_container") }
            else -> false
        }
    }
    if (!isCnProfile() || view == null) return false
    if (view is FrameLayout && viewEntryName(view) == "acs" && viewEntryName(view.parent as? View) == CnHost.CONTROLS &&
        !containsViewClass(view, gNames.danmakuEntranceClass, 6)) return true
    val parent = view.parent as? ViewGroup ?: return false
    if (isCnInfoRow(parent)) return !containsViewClass(view, gNames.danmakuEntranceClass, 2)
    val row = parent.parent as? ViewGroup ?: return false
    return isCnInfoRow(row) && containsViewClass(parent, gNames.danmakuEntranceClass, 2) && !isDanmakuEntrance(view)
}

internal fun Hooks.containsViewClass(view: View?, className: String, depth: Int): Boolean {
    if (view == null || className.isBlank()) return false
    if (view.javaClass.name == className) return true
    if (depth <= 0 || view !is ViewGroup) return false
    for (index in 0 until view.childCount) {
        if (containsViewClass(view.getChildAt(index), className, depth - 1)) return true
    }
    return false
}

internal fun Hooks.isCnInfoRow(view: ViewGroup): Boolean {
    if (view !is LinearLayout || view.parent !is FrameLayout) return false
    return containsViewClass(view, gNames.danmakuEntranceClass, 2) &&
        containsViewClass(view, gNames.videoInfoHeaderClass, 2)
}

internal fun Hooks.isDanmakuEntrance(view: View?): Boolean {
    if (view !is ViewGroup) return false
    val name = view.javaClass.name
    if (name.isBlank() || name != gNames.danmakuEntranceClass) return false
    if (isCnProfile()) return true
    return isOversea74332() && viewEntryName(view) == "publish_danmaku_view" &&
        (hasParentPath(view, "damaku_line_container", "series_info_panel_container", "series_info_panel") ||
            hasParentPath(view, "damaku_line_container", "book_info_panel"))
}

internal fun Hooks.applyOptionalHide(
    view: View,
    enabled: Boolean,
    tracked: MutableMap<View, Boolean>,
    counter: String,
    hiddenVisibility: Int = View.GONE,
) {
    if (gMasterOn && enabled && pauseRestoreActive() && tracked === gKnownVideoInfoViews) {
        restorePausedVideoInfoView(view)
        return
    }
    if (!gMasterOn || !enabled || (pauseRestoreActive())) {
        val wasTracked = synchronized(tracked) { tracked.remove(view) != null }
        if (wasTracked) restoreView(view)
        return
    }
    synchronized(tracked) { tracked[view] = true }
    val control = when {
        tracked === gKnownHomeTabViews -> OpacityControl.HOME_TABS
        tracked === gKnownHomeMenuViews -> OpacityControl.HOME_MENU
        tracked === gKnownHomeSearchViews -> OpacityControl.HOME_SEARCH
        tracked === gKnownVideoInfoViews -> OpacityControl.VIDEO_INFO
        tracked === gKnownDanmakuViews -> OpacityControl.DANMAKU
        tracked === gKnownFullscreenWatchViews -> OpacityControl.FULLSCREEN_WATCH
        else -> null
    }
    if (control != null && applyOpacity(view, control)) return
    clearOpacity(view, control)
    val nativeVisibility = if (tracked === gKnownHomeTabViews) gSavedViewStates[view]?.visibility ?: view.visibility else View.VISIBLE
    val desired = if (tracked === gKnownHomeTabViews && nativeVisibility != View.VISIBLE) nativeVisibility else hiddenVisibility
    try {
        if (view.visibility != desired) {
            rememberViewState(view)
            setModuleVisibility(view, desired)
            view.requestLayout()
            (view.parent as? View)?.requestLayout()
            LogUtil.incr(counter)
        }
    } catch (_: Throwable) {}
}

internal fun Hooks.restoreOptionalViews(tracked: MutableMap<View, Boolean>) {
    val views = synchronized(tracked) { tracked.keys.toList().also { tracked.clear() } }
    for (view in views) restoreView(view)
}

internal fun Hooks.initializeHomeChannelSelection(channels: List<HomeChannel>) {
    if (gHomeChannelSelectionReady || channels.isEmpty()) return
    val prefs = gPrefs ?: return
    gHiddenHomeChannels = if (prefs.contains(HOME_CHANNEL_SHOWN_PREF)) {
        HomeChannelPolicy.migrateShown(channels,
            HomeChannelPolicy.decode(prefs.getString(HOME_CHANNEL_SHOWN_PREF, "").orEmpty()))
    } else HomeChannelPolicy.decode(prefs.getString(HOME_CHANNEL_KEYS_PREF, "").orEmpty())
    prefs.edit().putString(HOME_CHANNEL_BLOCKED_PREF, HomeChannelPolicy.encode(gHiddenHomeChannels)).apply()
    gHomeChannelSelectionReady = true
}

internal fun Hooks.syncHomeChannelRoot(view: View) {
    HomeChannelControls.apply(view)
    applyOptionalHide(view, gHomeTabsOn, gKnownHomeTabViews, "homeTopTabHide", View.INVISIBLE)
}

internal fun Hooks.scanTreeHomeCompact(view: View?) {
    if (view == null) return
    if (isHomeTopTab(view)) {
        syncHomeChannelRoot(view)
        return
    }
    if (isHomeMenuButton(view)) {
        applyOptionalHide(view, gHomeMenuOn, gKnownHomeMenuViews, "homeMenuHide")
        return
    }
    if (isHomeSearchButton(view)) {
        applyOptionalHide(view, gHomeSearchOn, gKnownHomeSearchViews, "homeSearchHide")
        return
    }
    if (isDanmakuEntrance(view)) {
        applyOptionalHide(view, gDanmakuOn, gKnownDanmakuViews, "danmakuHide")
        return
    }
    if (isFullscreenWatchControl(view)) {
        applyOptionalHide(view, gFullscreenWatchHideOn, gKnownFullscreenWatchViews, "fullscreenWatchHide")
        return
    }
    if (isVideoInfoBlock(view)) {
        applyOptionalHide(view, gVideoInfoOn, gKnownVideoInfoViews, "videoInfoHide")
        if (gVideoInfoOn) return
    }
    if (view is ViewGroup) {
        for (i in 0 until view.childCount) scanTreeHomeCompact(view.getChildAt(i))
    }
}
