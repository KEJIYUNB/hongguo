package xyz.kejiyu.hongguo.hooks

import android.graphics.Rect
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import xyz.kejiyu.hongguo.LogUtil

internal object LegacySwipeViewport {
    private var pending: Check? = null
    private data class SwipeClip(val native: Rect?, val applied: Rect)
    private val swipeClips = java.util.WeakHashMap<ViewGroup, SwipeClip>()

    private fun enabled() = Hooks.isCnLegacy63599() && Hooks.gUiActive && Hooks.gMasterOn &&
        Hooks.gBottomTabsOn && !Hooks.pauseRestoreActive()

    private fun owner(list: View): ViewGroup? {
        if (!list.isAttachedToWindow || !Hooks.isInsideCurrentActivityDecor(list)) return null
        val pager = list.parent as? ViewGroup ?: return null
        if (pager.javaClass.name != "androidx.viewpager2.widget.ViewPager2" || pager.childCount != 1 ||
            !Hooks.isLegacyHomePager(pager.parent as? View) || Hooks.playbackValue(pager, "getOrientation") != 1) return null
        return pager
    }

    fun keepExpanded(view: View, tab: View): Boolean {
        if (!enabled() || Hooks.viewEntryName(tab) != "ac6") return false
        val native = Hooks.gSavedViewStates[tab]?.visibility ?: Hooks.gPauseForcedStates[tab]?.nativeVisibility ?: tab.visibility
        if (native == View.GONE) return false
        val active = pending
        if (active != null && active.list.isAttachedToWindow && Hooks.isDescendantOf(active.list, view)) return true
        return Hooks.gVideoScrolling.keys.any { list -> Hooks.isDescendantOf(list, view) && owner(list) != null }
    }

    private fun reserved(list: View, pager: View): Int =
        generateSequence(pager.parent as? View) { it.parent as? View }
            .sumOf { Hooks.homeTabReserves[it]?.inset ?: 0 }

    private fun applySwipeClip(list: ViewGroup, pager: ViewGroup) {
        val inset = reserved(list, pager)
        if (list.width <= 0 || list.height <= inset || inset <= 0) return
        val previous = swipeClips[list]
        val current = list.clipBounds?.let { Rect(it) }
        val native = if (previous != null && current == previous.applied) previous.native else current
        val applied = native?.let { Rect(it) } ?: Rect(0, 0, list.width, list.height)
        if (!applied.intersect(0, 0, list.width, list.height - inset)) applied.setEmpty()
        if (native == applied) {
            swipeClips.remove(list)
            return
        }
        if (current != applied) list.clipBounds = applied
        swipeClips[list] = SwipeClip(native, applied)
    }

    private fun restoreSwipeClip(list: ViewGroup) {
        val state = swipeClips.remove(list) ?: return
        if (list.clipBounds == state.applied) list.clipBounds = state.native?.let { Rect(it) }
    }

    private fun cancelPending() {
        val task = pending ?: return
        pending = null
        task.remove()
    }

    fun update(view: View, scrollState: Int) {
        if (Looper.myLooper() != Looper.getMainLooper() || view !is ViewGroup) return
        if (!enabled()) {
            if (pending?.list === view) cancelPending()
            restoreSwipeClip(view)
            return
        }
        val pager = owner(view)
        if (pager == null) {
            if (pending?.list === view) cancelPending()
            restoreSwipeClip(view)
            return
        }
        if (scrollState != 0) {
            if (pending?.list === view) cancelPending()
            applySwipeClip(view, pager)
            return
        }
        if (pending?.list === view) return
        cancelPending()
        pending = Check(view).also { it.attach() }
    }

    fun stop() {
        cancelPending()
        for (list in swipeClips.keys.toList()) restoreSwipeClip(list)
    }

    private class Check(val list: ViewGroup) : ViewTreeObserver.OnPreDrawListener, Runnable {
        private val observer = list.viewTreeObserver
        private val startedAt = android.os.SystemClock.uptimeMillis()

        fun attach() {
            observer.addOnPreDrawListener(this)
            Hooks.mainHandler.postDelayed(this, 16L)
        }

        fun remove() {
            val tree = if (observer.isAlive) observer else list.viewTreeObserver
            if (tree.isAlive) tree.removeOnPreDrawListener(this)
            Hooks.mainHandler.removeCallbacks(this)
        }

        private fun finish() {
            if (pending !== this) return
            cancelPending()
            restoreSwipeClip(list)
        }

        private fun attempt() {
            val ready = runCatching { align(list) }.getOrElse {
                LogUtil.warn("旧版首页分页对齐跳过：${it.javaClass.simpleName}")
                true
            }
            if (ready) finish()
        }

        override fun run() {
            if (pending !== this) return
            attempt()
            if (pending === this) {
                if (android.os.SystemClock.uptimeMillis() - startedAt < 500L) Hooks.mainHandler.postDelayed(this, 16L)
                else finish()
            }
        }

        override fun onPreDraw(): Boolean {
            if (pending === this) attempt()
            return true
        }
    }

    private fun align(list: ViewGroup): Boolean {
        if (!enabled() || owner(list) == null || !list.isShown || Hooks.isCommentLayoutFrozen()) return true
        if (Hooks.gVideoScrolling.containsKey(list)) return false
        val pager = owner(list) ?: return true
        val listState = Hooks.playbackValue(list, "getScrollState") as? Int ?: return false
        val pagerState = Hooks.playbackValue(pager, "getScrollState") as? Int ?: return false
        val computing = Hooks.playbackValue(list, "isComputingLayout") as? Boolean ?: return false
        val pendingUpdates = Hooks.playbackValue(list, "hasPendingAdapterUpdates") as? Boolean ?: return false
        if (listState != 0 || pagerState != 0 || computing || pendingUpdates) return false
        if (list.isLayoutSuppressed || list.paddingTop != 0 || list.paddingBottom != 0 || list.height != pager.height) return true
        val inset = reserved(list, pager)
        if (inset !in 1 until list.height / 2) return true
        val current = Hooks.playbackValue(pager, "getCurrentItem") as? Int ?: return true
        val index = (0 until list.childCount - 1).singleOrNull {
            val page = list.getChildAt(it)
            kotlin.math.abs(page.top + inset) <= 2 && page.height <= list.height && page.translationY == 0f &&
                page.bottom == list.getChildAt(it + 1).top && CnSeriesBottomReserve.isRoot(page)
        } ?: return true
        val page = list.getChildAt(index) as ViewGroup
        val next = list.getChildAt(index + 1)
        if (!CnSeriesBottomReserve.isRoot(next) || next.translationY != 0f) return true
        val position = list.javaClass.getMethod("getChildAdapterPosition", View::class.java)
        if (current < 0 || position.invoke(list, page) != current || position.invoke(list, next) != current + 1) return true
        val controls = Hooks.direct(page, "f2p") ?: return true
        if (!Hooks.homeControlInsets.containsKey(controls)) Hooks.syncHomeControlLayer(controls)
        if (Hooks.homeControlInsets[controls]?.applied != inset) return true
        if (page.height < list.height || next.height < list.height) {
            page.requestLayout()
            list.requestLayout()
            return false
        }
        list.scrollBy(0, page.top)
        LogUtil.info("旧版首页停稳对齐 | 回收=${inset}px | 当前页top=${page.top} | 下一页top=${next.top} | 视口=${list.height}")
        return true
    }
}
