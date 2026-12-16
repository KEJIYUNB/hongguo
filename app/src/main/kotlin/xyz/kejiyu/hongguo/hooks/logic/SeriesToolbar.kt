package xyz.kejiyu.hongguo.hooks

import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.isCnSeriesTitleContainer(view: View?): Boolean {
    if (!isCnPlayerLayout() || view !is FrameLayout || viewEntryName(view) != CnHost.TITLE ||
        viewEntryName(view.parent as? View) != "root_view") return false
    return (0 until view.childCount).any { index ->
        var type: Class<*>? = view.getChildAt(index).javaClass
        while (type != null && type != View::class.java) {
            if (type.name == "com.dragon.read.component.seriessdk.ui.titlebar.CommonTitleBar") return@any true
            type = type.superclass
        }
        false
    }
}

internal fun Hooks.seriesToolbarKind(v: View?): Int {
    if (v == null) return 0
    synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars[v] }?.let { return it }
    if (isCnSeriesTitleContainer(v)) return 1
    if (isOverseaEpisodeStrip(v)) return OVERSEA_EPISODE_STRIP
    if (isOversea74332() && v is ViewGroup && v.id <= 0 && inOverseaHomeFeed(v)) return 0
    if (isSeriesCornerSlot(v)) return SERIES_CORNER
    if (gNames.seriesToolbarProfile == "none" || v !is ViewGroup) return 0
    val isCurrentCn = gNames.seriesToolbarProfile == "cnSeries"
    if (isCurrentCn) {

        val cls = v.javaClass.name
        if (cls != "androidx.constraintlayout.widget.ConstraintLayout" &&
            cls != "android.widget.FrameLayout") return 0
    } else {
        if (v.javaClass.name != "androidx.constraintlayout.widget.ConstraintLayout") return 0
    }

    if (!isInsideCurrentActivityDecor(v)) return 0
    if (!isCurrentCn) { try { if (v.id > 0) return 0 } catch (_: Throwable) {} }
    if (v.paddingLeft != 0 || v.paddingTop != 0 || v.paddingRight != 0 || v.paddingBottom != 0) return 0
    try {
        val lp = v.layoutParams
        if (lp is ViewGroup.MarginLayoutParams &&
            (lp.leftMargin != 0 || lp.topMargin != 0 || lp.rightMargin != 0 || lp.bottomMargin != 0)) return 0
    } catch (_: Throwable) {}

    val density = try { v.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { 1f }
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return 0
    val widthDp = width / density
    val heightDp = height / density
    val parentWidth = ((v.parent as? View)?.width ?: 0).takeIf { it > 0 }
        ?: try { v.resources.displayMetrics.widthPixels } catch (_: Throwable) { width }
    val widthRatio = if (parentWidth > 0) width.toFloat() / parentWidth.toFloat() else 1f
    val totalInsetDp = if (parentWidth >= width) (parentWidth - width) / density else 0f

    when (gNames.seriesToolbarProfile) {
        "oversea73732" -> {
            val isTop = v.childCount == 9 && heightDp in 40f..48f &&
                (widthDp >= 400f || widthRatio >= 0.97f)
            if (isTop) return 1
            val isBottom = v.childCount == 3 && heightDp in 36f..44f &&
                (widthDp in 378f..408f || totalInsetDp in 24f..42f)
            if (isBottom) return 2
        }
        "cnSeries" -> {

            val screenH = try { v.resources.displayMetrics.heightPixels } catch (_: Throwable) { 0 }
            if (screenH <= 0) return 0
            if (height > screenH * 0.16f) return 0
            val loc = IntArray(2)
            try { v.getLocationOnScreen(loc) } catch (_: Throwable) { return 0 }

            val cheapTop = heightDp in 26f..54f &&
                (widthDp >= 300f || widthRatio >= 0.85f) &&
                loc[1] + height <= screenH * 0.25f && v.childCount in 2..6
            val cheapBottom = heightDp in 26f..54f &&
                (widthDp >= 280f || widthRatio >= 0.78f || totalInsetDp in 12f..80f) &&
                loc[1] + height >= screenH * 0.72f && v.childCount in 1..8
            val noId = try { v.id <= 0 } catch (_: Throwable) { true }
            val structuralBottom = noId &&
                v.javaClass.name == "androidx.constraintlayout.widget.ConstraintLayout" &&
                heightDp in 36f..44f &&
                (widthDp in 380f..410f || totalInsetDp in 20f..48f || widthRatio >= 0.90f) &&
                loc[1] + height >= screenH * 0.72f
            if (!cheapTop && !cheapBottom && !structuralBottom) return 0

            val texts = collectUiTexts(v, 4)

            if (cheapTop && texts.any { it == "倍速" || CN_EPISODE_TITLE_REGEX.containsMatchIn(it) }) {
                if (synchronized(gSeriesKindLoggedViews) { gSeriesKindLoggedViews.add(v) }) {
                    LogUtil.info("国版选集顶栏识别 | class=${v.javaClass.name} w=${"%.1f".format(widthDp)}dp h=${"%.1f".format(heightDp)}dp y=${loc[1]} children=${v.childCount}")
                }
                return 1
            }

            if (structuralBottom || (cheapBottom && texts.any {

                    it.contains("合集") || it.contains("选集") || it.contains("观看完整") ||
                        it.contains("观看全集") || Regex("更新至\\d+集").containsMatchIn(it)
                })) {
                if (synchronized(gSeriesKindLoggedViews) { gSeriesKindLoggedViews.add(v) }) {
                    LogUtil.info("国版选集底栏识别 | class=${v.javaClass.name} w=${"%.1f".format(widthDp)}dp h=${"%.1f".format(heightDp)}dp inset=${"%.1f".format(totalInsetDp)}dp children=${v.childCount}")
                }
                return 2
            }
            if (cheapBottom && synchronized(gSeriesKindLoggedViews) { gSeriesKindLoggedViews.add(v) }) {

                LogUtil.info("国版底栏候选未命中锚点(不隐藏) | class=${v.javaClass.simpleName} children=${v.childCount}")
            }
        }
    }
    return 0
}

internal fun Hooks.rememberSeriesToolbar(v: View?, kind: Int) {
    if (v == null || kind == 0) return
    synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars[v] = kind }
}

internal fun Hooks.resolveSeriesToolbarTarget(v: View, kind: Int): View {
    if (isCnSeriesTitleContainer(v) || synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars.containsKey(v) }) return v
    if (kind == OVERSEA_EPISODE_STRIP || kind == SERIES_CORNER || gNames.seriesToolbarProfile != "cnSeries" || kind == 0) return v
    val dm = try { v.resources.displayMetrics } catch (_: Throwable) { return v }
    val screenH = dm.heightPixels
    if (screenH <= 0) return v
    val density = dm.density.coerceAtLeast(0.1f)
    var cur: View = v
    var step = 0
    while (step++ < 3) {
        val p = cur.parent as? ViewGroup ?: break
        val cls = p.javaClass.name
        if (cls != "androidx.constraintlayout.widget.ConstraintLayout" &&
            cls != "android.widget.FrameLayout" && cls != "android.widget.LinearLayout") break
        if (p.childCount !in 1..4) break
        val ph = if (p.height > 0) p.height else p.measuredHeight
        val ch = if (cur.height > 0) cur.height else cur.measuredHeight
        if (ph <= 0 || ch <= 0 || ph.toFloat() > ch * 2.2f) break
        if (ph / density > 60f) break
        if (p.paddingLeft != 0 || p.paddingTop != 0 || p.paddingRight != 0 || p.paddingBottom != 0) break
        val ploc = IntArray(2)
        try { p.getLocationOnScreen(ploc) } catch (_: Throwable) { break }
        val inBand = if (kind == 2) (ploc[1] + ph >= screenH * 0.78f)
                     else (ploc[1] + ph <= screenH * 0.30f)
        if (!inBand) break
        cur = p
    }
    return cur
}

internal fun Hooks.knownSeriesToolbarSnapshot(): List<Pair<View, Int>> = synchronized(gKnownSeriesToolbars) {
    gKnownSeriesToolbars.entries.mapNotNull { (view, kind) ->
        if (view.windowToken != null || view.isAttachedToWindow) Pair(view, kind) else null
    }
}

internal fun Hooks.hideSeriesToolbarView(v: View?) {
    if (v == null || !gMasterOn || !gPlayerOn || (pauseRestoreActive())) return
    var kind = seriesToolbarKind(v)
    if (kind == 0) {

        val idHit = try { v.id > 0 && gPlayerToolbarIdSet.contains(v.id) } catch (_: Throwable) { false }
        val classHit = v.javaClass.name == "com.dragon.read.component.shortvideo.impl.catalogview.c"
        if (!idHit && !classHit) return
        kind = 2
    }
    val target = resolveSeriesToolbarTarget(v, kind)
    rememberSeriesToolbar(target, kind)
    if (applyOpacity(target, OpacityControl.PLAYER)) return
    clearOpacity(target, OpacityControl.PLAYER)
    try {
        if (target.visibility == View.VISIBLE) {
            rememberViewState(target)

            setModuleVisibility(target, if (kind == 1) View.INVISIBLE else View.GONE)
            LogUtil.incr(if (kind == 1) "seriesTopHide" else "seriesBottomHide")
        }
    } catch (_: Throwable) {}
}

internal fun Hooks.cnSeriesBottomReserveActive(): Boolean = isCnPlayerLayout() && gMasterOn && (gPlayerOn || gControlOn) &&
    !(pauseRestoreActive()) &&
    !opacityEnabled(if (gPlayerOn) OpacityControl.PLAYER else OpacityControl.BASIC) && !isCommentLayoutFrozen()

internal fun Hooks.preserveCnSeriesViewportOnPause(): Boolean = isCnPlayerLayout() && gMasterOn &&
    pauseRestoreActive() && (gPlayerOn || gControlOn) && !isCommentLayoutFrozen() &&
    !ControlOpacityStore.isEnabled(if (gPlayerOn) OpacityControl.PLAYER else OpacityControl.BASIC)

internal fun Hooks.syncCnSeriesBottomReserve(view: View?) {
    if (view !is ViewGroup || !CnSeriesBottomReserve.isRoot(view) || !isCnPlayerLayout() ||
        Looper.myLooper() != Looper.getMainLooper()) return
    internalViewMutation {
        CnSeriesBottomReserve.sync(view, cnSeriesBottomReserveActive(), ::syncCnSeriesBottomReserve,
            preserveViewport = preserveCnSeriesViewportOnPause())
    }
}

internal fun Hooks.scanTreePlayer(v: View?) {
    if (v == null || !gMasterOn || !gPlayerOn || (pauseRestoreActive())) return
    if (isWatchBottomReserveView(v)) { collapseWatchBottomReserve(v); return }
    if (isWatchPlayerNode(v) && !inOverseaHomeFeed(v) && !inCnHomeFeed(v) && isImmersivePlayerHost(v) && !isCommentLayoutFrozen()) {
        reclaimWatchPlayerBottomMargin(v)
        unlockWatchPlayerRatio(v)
        unlockWatchGuidelines(v)
    }
    if (seriesToolbarKind(v) != 0) { hideSeriesToolbarView(v); return }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreePlayer(v.getChildAt(i))
    syncCnSeriesBottomReserve(v)
}

internal fun Hooks.scanTreePlayerRestore(v: View?) {
    if (v == null) return
    if (v is ViewGroup && CnSeriesBottomReserve.isRoot(v) && !cnSeriesBottomReserveActive()) {
        if (preserveCnSeriesViewportOnPause()) syncCnSeriesBottomReserve(v)
        else internalViewMutation { CnSeriesBottomReserve.restore(v) }
    }
    val knownKind = synchronized(gKnownSeriesToolbars) { gKnownSeriesToolbars[v] ?: 0 }
    val kind = if (knownKind != 0) knownKind else seriesToolbarKind(v)
    if (kind != 0) {
        val target = resolveSeriesToolbarTarget(v, kind)
        rememberSeriesToolbar(target, kind)
        restoreView(target)
        return
    }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreePlayerRestore(v.getChildAt(i))
    syncCnSeriesBottomReserve(v)
}
