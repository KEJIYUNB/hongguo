package xyz.kejiyu.hongguo.hooks

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import xyz.kejiyu.hongguo.LogUtil

internal object ProgressPin {
    const val PREF = "progress_pin_on_swipe"
    private const val SETTLE_REUSE_MS = 120L
    private const val SETTLE_FALLBACK_MS = 120L
    @Volatile var enabled = false
    private var active: Swipe? = null
    private var settledHost: java.lang.ref.WeakReference<View>? = null
    private var settledAnchor: Anchor? = null

    private class Anchor(val left: Int, val top: Int, val width: Int, val height: Int, val at: Long)

    fun start(view: View) {
        if (yieldToGlass(view)) return
        if (Hooks.isCnLegacy63599()) return
        if (!enabled || !Hooks.gMasterOn || !Hooks.gUiActive || view !is ViewGroup ||
            Looper.myLooper() != Looper.getMainLooper() || !Hooks.isInsideCurrentActivityDecor(view)) return
        if (Hooks.gProgressOff && !ControlOpacityStore.isEnabled(OpacityControl.PROGRESS)) return
        val pager = generateSequence(view.parent as? View) { it.parent as? View }
            .firstOrNull { it.javaClass.name == "androidx.viewpager2.widget.ViewPager2" } as? ViewGroup ?: return
        if (active?.list === pager || Hooks.playbackValue(pager, "getOrientation") != 1) return
        val bars = ArrayList<View>()
        collect(view, bars)
        val rect = Rect()
        var best: View? = null
        var area = 0L
        for (candidate in bars) {
            if (!candidate.isShown || !candidate.getGlobalVisibleRect(rect)) continue
            val visible = rect.width().toLong() * rect.height()
            if (visible > area) {
                best = candidate
                area = visible
            }
        }
        val bar = best
        if (bar == null) {
            LogUtil.incr("progressPinSkipBar")
            return
        }
        if (bar.width !in 1..pager.width || bar.height !in 1..(pager.height / 3) ||
            bar.width.toLong() * bar.height > 1_500_000L) {
            LogUtil.incr("progressPinSkipSize")
            return
        }
        var opacity = 1f
        var node: View = bar
        while (node !== pager) {
            opacity *= node.alpha * node.transitionAlpha
            node = node.parent as? View ?: return
        }
        if (opacity <= 0f) {
            LogUtil.incr("progressPinSkipAlpha")
            return
        }
        val pos = IntArray(2)
        bar.getLocationInWindow(pos)
        val width = bar.width
        val height = bar.height
        val previous = settledAnchor?.takeIf {
            settledHost?.get() === pager && it.width == width && it.height == height &&
                SystemClock.uptimeMillis() - it.at in 0..SETTLE_REUSE_MS
        }
        val left = previous?.left ?: pos[0]
        val top = previous?.top ?: pos[1]
        val layer = runCatching {
            val image = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            bar.draw(Canvas(image))
            BitmapDrawable(view.resources, image).apply {
                alpha = (opacity.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            }
        }.getOrElse {
            LogUtil.warn("进度条绘制失败，保留原生显示：${it.javaClass.simpleName}")
            return
        }
        stop()
        val swipe = Swipe(pager, layer, left, top, width, height)
        active = swipe
        val begun = runCatching { swipe.begin(bars) }
        if (begun.isFailure) {
            stop()
            LogUtil.warn("固定进度条未生效：${begun.exceptionOrNull()?.javaClass?.simpleName}")
            return
        }
        LogUtil.incr("progressPin")
    }

    private fun yieldToGlass(view: View): Boolean {
        if (Looper.myLooper() != Looper.getMainLooper()) return false
        if (!LiquidGlassBar.ownsPageProgress(view)) return false
        stop()
        settledHost = null
        settledAnchor = null
        return true
    }

    private fun collect(view: View, bars: MutableList<View>) {
        val names = Hooks.gNames
        var type: Class<*>? = view.javaClass
        while (type != null && type != View::class.java) {
            if (type.name == names.progressBar || names.progressBarAlt.isNotEmpty() && type.name == names.progressBarAlt) {
                bars.add(view)
                return
            }
            type = type.superclass
        }
        if (view is ViewGroup) for (i in 0 until view.childCount) collect(view.getChildAt(i), bars)
    }

    fun attached(root: View) {
        if (yieldToGlass(root)) return
        val swipe = active ?: return
        if (!Hooks.isDescendantOf(root, swipe.list)) return
        val bars = ArrayList<View>()
        collect(root, bars)
        for (bar in bars) swipe.mute(bar)
    }

    fun stop(owner: View? = null) {
        val swipe = active ?: return
        if (owner != null && owner !== swipe.list && !Hooks.isDescendantOf(owner, swipe.list)) return
        finish(swipe)
    }

    fun idle(owner: View? = null) {
        val swipe = active ?: return
        if (owner != null && owner !== swipe.list && !Hooks.isDescendantOf(owner, swipe.list)) return
        swipe.settle()
    }

    private fun finish(swipe: Swipe) {
        if (active === swipe) active = null
        if (!swipe.stopped) {
            settledHost = java.lang.ref.WeakReference(swipe.list)
            settledAnchor = Anchor(swipe.anchorLeft, swipe.anchorTop, swipe.width, swipe.height, SystemClock.uptimeMillis())
        }
        swipe.end()
    }

    private class Swipe(
        val list: ViewGroup,
        private val layer: BitmapDrawable,
        val anchorLeft: Int,
        val anchorTop: Int,
        val width: Int,
        val height: Int,
    ) : View.OnAttachStateChangeListener, ViewTreeObserver.OnPreDrawListener {
        private val muted = HashMap<View, Float>()
        private val position = IntArray(2)
        private var observer: ViewTreeObserver? = null
        private var children = -1
        private var settleRequested = false
        var stopped = false
        private val settleFallback = Runnable { if (!stopped) finish(this) }
        private val resize = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) stop(list)
        }

        fun begin(bars: List<View>) {
            list.overlay.add(layer)
            list.addOnAttachStateChangeListener(this)
            list.addOnLayoutChangeListener(resize)
            val tree = list.viewTreeObserver
            if (tree.isAlive) {
                tree.addOnPreDrawListener(this)
                observer = tree
            }
            children = list.childCount
            anchor()
            for (bar in bars) mute(bar)
        }

        fun settle() {
            if (stopped || settleRequested) return
            settleRequested = true
            Hooks.mainHandler.postDelayed(settleFallback, SETTLE_FALLBACK_MS)
        }

        override fun onPreDraw(): Boolean {
            if (yieldToGlass(list)) return true
            if (settleRequested) {
                finish(this)
                return true
            }
            resync()
            return true
        }

        private fun anchor() {
            list.getLocationInWindow(position)
            val left = anchorLeft - position[0]
            val top = anchorTop - position[1]
            layer.setBounds(left, top, left + width, top + height)
        }

        private fun resync() {
            if (stopped) return
            anchor()
            if (list.childCount != children) {
                children = list.childCount
                val bars = ArrayList<View>()
                collect(list, bars)
                for (bar in bars) mute(bar)
            }
            if (muted.isEmpty()) return
            for (bar in muted.keys) if (bar.transitionAlpha != 0f) bar.transitionAlpha = 0f
        }

        fun mute(bar: View) {
            if (bar in muted) return
            muted[bar] = bar.transitionAlpha
            bar.addOnAttachStateChangeListener(this)
            bar.transitionAlpha = 0f
        }

        private fun restore(bar: View) {
            val value = muted.remove(bar) ?: return
            bar.removeOnAttachStateChangeListener(this)
            if (bar.transitionAlpha == 0f) bar.transitionAlpha = value
        }

        override fun onViewAttachedToWindow(v: View) = Unit

        override fun onViewDetachedFromWindow(v: View) {
            if (v === list) stop(list) else restore(v)
        }

        fun end() {
            if (stopped) return
            stopped = true
            Hooks.mainHandler.removeCallbacks(settleFallback)
            val tree = observer?.takeIf { it.isAlive } ?: list.viewTreeObserver.takeIf { it.isAlive }
            tree?.removeOnPreDrawListener(this)
            observer = null
            list.removeOnAttachStateChangeListener(this)
            list.removeOnLayoutChangeListener(resize)
            list.overlay.remove(layer)
            for (bar in muted.keys.toList()) restore(bar)
        }
    }
}
