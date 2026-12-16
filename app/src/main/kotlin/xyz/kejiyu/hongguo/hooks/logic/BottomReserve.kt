package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.rememberNativePagerLayout(view: View) {
    val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: return
    synchronized(gNativePagerLayouts) {
        if (!gNativePagerLayouts.containsKey(view)) gNativePagerLayouts[view] = lp.height to lp.bottomMargin
    }
}

internal fun Hooks.restoreNativePagerLayouts() {
    val entries = synchronized(gNativePagerLayouts) {
        gNativePagerLayouts.entries.map { it.key to it.value }.also { gNativePagerLayouts.clear() }
    }
    for ((view, state) in entries) {
        val lp = view.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
        lp.height = state.first
        lp.bottomMargin = state.second
        view.layoutParams = lp
        view.requestLayout()
    }
}

internal fun Hooks.restoreFoldedBottomReserve() {
    if (isOversea74332()) return
    if (gOriginalKpvBottomMarginPx <= 0) return
    val restoreMargin = if (gOriginalMainBottomHeightPx > 0 &&
        gOriginalKpvBottomMarginPx < gOriginalMainBottomHeightPx) {
        gOriginalKpvBottomMarginPx + gOriginalMainBottomHeightPx
    } else {
        gOriginalKpvBottomMarginPx
    }
    if (restoreMargin <= 0) return
    val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null } ?: return
    var n = 0
    fun walk(v: View?) {
        if (v == null || isCnHomePager(v)) return
        val hit = try {
            (gPkg == TargetNames.CN_PACKAGE && viewEntryName(v) == CnHost.PAGER) || v.javaClass.name.contains("SingleViewPager2Container")
        } catch (_: Throwable) { false }
        if (hit) {
            try {
                val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null) {
                    val parent = v.parent as? View
                    val parentHeight = parent?.height ?: 0
                    val desiredHeight = if (parentHeight > 0) {
                        (parentHeight - lp.topMargin - restoreMargin).coerceAtLeast(1)
                    } else 0
                    rememberNativePagerLayout(v)
                    val heightChanged = desiredHeight > 0 && lp.height != desiredHeight
                    val marginChanged = lp.bottomMargin != restoreMargin
                    if (marginChanged) lp.bottomMargin = restoreMargin
                    if (heightChanged) lp.height = desiredHeight
                    if (marginChanged || heightChanged) {
                        v.layoutParams = lp
                        v.requestLayout()
                        parent?.requestLayout()
                        n++
                    }
                }
            } catch (_: Throwable) {}
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }
    walk(decor)
    if (n > 0) LogUtil.info("暂停恢复原生视频底部预留 | kpv margin=${restoreMargin}px x$n")
}

internal fun Hooks.refoldBottomReserve() {
    if (isOversea74332()) return
    if (gOriginalKpvBottomMarginPx <= 0) return
    val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null } ?: return
    var n = 0
    fun walk(v: View?) {
        if (v == null || isCnHomePager(v)) return
        val hit = try {
            (gPkg == TargetNames.CN_PACKAGE && viewEntryName(v) == CnHost.PAGER) || v.javaClass.name.contains("SingleViewPager2Container")
        } catch (_: Throwable) { false }
        if (hit) {
            try {
                val lp = v.layoutParams as? ViewGroup.MarginLayoutParams
                if (lp != null) {
                    val parent = v.parent as? View
                    val parentHeight = parent?.height ?: 0
                    val desiredHeight = if (parentHeight > 0) {
                        (parentHeight - lp.topMargin).coerceAtLeast(1)
                    } else 0
                    rememberNativePagerLayout(v)
                    val marginChanged = lp.bottomMargin != 0
                    val heightChanged = desiredHeight > 0 && lp.height != desiredHeight
                    if (marginChanged) lp.bottomMargin = 0
                    if (heightChanged) lp.height = desiredHeight
                    if (marginChanged || heightChanged) {
                        v.layoutParams = lp
                        v.requestLayout()
                        parent?.requestLayout()
                        n++
                    }
                }
            } catch (_: Throwable) {}
        }
        if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
    }
    walk(decor)
    if (n > 0) LogUtil.info("恢复播放折回底部预留 | x$n")
}

internal fun Hooks.scanTreeFeedSeriesEntryBar(v: View?) {

    if (v == null || !gMasterOn || !gPlayerOn || (pauseRestoreActive())) return
    if (isFeedSeriesEntryBar(v)) { collapseFeedSeriesEntryBar(v); return }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeFeedSeriesEntryBar(v.getChildAt(i))
}

internal fun Hooks.restoreFeedSeriesEntryBars(lift: Boolean = false) {
    val views = synchronized(gKnownFeedSeriesEntryViews) {
        gKnownFeedSeriesEntryViews.keys.toList().also { gKnownFeedSeriesEntryViews.clear() }
    }
    for (v in views) {

        if (!isOversea74332()) { if (lift) ensureSeriesEntryBarPlacement(v) else resetSeriesEntryLift(v) }
        restoreView(v)
    }
    if (views.isNotEmpty()) LogUtil.info("restore feed series entry bars: ${views.size} lift=$lift")
}

internal fun Hooks.isKnownSeriesBarAny(v: View?): Boolean = if (v == null) false else
    synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews.containsKey(v) } ||
    synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews.containsKey(v) }

internal fun Hooks.rehideKnownSeriesBars() {
    if (isOversea74332() || !CatalogVisibilityPolicy.hideEntry(gMasterOn, gPlayerOn,
            pauseRestoreActive())) return
    val bars = mutableListOf<View>()
    synchronized(gKnownFeedSeriesEntryViews) { bars.addAll(gKnownFeedSeriesEntryViews.keys) }
    synchronized(gKnownFullSeriesEntryViews) { bars.addAll(gKnownFullSeriesEntryViews.keys) }
    var n = 0
    for (v in bars) {
        if (!gPlayerOn && inCnHomeFeed(v)) continue
        try {
            if (applyOpacity(v, OpacityControl.PLAYER)) continue
            clearOpacity(v, OpacityControl.PLAYER)
            if (v.visibility != View.GONE) {
                rememberViewState(v, View.VISIBLE)
                setModuleVisibility(v, View.GONE)
                resetSeriesEntryLift(v)
                n++
            }
        } catch (_: Throwable) {}
    }
    if (n > 0) LogUtil.info("恢复播放：系列入口条立即折回 x$n")
}

internal fun Hooks.restoreKnownSeriesBarsForPause() {
    val bars = mutableListOf<View>()
    synchronized(gKnownFeedSeriesEntryViews) { bars.addAll(gKnownFeedSeriesEntryViews.keys) }
    synchronized(gKnownFullSeriesEntryViews) { bars.addAll(gKnownFullSeriesEntryViews.keys) }
    for (v in bars) {
        resetSeriesEntryLift(v)
        restoreView(v)
    }
    if (bars.isNotEmpty()) LogUtil.info("暂停还原系列入口条 x${bars.size}")
}

internal fun Hooks.dumpSeriesEntryAncestry() {
    try {
        val decor = gCurrentActivity?.window?.decorView ?: return
        val dm = try { decor.resources.displayMetrics } catch (_: Throwable) { return }
        var target: View? = null
        fun walk(v: View?) {
            if (v == null || target != null) return
            val w = if (v.width > 0) v.width else v.measuredWidth
            val h = if (v.height > 0) v.height else v.measuredHeight
            if (w > 0 && h > 0) {
                val density = dm.density.coerceAtLeast(0.1f)
                val hDp = h / density
                val loc = IntArray(2)
                try { v.getLocationOnScreen(loc) } catch (_: Throwable) {}
                if (hDp in 30f..60f && w.toFloat() / dm.widthPixels.coerceAtLeast(1) >= 0.9f &&
                    loc[1] + h >= dm.heightPixels * 0.85f) { target = v; return }
            }
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(decor)
        val bar = target
        if (bar == null) { LogUtil.info("入口条dump: 暂停页未找到贴底全宽条(30-60dp)"); return }
        LogUtil.info("════ 入口条祖先链 dump 开始 ════")
        var node: View? = bar
        var depth = 0
        while (node != null && depth < 24) {
            val v = node
            val idName = try { viewEntryName(v) } catch (_: Throwable) { "?" }
            val loc = IntArray(2)
            try { v.getLocationOnScreen(loc) } catch (_: Throwable) {}
            val lpDesc = try {
                val lp = v.layoutParams
                when {
                    lp == null -> "lp=null"
                    lp is ViewGroup.MarginLayoutParams -> {
                        val base = "lp=${lp.javaClass.simpleName} mL=${lp.leftMargin} mT=${lp.topMargin} mR=${lp.rightMargin} mB=${lp.bottomMargin}"
                        if (lp is android.widget.FrameLayout.LayoutParams) "$base grav=${lp.gravity}" else base
                    }
                    else -> "lp=${lp.javaClass.name}"
                }
            } catch (_: Throwable) { "lp=?" }
            LogUtil.info("[d$depth] ${v.javaClass.name} id=$idName ${v.width}x${v.height} y=${loc[1]} vis=${v.visibility} $lpDesc")
            node = v.parent as? View
            depth++
        }
        val barTexts = try { collectUiTexts(bar, 4) } catch (_: Throwable) { emptyList<String>() }
        LogUtil.info("bar texts=$barTexts pad=${bar.paddingLeft},${bar.paddingTop},${bar.paddingRight},${bar.paddingBottom}")
        LogUtil.info("════ 入口条祖先链 dump 结束 ════")
    } catch (t: Throwable) {
        LogUtil.warn("dump ancestry failed: $t")
    }
}

internal fun Hooks.isHomeBottomBackdropMarker(v: View?): Boolean {
    if (gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE) ||
        v == null || !isInsideCurrentActivityDecor(v)) return false
    val markerName = viewEntryName(v)
    val markerMatched = markerName == if (gPkg == TargetNames.CN_PACKAGE) "arv" else "bottom_tab_mask"
    if (!markerMatched) return false
    val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
    val density = dm.density.coerceAtLeast(0.1f)
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return false
    val hDp = height / density
    if (hDp !in 50f..61f) return false
    if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.94f) return false
    val loc = IntArray(2)
    try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
    return loc[1] + height >= dm.heightPixels * 0.94f
}
