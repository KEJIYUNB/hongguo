package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.unlockWatchGuidelines(v: View?) {
    if (v == null || !gMasterOn || !gPlayerOn || (pauseRestoreActive())) return
    if (isCommentLayoutFrozen()) return
    if (!isWatchPlayerNode(v)) return
    var root = v.parent as? View
    var hops = 0
    while (root != null && hops++ < 10) {
        if (root.javaClass.name == "androidx.constraintlayout.widget.ConstraintLayout") break
        root = root.parent as? View
    }
    if (root !is ViewGroup) return
    for (i in 0 until root.childCount) {
        val c = root.getChildAt(i)
        if (c.javaClass.name != "androidx.constraintlayout.widget.Guideline") continue
        try {
            val glp = c.layoutParams
            val orient = try { glp.javaClass.getField("orient").getInt(glp) } catch (_: Throwable) {
                try { glp.javaClass.getField("mOrientation").getInt(glp) } catch (_: Throwable) { 0 }
            }
            if (orient != 0) continue
            val pct = try { glp.javaClass.getField("guidelinePercent").getFloat(glp) } catch (_: Throwable) { 1f }
            if (pct < 0.98f) {
                glp.javaClass.getField("guidelinePercent").setFloat(glp, 1f)
                c.layoutParams = glp
                c.requestLayout()
                LogUtil.info("联播页 docker 横向 Guideline 已推满 | id=${viewEntryName(c)} | ${"%.2f".format(pct)} -> 1.0")
                LogUtil.incr("watchGuidelineUnlock")
            }
        } catch (_: Throwable) {}
    }
}

internal fun Hooks.dumpWatchPlayerChain(v: View) {
    if (!synchronized(gPlayerChainDumped) { gPlayerChainDumped.add(v) }) return
    try {
        val sb = StringBuilder("联播页播放器祖先链 | self=").append(v.javaClass.name)
        var node = v.parent as? View
        var hops = 0
        while (node != null && hops < 10) {
            val lp = node.layoutParams
            val lpCls = lp?.javaClass?.name ?: "null"
            var ratio = ""
            if (lpCls == "androidx.constraintlayout.widget.ConstraintLayout.LayoutParams") {
                ratio = try { lp.javaClass.getField("dimensionRatio").get(lp) as? String ?: "" } catch (_: Throwable) { "?" }
            }
            sb.append("\n  [").append(hops).append("] ").append(node.javaClass.name)
                .append(" id=").append(viewEntryName(node))
                .append(" ").append(node.width).append("x").append(node.height)
                .append(" lp=").append(lpCls.substringAfterLast('.'))
                .append(" mB=").append((lp as? ViewGroup.MarginLayoutParams)?.bottomMargin ?: 0)
                .append(" padB=").append(node.paddingBottom)
                .append(" ratio=").append(ratio)
            node = node.parent as? View
            hops++
        }
        LogUtil.info(sb.toString())
    } catch (_: Throwable) {}
}

// 沉浸式播放宿主判定：只有联播页这类沉浸式播放页才允许把播放器容器拉满高。

// 拉满后 16:9 画面在超高容器里居中悬空，容器上半段变成大片空白，故跳过。
// 阈值取屏高 4%（≈111px@2784）：状态栏底（≈95px）以内视为沉浸，顶栏（208px）排除。
internal fun Hooks.isImmersivePlayerHost(v: View?): Boolean {
    if (v == null) return false
    try {
        // 未布局时 top 不可信（可能为 0），保守跳过，等下一轮周期扫描（500ms）再判
        if (v.width <= 0 && v.measuredWidth <= 0) return false
        val dm = v.resources.displayMetrics
        val loc = IntArray(2)
        v.getLocationOnScreen(loc)
        val limit = (dm.heightPixels * 0.04f).toInt()
        val top = loc[1]
        if (top in 0..limit) return true
        val actName = try { gCurrentActivity?.javaClass?.name ?: "?" } catch (_: Throwable) { "?" }
        LogUtil.info("联播页满高跳过 | 播放器顶距=${top}px > 阈值=${limit}px | cls=${v.javaClass.name} id=${viewEntryName(v)} | act=$actName")
        LogUtil.incr("watchPlayerRatioSkipNonImmersive")
        return false
    } catch (_: Throwable) {
        return false
    }
}
internal fun Hooks.isCommentLayoutFrozen(): Boolean {
    if (gCommentDialogShowing) return true
    return android.os.SystemClock.uptimeMillis() < gCommentLayoutFreezeUntil
}

internal fun Hooks.markCommentDialogActive(active: Boolean) {
    gCommentDialogShowing = active
    if (active) {
        gCommentDialogClosedAt = 0L
        gCommentLayoutFreezeUntil = Long.MAX_VALUE
        gResidualTapPauseMuteUntil = maxOf(
            gResidualTapPauseMuteUntil,
            android.os.SystemClock.uptimeMillis() + 1600L,
        )
        restoreWatchPlayerForComment()
        LogUtil.info("评论弹层布局冻结：已恢复联播页播放器比例")
    } else {
        val now = android.os.SystemClock.uptimeMillis()
        gLastManualTapAt = 0L
        gLastManualTapX = 0f
        gLastManualTapY = 0f
        gRightControlGesture = false
        gCommentDialogClosedAt = now
        gCommentLayoutFreezeUntil = now + 480L
        gResidualTapPauseMuteUntil = maxOf(gResidualTapPauseMuteUntil, now + 700L)
        LogUtil.info("评论弹层关闭：延迟恢复满高")
    }
}

internal fun Hooks.restoreWatchPlayerForComment() {
    internalViewMutation { CnSeriesBottomReserve.restore() }
    val ratios = synchronized(gWatchPlayerRatioReserves) {
        gWatchPlayerRatioReserves.entries.map { it.key to it.value }
    }
    for ((node, ratio) in ratios) {
        try {
            val lp = node.layoutParams ?: continue
            try { lp.javaClass.getField("dimensionRatio").set(lp, ratio) } catch (_: Throwable) {}
            synchronized(gWatchPlayerHeightReserves) {
                gWatchPlayerHeightReserves[node]?.let { lp.height = it }
            }
            synchronized(gWatchPlayerBottomToBottomReserves) {
                gWatchPlayerBottomToBottomReserves[node]?.let { value ->
                    try { lp.javaClass.getField("bottomToBottom").setInt(lp, value) } catch (_: Throwable) {}
                }
            }
            node.layoutParams = lp
            node.requestLayout()
            (node.parent as? View)?.requestLayout()
        } catch (_: Throwable) {}
    }
    val margins = synchronized(gFeedViewportNativeBottomMargins) {
        gFeedViewportNativeBottomMargins.entries.map { it.key to it.value }
    }
    for ((pager, bottom) in margins) {
        try {
            val lp = pager.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            if (lp.bottomMargin != bottom) {
                lp.bottomMargin = bottom
                pager.layoutParams = lp
                pager.requestLayout()
                (pager.parent as? View)?.requestLayout()
            }
        } catch (_: Throwable) {}
    }
    val paddings = synchronized(gWatchPlayerPaddingReserves) {
        gWatchPlayerPaddingReserves.entries.map { it.key to it.value }
    }
    for ((node, pb) in paddings) {
        try {
            if (node.paddingBottom != pb) {
                node.setPadding(node.paddingLeft, node.paddingTop, node.paddingRight, pb)
                node.requestLayout()
            }
        } catch (_: Throwable) {}
    }
}

internal fun Hooks.unlockWatchPlayerRatio(v: View?) {
    if (v == null || !gMasterOn || !gPlayerOn || (pauseRestoreActive())) return
    if (isCommentLayoutFrozen()) return
    if (!isWatchPlayerNode(v)) return
    dumpWatchPlayerChain(v)
    var node = v.parent as? View
    var hops = 0
    while (node != null && hops++ < 10) {
        val lp = node.layoutParams
        if (lp != null && lp.javaClass.name == "androidx.constraintlayout.widget.ConstraintLayout.LayoutParams") {
            try {
                val ratioField = lp.javaClass.getField("dimensionRatio")
                val oldRatio = ratioField.get(lp) as? String ?: ""
                if (oldRatio.isNotBlank()) {
                    val vw = if (v.width > 0) v.width else v.measuredWidth
                    val vh = if (v.height > 0) v.height else v.measuredHeight
                    var landscape = (vw > 0 && vh > 0 && vw > vh) || oldRatio.contains("16:9")
                    try {
                        val tagged = v.findViewWithTag<View>("VIDEO_VIEW_TAG")
                        if (tagged != null) {
                            val tw = if (tagged.width > 0) tagged.width else tagged.measuredWidth
                            val th = if (tagged.height > 0) tagged.height else tagged.measuredHeight
                            if (tw > 0 && th > 0 && tw > th) landscape = true
                        }
                    } catch (_: Throwable) {}
                    if (landscape) {
                        LogUtil.info("联播页满高跳过横屏视频 | ${v.javaClass.name} ${vw}x${vh}")
                        return
                    }
                    synchronized(gWatchPlayerRatioReserves) {
                        if (!gWatchPlayerRatioReserves.containsKey(node)) {
                            gWatchPlayerRatioReserves[node] = oldRatio
                            gWatchPlayerHeightReserves[node] = lp.height
                            try {
                                gWatchPlayerBottomToBottomReserves[node] =
                                    lp.javaClass.getField("bottomToBottom").getInt(lp)
                            } catch (_: Throwable) {}
                        }
                    }
                    ratioField.set(lp, "")
                    node.layoutParams = lp
                    node.requestLayout()
                    (node.parent as? View)?.requestLayout()
                    LogUtil.info("联播页播放器比例约束已解锁 | ${node.javaClass.name} id=${viewEntryName(node)} | ratio=$oldRatio -> 满高")
                    LogUtil.incr("watchPlayerRatioUnlock")
                    val player = v
                    mainHandler.post {
                        val h = if (player.height > 0) player.height else player.measuredHeight
                        val w = if (player.width > 0) player.width else player.measuredWidth
                        if (w < 80 || h < 80) {
                            restoreWatchPlayerForComment()
                            LogUtil.info("满高导致播放器塌缩，已回滚 | ${w}x${h}")
                        }
                    }
                }
            } catch (_: Throwable) {}
            return
        }
        node = node.parent as? View
    }
}

internal fun Hooks.restoreFeedViewportBottomMargins(clear: Boolean = true) {
    val entries = synchronized(gFeedViewportNativeBottomMargins) {
        gFeedViewportNativeBottomMargins.entries.map { it.key to it.value }.also {
            if (clear) gFeedViewportNativeBottomMargins.clear()
        }
    }
    for ((pager, bottom) in entries) {
        try {
            val lp = pager.layoutParams as? ViewGroup.MarginLayoutParams ?: continue
            if (lp.bottomMargin != bottom) {
                lp.bottomMargin = bottom
                pager.layoutParams = lp
                pager.requestLayout()
                (pager.parent as? View)?.requestLayout()
            }
        } catch (_: Throwable) {}
    }
    if (clear) synchronized(gKnownFeedViewportViews) { gKnownFeedViewportViews.clear() }
    if (entries.isNotEmpty()) LogUtil.info("首页视频底部占位已恢复 | count=${entries.size}")
}
