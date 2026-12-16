package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.reflectIntField(obj: Any?, name: String): Int? {
    if (obj == null) return null
    var c: Class<*>? = obj.javaClass
    while (c != null) {
        try {
            val f = c.getDeclaredField(name)
            f.isAccessible = true
            return f.getInt(obj)
        } catch (_: Throwable) {}
        c = c.superclass
    }
    return null
}

internal fun Hooks.setReflectIntField(obj: Any?, name: String, value: Int): Boolean {
    if (obj == null) return false
    var c: Class<*>? = obj.javaClass
    while (c != null) {
        try {
            val f = c.getDeclaredField(name)
            f.isAccessible = true
            f.setInt(obj, value)
            return true
        } catch (_: Throwable) {}
        c = c.superclass
    }
    return false
}

internal fun Hooks.rememberBottomLayoutState(v: View) {
    synchronized(gSavedBottomLayoutStates) {
        if (gSavedBottomLayoutStates.containsKey(v)) return
        val lp = v.layoutParams
        val mlp = lp as? ViewGroup.MarginLayoutParams
        gSavedBottomLayoutStates[v] = SavedBottomLayoutState(
            width = lp?.width ?: ViewGroup.LayoutParams.WRAP_CONTENT,
            height = lp?.height ?: ViewGroup.LayoutParams.WRAP_CONTENT,
            paddingLeft = v.paddingLeft,
            paddingTop = v.paddingTop,
            paddingRight = v.paddingRight,
            paddingBottom = v.paddingBottom,
            marginLeft = mlp?.leftMargin,
            marginTop = mlp?.topMargin,
            marginRight = mlp?.rightMargin,
            marginBottom = mlp?.bottomMargin,
            bottomToTop = reflectIntField(lp, "bottomToTop"),
            bottomToBottom = reflectIntField(lp, "bottomToBottom"),
            goneBottomMargin = reflectIntField(lp, "goneBottomMargin"),
        )
    }
}

internal fun Hooks.restoreBottomLayoutReclaim() {
    if (!preserveCnSeriesViewportOnPause()) {
        internalViewMutation { CnSeriesBottomReserve.restore() }
    }
    val entries = synchronized(gSavedBottomLayoutStates) {
        val copy = gSavedBottomLayoutStates.entries.map { it.key to it.value }
        gSavedBottomLayoutStates.clear()
        copy
    }
    for ((v, st) in entries) {
        try {
            val lp = v.layoutParams
            if (lp != null) {
                lp.width = st.width
                lp.height = st.height
                val mlp = lp as? ViewGroup.MarginLayoutParams
                if (mlp != null && st.marginLeft != null && st.marginTop != null &&
                    st.marginRight != null && st.marginBottom != null) {
                    mlp.setMargins(st.marginLeft, st.marginTop, st.marginRight, st.marginBottom)
                }
                st.bottomToTop?.let { setReflectIntField(lp, "bottomToTop", it) }
                st.bottomToBottom?.let { setReflectIntField(lp, "bottomToBottom", it) }
                st.goneBottomMargin?.let { setReflectIntField(lp, "goneBottomMargin", it) }
                v.layoutParams = lp
            }
            v.setPadding(st.paddingLeft, st.paddingTop, st.paddingRight, st.paddingBottom)
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
        } catch (_: Throwable) {}
    }
    if (entries.isNotEmpty()) LogUtil.info("restore bottom layout reclaim: ${entries.size}")
}

internal fun Hooks.isNear(value: Int, target: Int, tolerance: Int): Boolean =
    kotlin.math.abs(value - target) <= tolerance

internal fun Hooks.collapseHomeBottomBackdrop(marker: View?) {
    if (marker == null || !bottomTabsHidden()) return

    if (isNativeVideoFeedBottomMask(marker) || isHomeBottomBackdropMarker(marker) || isKnownBottomBackdrop(marker)) {
        collapseNativeVideoFeedBottomMask(marker)
        enforceNativeMainBottomHidden(gCurrentActivity)
    }
}

internal fun Hooks.isMainBottomNavContainer(v: View?): Boolean {
    if (v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
    val name = v.javaClass.name
    if (name != "com.dragon.read.widget.BottomTabFrameLayout" &&
        name != "com.dragon.read.widget.BottomTabScaleLayout" &&
        name != "com.dragon.read.widget.BottomTabBarLayout") return false
    synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews[v] = true }
    return true
}

internal fun Hooks.bottomTabsHidden(): Boolean {
    if (!BottomTabPolicy.hideWhole(gMasterOn, gBottomTabsOn, pauseRestoreActive(), true)) return false
    if (gCurrentActivity?.javaClass?.name == "com.dragon.read.pages.main.MainFragmentActivity") {
        if (currentShortVideoHolder() == null && !homeFeedPageVisible() &&
            android.os.SystemClock.uptimeMillis() > gStartupGraceUntil) return false
    }
    return true
}

internal fun Hooks.scanTreeBottomTabs(view: View?) {
    if (view == null || isModulePanelView(view)) return
    if (isMainBottomNavContainer(view) && !isInsideCurrentActivityDecor(view)) return
    if (gMasterOn && gBottomTabsOn) {
        if (isAdaptedHomePager(view)) syncHomeTabReserve(view) else syncHomeControlLayer(view)
    }
    BottomTabControls.apply(view)
    if (isNativeMainBottomFrame(view)) collapseNativeMainBottomFrame(view)
    else if (isMainBottomNavContainer(view) && !bottomTabsHidden()) restoreView(view)
    if (isNativeVideoFeedBottomMask(view)) {
        applyOptionalHide(view, gBottomTabsOn, gKnownBottomTabMasks, "bottomTabMaskHide")
        if (!bottomTabsHidden()) restoreView(view)
    }
    if (view is ViewGroup) for (index in 0 until view.childCount) scanTreeBottomTabs(view.getChildAt(index))
}

internal fun Hooks.isKnownMainBottomNav(v: View?): Boolean = if (v == null) false else
    synchronized(gKnownMainBottomNavViews) { gKnownMainBottomNavViews.containsKey(v) }

internal fun Hooks.shouldCollapseControl(v: View?): Boolean {
    if (v == null) return false
    val idName = viewEntryName(v)

    if (isCnPlayerLayout() && v is ViewGroup && (idName == CnHost.HEADER || idName == CnHost.TITLE)) return true
    if (!isCnPlayerLayout() && (idName == "iu1" || idName == "is7")) return true
    if (isKnownFullSeriesEntry(v) || isHomeFullSeriesEntry(v)) return true
    if (isNativeMainBottomFrame(v) || isNativeVideoFeedBottomMask(v)) return true
    if (isKnownBottomBackdrop(v) || isHomeBottomBackdropMarker(v)) return true
    return isMainBottomNavContainer(v)
}
