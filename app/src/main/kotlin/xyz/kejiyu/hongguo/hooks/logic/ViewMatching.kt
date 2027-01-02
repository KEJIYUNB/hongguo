package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil

internal fun Hooks.isWatchPlayerNode(v: View?): Boolean {
    if (v == null) return false
    val cls = try { v.javaClass.name } catch (_: Throwable) { return false }
    return cls in WATCH_PLAYER_CLASSES || cls == gNames.playbackState
}

internal fun Hooks.resolveEntryId(
    entry: String,
    root: View?,
    targetSet: MutableSet<Int> = gTargetIdSet,
    logPrefix: String = "资源",
) {
    if (root == null) return
    try {
        val id = root.resources.getIdentifier(entry, "id", gPkg)
        if (id > 0 && targetSet.add(id)) LogUtil.info("$logPrefix $entry ID: $id")
    } catch (_: Exception) {}
}
internal fun Hooks.resolvePauseRestoreIds(root: View?) {
    if (root == null) return
    if (gPkg == TargetNames.OVERSEA_PACKAGE) {
        resolveEntryId("right_interact_container", root, gPauseRestoreIdSet, "暂停恢复资源")
        resolveEntryId("ly_tools_bar_icon", root, gPauseRestoreIdSet, "暂停恢复资源")
    } else {
        gNames.rightContainerIdNames.forEach { resolveEntryId(it, root, gPauseRestoreIdSet, "暂停恢复互动区") }
        resolveEntryId(CnHost.TITLE, root, gPauseRestoreIdSet, "暂停恢复标题栏")
    }
}

internal fun Hooks.isVideoRenderNode(v: View?): Boolean {
    if (v == null) return false
    fun nameMatches(view: View): Boolean {
        if (view is android.view.TextureView || view is android.view.SurfaceView) return true
        val name = view.javaClass.name
        return name.contains("TextureContainerLayout") || name.contains("SurfaceContainerLayout") ||
            name.contains("LayerHostMediaLayout") || name.contains("VideoPatchLayout") ||
            name.contains("SimpleMediaView") || name.contains("TextureVideoView") ||
            name.contains("TTTextureView") || name.contains("TTSurfaceView") ||
            name == "android.view.TextureView" || name == "android.view.SurfaceView"
    }
    if (nameMatches(v)) return true
    if (v !is ViewGroup || v.childCount > 8) return false
    for (i in 0 until v.childCount) {
        if (nameMatches(v.getChildAt(i))) return true
    }
    return false
}

internal fun Hooks.blockVideoRenderHide(v: View, source: String): Boolean {
    if (!isVideoRenderNode(v)) return false
    if (gVideoRenderSafetyLogged.put(v, true) == null) {
        LogUtil.warn("已阻止国际版播放器渲染节点隐藏 | source=$source | class=${v.javaClass.name} | id=${viewEntryName(v)}")
    }
    return true
}

internal fun Hooks.quickMatch(v: View?): Boolean {
    if (v == null || isVideoRenderNode(v) || isMainBottomNavContainer(v) || isNativeVideoFeedBottomMask(v)) return false
    LogUtil.incr("matchCall")
    if (gNames.hostUiFamily == "native_views" && isVideoInfoBlock(v)) return true
    try { val id = v.id; if (id > 0 && gTargetIdSet.contains(id)) { LogUtil.incr("matchHit"); return true } } catch (_: Exception) {}
    try { if (v.javaClass.name in hideClasses) { LogUtil.incr("matchHit"); return true } } catch (_: Exception) {}
    val pauseBlock = pauseRestoreActive()
    if (CatalogVisibilityPolicy.hideEntry(gMasterOn, gPlayerOn || gControlOn, pauseBlock) &&
        (isKnownFullSeriesEntry(v) || isHomeFullSeriesEntry(v)) && !inCnHomeFeed(v)) {
        LogUtil.incr("matchHit")
        return true
    }
    if (isKnownBottomBackdrop(v) || isHomeBottomBackdropMarker(v)) { LogUtil.incr("matchHit"); return true }
    return false
}

internal fun Hooks.isOverseaEpisodeStrip(view: View?): Boolean {
    if (!isOversea74332() || view !is FrameLayout || viewEntryName(view) != "bottom_container" ||
        viewEntryName(view.parent as? View) != "series_controller_content_new" || view.childCount != 1) return false
    val row = view.getChildAt(0) as? ViewGroup ?: return false
    var catalog = false
    var operations = false
    for (i in 0 until row.childCount) {
        val child = row.getChildAt(i)
        when (viewEntryName(child)) {
            "bottom_bar_container" -> catalog = child is LinearLayout
            "more_operation_view" -> operations = child is ViewGroup
        }
    }
    if (!catalog || !operations) return false
    var ancestor = view.parent as? View
    while (ancestor != null) {
        if (viewEntryName(ancestor) == "fragment_view_pager" && ancestor.javaClass.name.endsWith(".SeriesScrollViewPager")) return true
        ancestor = ancestor.parent as? View
    }
    return false
}

internal fun Hooks.isSeriesCornerSlot(view: View?): Boolean {
    if (!isCnPlayerLayout() || view == null) return false
    val parent = view.parent as? View ?: return false
    return when (view) {
        is FrameLayout -> viewEntryName(view) == "c99" && viewEntryName(parent) == CnHost.CONTROLS
        is LinearLayout -> parent.javaClass.name == "com.dragon.read.component.shortvideo.ssbiz.bottom.view.BottomOperationsView" &&
            viewEntryName(view) == "app"
        else -> false
    }
}

internal fun Hooks.isFullscreenWatchControl(v: View?): Boolean {
    if (v == null) return false
    if (gNames.fullscreenWatchField.isNotBlank() && v is TextView && v.text.toString().trim() == "全屏观看" &&
        shortVideoHolderSnapshot().any { (holder, _) -> findFieldValue(holder, gNames.fullscreenWatchField) === v }) return true
    if (isCnPlayerLayout() && v is LinearLayout && v.childCount in 1..4) {
        val parent = v.parent as? ViewGroup
        val knownParent = viewEntryName(parent) == "jux"
        val playerRow = v.childCount == 2 && v.getChildAt(0).javaClass.name.endsWith(".scale.ShortSeriesScaleImageView") &&
            v.getChildAt(1).javaClass.name.endsWith(".scale.ShortSeriesScaleTextView") &&
            (parent?.parent as? View)?.javaClass?.name == "android.widget.RelativeLayout"
        if ((knownParent || playerRow) && (0 until v.childCount).any { index ->
                val label = v.getChildAt(index) as? TextView
                label != null && (playerRow || viewEntryName(label) == "cys") && label.text.toString().trim() == "全屏观看"
            }) return true
    }
    val targetClass = gNames.fullscreenWatchClass
    if (targetClass.isBlank() || v.javaClass.name != targetClass || v !is ViewGroup) return false
    val labelId = try { v.resources.getIdentifier("desc_text", "id", gPkg) } catch (_: Throwable) { 0 }
    val iconId = try { v.resources.getIdentifier("left_icon", "id", gPkg) } catch (_: Throwable) { 0 }
    return labelId > 0 && iconId > 0 && v.findViewById<TextView>(labelId) != null &&
        v.findViewById<View>(iconId) != null
}

internal fun Hooks.isInsideCurrentActivityDecor(v: View?): Boolean {
    if (v == null) return false
    val decor = try { gCurrentActivity?.window?.decorView } catch (_: Throwable) { null } ?: return false
    var node: View? = v
    var guard = 0
    while (node != null && guard++ < 80) {
        if (node === decor) return true
        node = node.parent as? View
    }
    return false
}

private var entryResources: java.lang.ref.WeakReference<android.content.res.Resources>? = null
private val entryNames = android.util.SparseArray<String>()

internal fun Hooks.viewEntryName(v: View?): String {
    if (v == null) return ""
    return try {
        val id = v.id
        if (id <= 0) return ""
        val resources = v.resources
        if (id ushr 24 != 0x7f || android.os.Looper.myLooper() !== android.os.Looper.getMainLooper())
            return resources.getResourceEntryName(id)
        if (entryResources?.get() !== resources) {
            entryNames.clear()
            entryResources = java.lang.ref.WeakReference(resources)
        }
        entryNames[id] ?: resources.getResourceEntryName(id).also {
            if (entryNames.size() >= 2048) entryNames.clear()
            entryNames.put(id, it)
        }
    } catch (_: Throwable) { "" }
}

internal fun Hooks.collectUiTexts(root: View?, maxDepth: Int = 4): List<String> {
    if (root == null) return emptyList()
    val out = ArrayList<String>(8)
    fun walk(v: View, depth: Int) {
        if (depth > maxDepth || out.size >= 24) return
        if (v is TextView) {
            val text = try { v.text?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
            if (text.isNotEmpty()) out.add(text)
        }
        val desc = try { v.contentDescription?.toString()?.trim().orEmpty() } catch (_: Throwable) { "" }
        if (desc.isNotEmpty()) out.add(desc)
        if (v is ViewGroup) {
            for (i in 0 until v.childCount) walk(v.getChildAt(i), depth + 1)
        }
    }
    walk(root, 0)
    return out
}
