package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.isRefreshText(text: String): Boolean {
    val t = text.lowercase()
    return text.contains("下拉刷新") || text.contains("刷新内容") || text.contains("松开刷新") ||
        text.contains("正在刷新") || t.contains("pull to refresh") || t.contains("release to refresh") ||
        t.contains("refreshing")
}

internal fun Hooks.isRefreshAccessoryContainer(v: View?): Boolean {
    if (v !is ViewGroup || !isInsideCurrentActivityDecor(v)) return false
    val density = try { v.resources.displayMetrics.density.coerceAtLeast(0.1f) } catch (_: Throwable) { 1f }
    val width = if (v.width > 0) v.width else v.measuredWidth
    val height = if (v.height > 0) v.height else v.measuredHeight
    if (width <= 0 || height <= 0) return false
    val hDp = height / density
    if (hDp !in 39f..56f) return false
    val screenW = try { v.resources.displayMetrics.widthPixels } catch (_: Throwable) { width }
    if (screenW > 0 && width.toFloat() / screenW.toFloat() < 0.93f) return false

    if (collectUiTexts(v, 4).any(::isRefreshText)) return true
    val idName = viewEntryName(v)
    if (idName == "root_layout") {
        val parent = v.parent as? View
        if (collectUiTexts(parent, 3).any(::isRefreshText)) return true
    }
    return false
}

internal fun Hooks.hideRefreshAccessory(v: View?) {
    if (v == null || !gMasterOn || !gRefreshOff) return
    try {
        synchronized(gKnownRefreshAccessoryViews) { gKnownRefreshAccessoryViews[v] = true }
        if (v.visibility != View.GONE) {
            rememberViewState(v)

            setModuleVisibility(v, View.GONE)
            v.requestLayout()
            (v.parent as? View)?.requestLayout()
            LogUtil.incr("refreshAccessoryHide")
        }
    } catch (_: Throwable) {}
}

internal fun Hooks.scanTreeRefreshAccessory(v: View?) {
    if (v == null || !gMasterOn || !gRefreshOff) return
    if (isRefreshAccessoryContainer(v)) {
        hideRefreshAccessory(v)
        return
    }
    if (v is ViewGroup) for (i in 0 until v.childCount) scanTreeRefreshAccessory(v.getChildAt(i))
}

internal fun Hooks.restoreRefreshAccessories() {
    val views = synchronized(gKnownRefreshAccessoryViews) {
        gKnownRefreshAccessoryViews.keys.toList().also { gKnownRefreshAccessoryViews.clear() }
    }
    for (v in views) restoreView(v)
    if (views.isNotEmpty()) LogUtil.info("restore refresh accessories: ${views.size}")
}
