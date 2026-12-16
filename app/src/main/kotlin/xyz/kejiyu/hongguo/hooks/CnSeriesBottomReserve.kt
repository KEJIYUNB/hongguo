package xyz.kejiyu.hongguo.hooks

import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.LinearLayout
import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal object CnSeriesBottomReserve {
    private data class MarginState(val owner: WeakReference<ViewGroup>, var native: Int)
    private val margins = WeakHashMap<View, MarginState>()
    private val roots = WeakHashMap<ViewGroup, Boolean>()

    private fun entry(view: View): String = runCatching {
        if (view.id > 0) view.resources.getResourceEntryName(view.id) else ""
    }.getOrDefault("")

    private fun direct(root: ViewGroup, name: String): View? =
        (0 until root.childCount).map { root.getChildAt(it) }.firstOrNull { entry(it) == name }

    private fun hiddenCatalog(root: ViewGroup): Boolean? {
        val layer = direct(root, CnHost.CONTROLS) as? ViewGroup ?: return null
        val slot = direct(layer, "hg") as? FrameLayout ?: return null
        for (index in 0 until slot.childCount) {
            val content = slot.getChildAt(index) as? ViewGroup ?: continue
            val row = direct(content, "apl") as? LinearLayout ?: continue
            val container = direct(row, "ape") as? FrameLayout ?: continue
            val catalog = direct(container, "i8p") as? ViewGroup ?: continue
            val operations = direct(content, "apm")
            return (row.visibility != View.VISIBLE || container.visibility != View.VISIBLE ||
                catalog.visibility != View.VISIBLE) && operations?.isShown != true
        }
        return null
    }

    fun isRoot(view: View?): Boolean = view is FrameLayout &&
        view.javaClass.name == "com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout"

    fun isTracked(view: View): Boolean = margins.containsKey(view)

    fun sync(root: ViewGroup, collapse: Boolean, onLayout: (ViewGroup) -> Unit, preserveViewport: Boolean = false) {
        if (!isRoot(root)) return
        val hidden = hiddenCatalog(root)
        if (hidden == null || !collapse && !preserveViewport || hidden != true && !preserveViewport) {
            restore(root)
            return
        }
        val video = direct(root, "ibx") ?: return
        val gesture = direct(root, "e2p") ?: return
        if (video.javaClass.name != "com.dragon.read.component.shortvideo.impl.v2.view.holder.RoundFrameLayout" ||
            gesture.javaClass.name != "com.dragon.read.component.shortvideo.impl.shortserieslayer.speed.VideoGestureDetectLayout") return
        if (roots.put(root, true) == null) {
            val owner = WeakReference(root)
            root.addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> owner.get()?.let(onLayout) }
        }
        for (view in listOfNotNull(video, gesture, direct(root, "fd4"))) {
            val params = view.layoutParams as? FrameLayout.LayoutParams ?: continue
            if (params.height != ViewGroup.LayoutParams.MATCH_PARENT) continue
            if (params.bottomMargin > 0) {
                margins[view] = MarginState(WeakReference(root), params.bottomMargin)
                params.bottomMargin = 0
                view.layoutParams = params
            }
        }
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
