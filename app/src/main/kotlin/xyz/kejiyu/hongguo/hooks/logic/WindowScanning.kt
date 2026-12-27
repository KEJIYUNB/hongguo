package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.scanTreeRestore(v: View?) {
    if (v == null) return
    if (gMasterOn && !gVideoPaused && isCnPlayerLayout()) syncHomeControlLayer(v)
    if ((quickMatch(v) || isKnownMainBottomNav(v) || isKnownFullSeriesEntry(v) || isKnownBottomBackdrop(v)) && !isRedGuoAd(v)) {
        if (pauseRestoreActive()) forceOnePauseRestoreView(v) else restoreView(v)
    }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeRestore(v.getChildAt(i))
}

internal fun Hooks.isProgressBar(v: View?): Boolean {
    if (v == null) return false
    try { val id = v.id; if (id > 0 && gProgressIdSet.contains(id)) return true } catch (_: Exception) {}
    try {
        val primary = gNames.progressBar
        val alternate = gNames.progressBarAlt
        var type: Class<*>? = v.javaClass
        while (type != null && type != View::class.java) {
            if (type.name == primary || (alternate.isNotEmpty() && type.name == alternate)) return true
            type = type.superclass
        }
    } catch (_: Exception) {}
    return false
}

internal fun Hooks.scanTreeProgress(v: View?) {
    if (v == null || !gMasterOn || !gProgressOff || (pauseRestoreActive())) return
    if (isProgressBar(v)) {
        gUiProgressTargets[v] = true
        if (applyOpacity(v, OpacityControl.PROGRESS)) return
        clearOpacity(v, OpacityControl.PROGRESS)
        try {
            if (v.visibility == View.VISIBLE) {
                rememberViewState(v)
                setModuleVisibility(v, View.GONE)
                LogUtil.incr("progressHide")
            }
        } catch (_: Exception) {}
        return
    }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeProgress(v.getChildAt(i))
}
internal fun Hooks.scanTreeProgressRestore(v: View?) {
    if (v == null) return
    if (isProgressBar(v)) restoreView(v)
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeProgressRestore(v.getChildAt(i))
}

internal fun Hooks.nudgePauseProgressLine() {
    if (!gMasterOn || !pauseRestoreActive()) return
    val views = synchronized(gUiProgressTargets) { gUiProgressTargets.keys.toList() }
    for (view in views) if (isInsideCurrentActivityDecor(view)) forceOnePauseRestoreView(view)
}

internal fun Hooks.dumpPauseBottomLineCandidates() {
    try {
        val now = android.os.SystemClock.uptimeMillis()
        if (now - gLastPauseLineDumpAt < 3000L) return
        gLastPauseLineDumpAt = now
        val decor = gCurrentActivity?.window?.decorView ?: return
        val dm = decor.resources.displayMetrics
        val density = dm.density.coerceAtLeast(0.1f)
        var found = 0
        fun walk(v: View?) {
            if (v == null || found >= 8) return
            try {
                val w = if (v.width > 0) v.width else v.measuredWidth
                val h = if (v.height > 0) v.height else v.measuredHeight
                if (w > 0 && h > 0) {
                    val hDp = h / density
                    val loc = IntArray(2)
                    v.getLocationOnScreen(loc)
                    val inBottomBand = loc[1] + h >= dm.heightPixels * 0.72f
                    val wide = w >= dm.widthPixels * 0.85f
                    val thin = hDp in 0.5f..20f
                    val known = isKnownSeriesBarAny(v) || isKnownMainBottomNav(v) ||
                        synchronized(gKnownBottomBackdropViews) { gKnownBottomBackdropViews.containsKey(v) }
                    if (inBottomBand && wide && thin && !known) {
                        found++
                        val parentDesc = try {
                            var p = v.parent as? View
                            var d = 0
                            val sb = StringBuilder()
                            while (p != null && d < 4) {
                                sb.append(" <- ").append(p.javaClass.name).append("(").append(viewEntryName(p)).append(")")
                                p = p.parent as? View
                                d++
                            }
                            sb.toString()
                        } catch (_: Throwable) { "" }
                        LogUtil.info("进度线dump | vis=${v.visibility} cls=${v.javaClass.name} id=${viewEntryName(v)} ${w}x${h}(${hDp}dp) y=${loc[1]}$parentDesc")
                    }
                }
            } catch (_: Throwable) {}
            if (v is ViewGroup) for (i in 0 until v.childCount) walk(v.getChildAt(i))
        }
        walk(decor)

        var hinted = 0
        fun walkHint(v: View?) {
            if (v == null || hinted >= 8) return
            try {
                val idName = viewEntryName(v)
                val cls = v.javaClass.name
                val low = (idName + " " + cls.substringAfterLast('.')).lowercase()
                if (low.contains("seek") || low.contains("progress") || low.contains("slider")) {
                    hinted++
                    val lpDesc = try {
                        val lp = v.layoutParams
                        if (lp is ViewGroup.MarginLayoutParams) " m[${lp.leftMargin},${lp.topMargin},${lp.rightMargin},${lp.bottomMargin}]" else ""
                    } catch (_: Throwable) { "" }
                    val parentDesc = try {
                        var p = v.parent as? View
                        var d = 0
                        val sb = StringBuilder()
                        while (p != null && d < 4) {
                            sb.append(" <- ").append(p.javaClass.name).append("(").append(viewEntryName(p)).append(")")
                            p = p.parent as? View
                            d++
                        }
                        sb.toString()
                    } catch (_: Throwable) { "" }
                    LogUtil.info("进度线dump-名字 | vis=${v.visibility} cls=$cls id=$idName ${v.width}x${v.height}$lpDesc$parentDesc")
                }
            } catch (_: Throwable) {}
            if (v is ViewGroup) for (i in 0 until v.childCount) walkHint(v.getChildAt(i))
        }
        walkHint(decor)
        if (found == 0 && hinted == 0) LogUtil.info("进度线dump: 暂停底带未发现全宽细条候选")
    } catch (_: Throwable) {}
}

internal fun Hooks.collectAllWindows(): MutableList<View> {
    val roots = mutableListOf<View>()
    try {
        val wmgClass = Class.forName("android.view.WindowManagerGlobal")
        val instance = wmgClass.getMethod("getInstance").invoke(null)
        val mViewsField = wmgClass.getDeclaredField("mViews")
        mViewsField.isAccessible = true
        val mViews = mViewsField.get(instance) as? ArrayList<View>
        if (mViews != null) roots.addAll(mViews)
    } catch (_: Throwable) {

    }
    try {
        val decor = gCurrentActivity?.window?.decorView
        if (decor != null && roots.none { it === decor }) roots.add(decor)
    } catch (_: Throwable) {}
    return roots
}
internal fun Hooks.scanAllWindows() { requestUiRefresh() }

internal fun Hooks.performFullUiRefresh() {
    if (gUiApplying.get() == true) return
    gUiApplying.set(true)
    try {
        val activity = gCurrentActivity ?: return
        initPrefs(activity.applicationContext)
        VideoBackground.refresh(activity.window.decorView)
        if (!uiFeaturesEnabled() && gSavedViewStates.isEmpty() && gForcedShortMaskVisibility.isEmpty()) return
        val decor = activity.window.decorView
        resolveUiResources(decor)
        LogUtil.incr("uiFullRefresh")
        val allRoots = listOf(decor)
        for (root in allRoots) {
            if (gMasterOn && gControlOn && !(pauseRestoreActive())) scanTreeQuick(root)
            else scanTreeRestore(root)
            if (gMasterOn) scanTreeAlwaysHide(root)

            if (gMasterOn && (gHomeTabsOn || gHomeChannelsIndividual || gHomeMenuOn || gHomeSearchOn || gVideoInfoOn || gDanmakuOn || gFullscreenWatchHideOn) &&
                !(pauseRestoreActive())) {
                scanTreeHomeCompact(root)
            }

            if (root === decor) {
                if (gMasterOn && gPlayerOn && !(pauseRestoreActive())) scanTreePlayer(root)
                else scanTreePlayerRestore(root)
            }
        }
        if (gMasterOn && gProgressOff && !(pauseRestoreActive())) for (root in allRoots) scanTreeProgress(root)
        else for (root in allRoots) scanTreeProgressRestore(root)
        if (gMasterOn && gRefreshOff) for (root in allRoots) scanTreeRefreshAccessory(root)
        else if (!gRefreshOff) restoreRefreshAccessories()
        if (gMasterOn && gPlayerOn && !(pauseRestoreActive())) for (root in allRoots) scanTreeFeedSeriesEntryBar(root)
        else restoreFeedSeriesEntryBars(false)
        for (root in allRoots) scanTreeBottomTabs(root)
        syncShortVideoMasks()
        syncCnHomeFragmentMasks()
        refreshRightControlVisibility()
        reapplyOpacityTargets()
        restorePausedVideoInfo()
        if (gMasterOn && gControlOn && !(pauseRestoreActive())) {
            enforceKnownFeedViewportBottomMargin()
        }
    } catch (e: Exception) {
        LogUtil.warn("界面事件应用失败: ${e.javaClass.simpleName}")
    } finally {
        gUiApplying.set(false)
    }
}
