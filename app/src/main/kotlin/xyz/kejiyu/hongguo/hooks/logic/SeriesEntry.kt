package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.inOverseaHomeFeed(v: View?): Boolean = isOversea74332() &&
    generateSequence(v) { it.parent as? View }.any { it.javaClass.name.endsWith(".SingleViewPager2Container") }

internal fun Hooks.isOverseaHomeCatalog(v: View?): Boolean = v is FrameLayout && viewEntryName(v) == "bottom_relate_series_container" &&
    viewEntryName(v.parent as? View) == "series_controller_content_new" && inOverseaHomeFeed(v)

internal fun Hooks.isHomeFullSeriesEntry(v: View?): Boolean {
    if (isOversea74332()) return false
    if (isCnLegacy63599() && v is TextView) {
        val text = try { v.text?.toString()?.replace(" ", "").orEmpty() } catch (_: Throwable) { "" }
        if (text == "观看全集" || text == "看全集" || text.contains("观看完整短剧") || text.contains("完整剧集")) {
            synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews[v] = true }
            return true
        }
    }
    if (isCnLegacy63599() && v is ViewGroup && v.height > 0) {
        val density = try { v.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { 1f }
        val heightDp = v.height / density
        if (heightDp in 28f..88f && v.childCount in 1..5 &&
            (v.isClickable || (0 until v.childCount).any { v.getChildAt(it).isClickable || v.getChildAt(it).hasOnClickListeners() })) {
            val text = collectUiTexts(v, 2).joinToString("").replace(" ", "")
            if (text.contains("观看完整短剧") || text.contains("观看全集") || text.contains("看全集") ||
                text.contains("完整剧集") || (text.contains("完整") && Regex("全\\d+集").containsMatchIn(text))) {
                synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews[v] = true }
                return true
            }
        }
    }
    if (gPkg !in setOf(TargetNames.CN_PACKAGE, TargetNames.OVERSEA_PACKAGE) ||
        v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
    synchronized(gKnownFullSeriesEntryViews) {
        if (gKnownFullSeriesEntryViews.containsKey(v)) return true
    }
    if (v.javaClass.name != "android.widget.FrameLayout") return isHomeFullSeriesEntryRelaxed(v)
    if (viewEntryName(v) != "root_layout") return isHomeFullSeriesEntryRelaxed(v)

    val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
    val density = dm.density.coerceAtLeast(0.1f)
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return false
    val hDp = height / density
    if (hDp !in 41f..47.5f) return false
    if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.94f) return false

    val loc = IntArray(2)
    try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }

    if (loc[1] < dm.heightPixels * 0.68f) return false

    val texts = collectUiTexts(v, 5)
    val matchedByText = texts.any { raw ->
        val text = raw.replace(" ", "")
        val lower = text.lowercase()
        text.contains("观看完整漫剧") || text.contains("观看完整短剧") ||
            text.contains("观看全集") || text.contains("看全集") || text.contains("完整剧集") ||
            lower.contains("watchall") || lower.contains("allepisodes") || lower.contains("fullseries") ||
            (text.contains("观看") && Regex("全\\d+集").containsMatchIn(text))
    }
    val matched = matchedByText || gPkg == TargetNames.OVERSEA_PACKAGE
    if (!matched) return false

    synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews[v] = true }
    LogUtil.info("home full-series entry recognized: root_layout, h=${"%.1f".format(hDp)}dp")
    return true
}

internal fun Hooks.isHomeFullSeriesEntryRelaxed(v: View?): Boolean {
    if (v !is ViewGroup) return false
    val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
    val density = dm.density.coerceAtLeast(0.1f)
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return false
    val hDp = height / density
    if (hDp !in 38f..56f) return false
    if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.90f) return false
    val loc = IntArray(2)
    try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
    if (loc[1] < dm.heightPixels * 0.60f) return false

    val matchedByText = collectUiTexts(v, 5).any { raw ->
        val text = raw.replace(" ", "")
        text.contains("观看完整漫剧") || text.contains("观看完整短剧") ||
            text.contains("观看全集") || text.contains("看全集") || text.contains("完整剧集") ||
            (text.contains("观看") && Regex("全\\d+集").containsMatchIn(text))
    }
    if (!matchedByText) return false

    synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews[v] = true }
    LogUtil.info("home full-series entry recognized: relaxed, h=${"%.1f".format(hDp)}dp y=${loc[1]} cls=${v.javaClass.name}")
    return true
}

internal fun Hooks.isKnownFullSeriesEntry(v: View?): Boolean = if (v == null) false else
    synchronized(gKnownFullSeriesEntryViews) { gKnownFullSeriesEntryViews.containsKey(v) }

internal fun Hooks.isFeedSeriesEntryBar(v: View?): Boolean {
    if (isOversea74332()) return gPlayerOn && isOverseaHomeCatalog(v)
    if (isCnPlayerLayout() && v is FrameLayout && viewEntryName(v) == "bottom_relate_series_container" &&
        viewEntryName(v.parent as? View) == CnHost.CONTROLS && inCnHomeFeed(v)) return gPlayerOn
    if (!gPlayerOn || v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
    synchronized(gKnownFeedSeriesEntryViews) {
        if (gKnownFeedSeriesEntryViews.containsKey(v)) return true
    }
    if (v.javaClass.name != "android.widget.FrameLayout") return isFeedSeriesEntryBarRelaxed(v)
    if (viewEntryName(v) != "root_layout") return isFeedSeriesEntryBarRelaxed(v)
    val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
    val density = dm.density.coerceAtLeast(0.1f)
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return false
    val hDp = height / density
    if (hDp !in 41f..47.5f) return false
    if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.94f) return false
    try {
        val lp = v.layoutParams
        if (lp is ViewGroup.MarginLayoutParams && lp.bottomMargin != 0) return false
    } catch (_: Throwable) {}
    val loc = IntArray(2)
    try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
    if (loc[1] < dm.heightPixels * 0.68f) return false
    val hit = collectUiTexts(v, 5).any { raw ->
        val t = raw.replace(" ", "")
        t.contains("漫剧") && Regex("全\\d+集").containsMatchIn(t)
    }
    if (!hit) return false
    synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews[v] = true }
    LogUtil.info("首页追剧入口条识别(选集相关) | h=${"%.1f".format(hDp)}dp y=${loc[1]}")
    return true
}

internal fun Hooks.isFeedSeriesEntryBarRelaxed(v: View?): Boolean {
    if (v !is ViewGroup) return false
    val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return false }
    val density = dm.density.coerceAtLeast(0.1f)
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return false
    val hDp = height / density
    if (hDp !in 38f..56f) return false
    if (width.toFloat() / dm.widthPixels.coerceAtLeast(1).toFloat() < 0.90f) return false
    try {
        val lp = v.layoutParams
        if (lp is ViewGroup.MarginLayoutParams && lp.bottomMargin >= density * 20f) return false
    } catch (_: Throwable) {}
    val loc = IntArray(2)
    try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return false }
    if (loc[1] < dm.heightPixels * 0.60f) return false
    val hit = collectUiTexts(v, 5).any { raw ->
        val t = raw.replace(" ", "")
        t.contains("漫剧") && Regex("全\\d+集").containsMatchIn(t)
    }
    if (!hit) return false
    synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews[v] = true }
    LogUtil.info("首页追剧入口条识别(选集相关-放宽) | h=${"%.1f".format(hDp)}dp y=${loc[1]} cls=${v.javaClass.name}")
    return true
}

internal fun Hooks.collapseFeedSeriesEntryBar(v: View?) {
    if (v == null || !gMasterOn || !(gPlayerOn || gControlOn)) return
    try {
        synchronized(gKnownFeedSeriesEntryViews) { gKnownFeedSeriesEntryViews[v] = true }
        if (applyOpacity(v, OpacityControl.PLAYER)) return
        clearOpacity(v, OpacityControl.PLAYER)
        if (v.visibility != View.GONE) {
            rememberViewState(v)
            setModuleVisibility(v, View.GONE)
            resetSeriesEntryLift(v)
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
            LogUtil.info("首页追剧入口条已折叠 | h=${v.height}px")
        }
        LogUtil.incr("feedSeriesEntryCollapse")
    } catch (e: Throwable) {
        LogUtil.warn("collapse feed series entry failed: $e")
    }
}

internal fun Hooks.liftSeriesEntryAboveTabSlot(v: View?) {
    if (v == null || !gMasterOn || !gControlOn) return
    val liftPx = if (gOriginalMainBottomHeightPx > 0) gOriginalMainBottomHeightPx else gOriginalKpvBottomMarginPx
    if (liftPx <= 0) return
    try {
        val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.bottomMargin != liftPx) {
            lp.bottomMargin = liftPx
            v.layoutParams = lp
            v.requestLayout()
            LogUtil.info("追剧入口条垫位 | bottomMargin=${liftPx}px")
        }
    } catch (_: Throwable) {}
}

internal fun Hooks.ensureSeriesEntryBarPlacement(v: View?) {
    if (v == null || inCnHomeFeed(v)) return
    applySeriesEntryPlacementCheck(v)
    try {
        v.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(
                view: View?, l: Int, t: Int, r: Int, b: Int,
                ol: Int, ot: Int, orr: Int, ob: Int
            ) {
                val target = view ?: return
                if (!pauseRestoreActive()) {
                    target.removeOnLayoutChangeListener(this)
                    return
                }
                if (target.visibility != View.VISIBLE) return
                applySeriesEntryPlacementCheck(target)
            }
        })
    } catch (_: Throwable) {}
}

internal fun Hooks.applySeriesEntryPlacementCheck(v: View?) {
    if (v == null) return
    try {
        if (v.visibility != View.VISIBLE || !gVideoPaused) return
        val dm = v.resources.displayMetrics
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        val flush = loc[1] + v.height >= dm.heightPixels - v.height / 2
        if (flush) liftSeriesEntryAboveTabSlot(v)
    } catch (_: Throwable) {}
}

internal fun Hooks.resetSeriesEntryLift(v: View?) {
    if (v == null || isOversea74332() || inCnHomeFeed(v)) return
    try {
        val lp = v.layoutParams as? ViewGroup.MarginLayoutParams ?: return
        if (lp.bottomMargin != 0) {
            lp.bottomMargin = 0
            v.layoutParams = lp
        }
    } catch (_: Throwable) {}
}
