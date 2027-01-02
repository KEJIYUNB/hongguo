package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.isInsideHomeHeader(view: View?): Boolean {
    if (isCnLegacy63599() && isCnLegacyHomeHeader(view)) return true
    var node = view
    var depth = 0
    while (node != null && depth++ < 10) {
        val entryName = viewEntryName(node)
        if (entryName in setOf("j2_", "j2a")) return true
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

internal fun Hooks.isCnPlayerLayout(): Boolean = isCnProfile() && gNames.hostUiFamily != "native_views"


internal fun Hooks.isCnLegacy63599(): Boolean { return gPkg == TargetNames.CN_PACKAGE && gTargetVersionCode == 63599L }

private fun Hooks.isCnLegacyHomeHeader(view: View?): Boolean {
    val legacyHomeHeaderIds = setOf("ha", "im", "b6e", "a__", "e49")
    var node = view
    var depth = 0
    while (node != null && depth++ < 10) {
        val name = node.javaClass.name
        if (viewEntryName(node) in legacyHomeHeaderIds ||
            name == "androidx.appcompat.widget.Toolbar" || name.endsWith(".Toolbar") ||
            name == "com.google.android.material.appbar.AppBarLayout" || name.endsWith(".AppBarLayout")) return true
        node = node.parent as? View
    }
    return false
}

internal fun Hooks.isCnHomeHeightRequest(): Boolean = isCnPlayerLayout() && Thread.currentThread().stackTrace.any {
    it.className == "com.dragon.read.component.biz.impl.bookmall.zc" &&
        (it.methodName == "Bb" || it.methodName == "pb" && CnHost.supportsFeedViewport(gTargetVersionCode) ||
            it.methodName == "wb" && gTargetVersionCode == CnHost.CODE)
}

private fun Hooks.isCnFeedHeaderChild(view: View?, id: String): Boolean {
    if (!isCnPlayerLayout() || view == null) return false
    val parent = view.parent as? ViewGroup ?: return false
    if (parent.childCount !in 2..8 || parent.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout" ||
        parent.parent !is FrameLayout) return false
    val expected = when (id) {
        "i6a" -> "com.dragon.read.widget.tab.SlidingTabLayout"
        "ew1" -> "com.dragon.read.base.basescale.ScaleImageView"
        "i0d" -> FrameLayout::class.java.name
        else -> return false
    }
    if (view.javaClass.name != expected) return false
    val tabs = (0 until parent.childCount).map { parent.getChildAt(it) }
        .count { it.javaClass.name == "com.dragon.read.widget.tab.SlidingTabLayout" }
    if (tabs != 1) return false
    val header = parent.parent as View
    val outer = header.parent as? ViewGroup ?: return false
    if ((0 until outer.childCount).none { outer.getChildAt(it).javaClass.name.endsWith(".CustomScrollViewPager") }) return false
    if (viewEntryName(view) == id && viewEntryName(parent) == "ja1" && viewEntryName(header) == CnHost.HEADER) return true
    fun candidate(node: View): Boolean {
        if (node.javaClass.name != expected) return false
        if (id != "i0d") return true
        val frame = node as? FrameLayout ?: return false
        return (0 until frame.childCount).any {
            frame.getChildAt(it).javaClass.name == "com.dragon.read.base.basescale.ScaleLayout"
        } && (0 until frame.childCount).any { index ->
            val icon = frame.getChildAt(index) as? FrameLayout ?: return@any false
            (0 until icon.childCount).any { icon.getChildAt(it).javaClass.name == "com.facebook.drawee.view.SimpleDraweeView" }
        }
    }
    return candidate(view) && (0 until parent.childCount).count { candidate(parent.getChildAt(it)) } == 1
}

private fun Hooks.isCnHomeSearchBar(view: View?): Boolean {
    if (!isCnPlayerLayout() || view !is ViewGroup || view.javaClass.name != "androidx.appcompat.widget.StretchLeftLayout") return false
    val header = view.parent as? FrameLayout ?: return false
    val outer = header.parent as? ViewGroup ?: return false
    return containsViewClass(view, "com.dragon.read.component.biz.impl.bookmall.search.SearchWordDisplayView", 2) &&
        (0 until header.childCount).any { child ->
            val actions = header.getChildAt(child) as? ViewGroup ?: return@any false
            (0 until actions.childCount).any { actions.getChildAt(it).javaClass.name == "com.dragon.read.widget.tab.SlidingTabLayout" }
        } && (0 until outer.childCount).any { outer.getChildAt(it).javaClass.name.endsWith(".CustomScrollViewPager") }
}

internal fun Hooks.isHomeTopTab(view: View?): Boolean {
    if (view == null) return false
    if (isCnLegacy63599()) {
        val name = view.javaClass.name
        return (name == "com.dragon.read.widget.tab.SlidingTabLayout" ||
            name == "com.dragon.read.polaris.widget.MultiPolarisSlideTabLayout") && isCnLegacyHomeHeader(view)
    }
    if (isCnProfile()) {
        return (viewEntryName(view) == "hzl" && isInsideHomeHeader(view)) ||
            (isCnFeedHeaderChild(view, "i6a") && view.javaClass.name.endsWith(".SlidingTabLayout"))
    }
    return isOverseaHomeTopTab(view)
}

internal fun Hooks.isHomeMenuButton(view: View?): Boolean {
    if (isOversea74332()) return isOverseaHeaderAction(view, "iv_drawer")
    if (isCnLegacy63599()) return false
    return (isCnProfile() && viewEntryName(view) == "eqi" && isInsideHomeHeader(view)) ||
        isCnFeedHeaderChild(view, "ew1")
}

internal fun Hooks.isHomeSearchButton(view: View?): Boolean {
    if (isCnLegacy63599()) {
        if (view == null) return false
        val id = viewEntryName(view)
        return id == "ezr" || id == "exq" || view.javaClass.name.endsWith(".SearchWordDisplayView")
    }
    if (isCnProfile()) {
        val idName = viewEntryName(view)
        return ((idName == "htf" || idName == "hpb") && isInsideHomeHeader(view)) ||
            isCnFeedHeaderChild(view, "i0d") || isCnHomeSearchBar(view)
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
    if (gNames.hostUiFamily == "native_views" && view.javaClass.name == gNames.videoInfoHeaderClass) {
        if (isVideoEventView(view)) return true
        var node: View? = view
        var depth = 0
        while (node != null && depth < 24) {
            if (gUiVideoRoots.containsKey(node) ||
                node.javaClass.name.endsWith(".ExpandSeekBarDragFrameLayout")) return true
            node = node.parent as? View
            depth++
        }
    }
    if (view is FrameLayout && viewEntryName(view) == "acu" && viewEntryName(view.parent as? View) == CnHost.CONTROLS &&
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
    val restoreOnPause = pauseRestoreActive()
    if (!gMasterOn || !enabled || restoreOnPause) {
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
    if (gMasterOn) StartupDestinationStore.ensureChannelVisible()
}

internal fun Hooks.syncHomeChannelRoot(view: View) {
    HomeChannelControls.apply(view)
    applyOptionalHide(view, gHomeTabsOn, gKnownHomeTabViews, "homeTopTabHide", View.INVISIBLE)
    applyHomeHeaderUi(view)
}

internal fun Hooks.applyHomeHeaderUi(tab: View) {
    if (!gMasterOn || gUiApplying.get() == true || android.os.Looper.myLooper() != android.os.Looper.getMainLooper()) return
    if (!tab.isAttachedToWindow || !isInsideCurrentActivityDecor(tab)) return
    var node: View = tab
    var depth = 0
    while (depth++ < 6) {
        val parent = node.parent as? View ?: break
        node = parent
        if (viewEntryName(node) in setOf("ja2", "j2_", "j2a", "top_header_container")) break
    }
    applyUiSubtree(node)
    if (VideoBackgroundStore.enabled) gCurrentActivity?.window?.decorView?.let { VideoBackground.refresh(it) }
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
    if (isCnLegacy63599() && view is TextView &&
        try { view.text?.toString()?.trim() } catch (_: Throwable) { "" } == "全屏观看") {
        var target: View = view
        val parent = view.parent as? ViewGroup
        if (parent != null && parent.childCount in 1..3 &&
            (parent.isClickable || parent.hasOnClickListeners())) target = parent
        applyOptionalHide(target, gFullscreenWatchHideOn, gKnownFullscreenWatchViews, "fullscreenWatchHide")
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
