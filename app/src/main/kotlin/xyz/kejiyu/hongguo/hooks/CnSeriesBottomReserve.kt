package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil

internal object SeriesBottomFillStore {
    const val PREF = "series_bottom_fill"
    @Volatile var enabled = true

    fun load(prefs: android.content.SharedPreferences) {
        enabled = prefs.getBoolean(PREF, true)
    }

    fun setEnabled(prefs: android.content.SharedPreferences?, value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(PREF, value)?.apply()
    }
}

internal object CnSeriesBottomReserve {
    private data class MarginState(val owner: WeakReference<ViewGroup>, var native: Int)
    private val margins = WeakHashMap<View, MarginState>()
    private val roots = WeakHashMap<ViewGroup, Boolean>()
    private val reported = WeakHashMap<ViewGroup, String>()

    private fun entry(view: View): String = runCatching {
        if (view.id > 0) view.resources.getResourceEntryName(view.id) else ""
    }.getOrDefault("")

    private fun direct(root: ViewGroup, name: String): View? =
        (0 until root.childCount).map { root.getChildAt(it) }.firstOrNull { entry(it) == name }

    private fun describe(view: View?): String {
        if (view == null) return "null"
        val params = view.layoutParams as? FrameLayout.LayoutParams
        return "${entry(view).ifEmpty { "?" }}:${view.javaClass.simpleName}(${view.width}x${view.height},h=${params?.height ?: -1},bm=${params?.bottomMargin ?: -1})"
    }

    private fun reportOnce(root: ViewGroup, phase: String, hidden: Boolean?, video: View?, gesture: View?) {
        if (reported.put(root, phase) != null) return
        val children = (0 until root.childCount).joinToString(",") { describe(root.getChildAt(it)) }
        LogUtil.info("国版选集底部预留诊断 | phase=$phase | hidden=$hidden | root=${root.width}x${root.height} | video=${describe(video)} | gesture=${describe(gesture)} | children=[$children]")
    }

    private fun shownDeep(view: View?): Boolean {
        val group = view as? ViewGroup ?: return view?.isShown == true
        if (!group.isShown) return false
        for (index in 0 until group.childCount) {
            val child = group.getChildAt(index)
            if (child.visibility != View.VISIBLE) continue
            if (child is ViewGroup) {
                if (shownDeep(child)) return true
            } else return true
        }
        return false
    }

    private val bottomBlocks = arrayOf(
        "bottom_interact_container",
        "single_entrance_container",
        "watch_complete_container",
        "book_container",
        "bottom_relate_series_container",
    )

    internal fun belowGuideVisible(layer: ViewGroup): Boolean {
        val slot = direct(layer, "hh")
        if (slot != null && shownDeep(slot)) return true
        val bar = direct(layer, "i_s")
        return bar != null && bar.isShown && bar.height > 0
    }

    private fun guideBottomHidden(layer: ViewGroup): Boolean? {
        if (!SeriesBottomFillStore.enabled) return null
        if (direct(layer, "bottom_guide_line") == null) return null
        if (belowGuideVisible(layer)) return false
        var any = false
        for (name in bottomBlocks) {
            val block = direct(layer, name) ?: continue
            any = true
            if (block.isShown && block.height > 0) return false
        }
        return if (any) true else null
    }

    private fun hiddenCatalog(root: ViewGroup): Boolean? {
        val layer = direct(root, CnHost.CONTROLS) as? ViewGroup ?: return null
        val slot = direct(layer, "hh") as? FrameLayout
        if (slot != null) {
            for (index in 0 until slot.childCount) {
                val content = slot.getChildAt(index) as? ViewGroup ?: continue
                val row = direct(content, "apn") as? LinearLayout ?: continue
                val container = direct(row, "apg") as? FrameLayout
                val catalog = container?.let { direct(it, "i_3") } as? ViewGroup
                val operations = direct(content, "apo")
                val rowHidden = row.visibility != View.VISIBLE || !row.isShown
                val containerHidden = container != null && (container.visibility != View.VISIBLE || !container.isShown)
                val catalogHidden = catalog != null && (catalog.visibility != View.VISIBLE || !catalog.isShown)
                return (rowHidden || containerHidden || catalogHidden) && !shownDeep(operations)
            }
        }
        return guideBottomHidden(layer)
    }

    fun isRoot(view: View?): Boolean = view is FrameLayout &&
        view.javaClass.name == "com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout"

    fun isTracked(view: View): Boolean = margins.containsKey(view)

    fun sync(root: ViewGroup, collapse: Boolean, onLayout: (ViewGroup) -> Unit, preserveViewport: Boolean = false) {
        if (!isRoot(root)) return
        val hidden = hiddenCatalog(root)
        if (hidden == null || !collapse && !preserveViewport || hidden != true && !preserveViewport) {
            if (collapse) reportOnce(root, "restore", hidden, direct(root, "idb"), direct(root, "e2k"))
            restore(root)
            return
        }
        val video = direct(root, "idb")
        val gesture = direct(root, "e2k")
        if (video == null || gesture == null ||
            video.javaClass.name != "com.dragon.read.component.shortvideo.impl.v2.view.holder.RoundFrameLayout" ||
            gesture.javaClass.name != "com.dragon.read.component.shortvideo.impl.shortserieslayer.speed.VideoGestureDetectLayout") {
            reportOnce(root, "unexpected", hidden, video, gesture)
            return
        }
        if (roots.put(root, true) == null) {
            val owner = WeakReference(root)
            root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> owner.get()?.let(onLayout) }
        }
        for (view in listOfNotNull(video, gesture, direct(root, "fcv"))) {
            val params = view.layoutParams as? FrameLayout.LayoutParams ?: continue
            if (params.height != ViewGroup.LayoutParams.MATCH_PARENT) continue
            if (params.bottomMargin > 0) {
                margins[view] = MarginState(WeakReference(root), params.bottomMargin)
                params.bottomMargin = 0
                view.layoutParams = params
            }
        }
        reportOnce(root, "collapse", hidden, video, gesture)
    }

    fun onNativeLayoutParams(view: View, params: ViewGroup.LayoutParams?, collapse: Boolean, preserveViewport: Boolean = false) {
        val state = margins[view] ?: return
        val owner = state.owner.get()
        val target = params as? FrameLayout.LayoutParams ?: return
        if (owner == null || view.parent !== owner || target.bottomMargin < 0) {
            margins.remove(view)
            return
        }
        val hidden = hiddenCatalog(owner)
        if (hidden == null || !collapse && !preserveViewport || hidden != true && !preserveViewport ||
            target.height != ViewGroup.LayoutParams.MATCH_PARENT) {
            if (target.bottomMargin == 0) target.bottomMargin = state.native
            margins.remove(view)
            return
        }
        if (target.bottomMargin != 0) state.native = target.bottomMargin
        target.bottomMargin = 0
    }

    fun restore(root: ViewGroup? = null) {
        val targets = margins.entries.filter { root == null || it.value.owner.get() === root }
            .map { it.key to it.value }
        for ((view, state) in targets) {
            margins.remove(view)
            if (state.owner.get() !== view.parent) continue
            val params = view.layoutParams as? FrameLayout.LayoutParams ?: continue
            if (params.bottomMargin == 0) {
                params.bottomMargin = state.native
                view.layoutParams = params
            }
        }
    }
}
