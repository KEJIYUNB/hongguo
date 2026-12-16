package xyz.kejiyu.hongguo.hooks

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Rect
import android.graphics.drawable.BitmapDrawable
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import xyz.kejiyu.hongguo.LogUtil

internal object ProgressPin {
    const val PREF = "progress_pin_on_swipe"
    @Volatile var enabled = false
    private var active: Swipe? = null

    fun start(view: View) {
        if (!enabled || !Hooks.gMasterOn || !Hooks.gUiActive || view !is ViewGroup ||
            Looper.myLooper() != Looper.getMainLooper() || !Hooks.isInsideCurrentActivityDecor(view)) return
        if (Hooks.gProgressOff && !ControlOpacityStore.isEnabled(OpacityControl.PROGRESS)) return
        val pager = view.parent as? View ?: return
        if (active?.list === view || pager.javaClass.name != "androidx.viewpager2.widget.ViewPager2" ||
            Hooks.playbackValue(pager, "getOrientation") != 1) return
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
        val bar = best ?: return
        if (bar.width !in 1..view.width || bar.height !in 1..(view.height / 3) ||
            bar.width.toLong() * bar.height > 1_500_000L) return
        var opacity = 1f
        var node: View = bar
        while (node !== view) {
            opacity *= node.alpha * node.transitionAlpha
            node = node.parent as? View ?: return
        }
        if (opacity <= 0f) return
        val pos = IntArray(2)
        view.getLocationInWindow(pos)
        val left = pos[0]
        val top = pos[1]
        bar.getLocationInWindow(pos)
        val layer = runCatching {
            val image = Bitmap.createBitmap(bar.width, bar.height, Bitmap.Config.ARGB_8888)
            bar.draw(Canvas(image))
            BitmapDrawable(view.resources, image).apply {
                setBounds(pos[0] - left, pos[1] - top, pos[0] - left + image.width, pos[1] - top + image.height)
                alpha = (opacity.coerceIn(0f, 1f) * 255f + 0.5f).toInt()
            }
        }.getOrElse {
            LogUtil.warn("进度条绘制失败，保留原生显示：${it.javaClass.simpleName}")
            return
        }
        stop()
        val swipe = Swipe(view, layer)
        active = swipe
        runCatching { swipe.begin(bars) }.onFailure {
            stop()
            LogUtil.warn("固定进度条未生效：${it.javaClass.simpleName}")
        }
    }

    private fun collect(view: View, bars: MutableList<View>) {
        val type = view.javaClass
        val names = Hooks.gNames
        if (type.name == names.progressBarAlt || type.name == names.progressBar ||
            type.superclass?.name == names.progressBar) {
            bars.add(view)
        } else if (view is ViewGroup) {
            for (i in 0 until view.childCount) collect(view.getChildAt(i), bars)
        }
    }

    fun attached(root: View) {
        val swipe = active ?: return
        if (!Hooks.isDescendantOf(root, swipe.list)) return
        val bars = ArrayList<View>()
        collect(root, bars)
        for (bar in bars) swipe.mute(bar)
    }

    fun stop(owner: View? = null) {
        val swipe = active ?: return
        if (owner != null && owner !== swipe.list) return
        active = null
        swipe.end()
    }

    private class Swipe(val list: ViewGroup, private val layer: BitmapDrawable) : View.OnAttachStateChangeListener {
        private val muted = HashMap<View, Float>()
        private val resize = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
            if (r - l != or - ol || b - t != ob - ot) stop(list)
        }

        fun begin(bars: List<View>) {
            list.overlay.add(layer)
            list.addOnAttachStateChangeListener(this)
            list.addOnLayoutChangeListener(resize)
            for (bar in bars) mute(bar)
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
            list.removeOnAttachStateChangeListener(this)
            list.removeOnLayoutChangeListener(resize)
            list.overlay.remove(layer)
            for (bar in muted.keys.toList()) restore(bar)
        }
    }
}
