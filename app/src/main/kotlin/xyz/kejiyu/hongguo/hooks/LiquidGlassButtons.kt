package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.ViewTreeObserver
import android.widget.FrameLayout
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook
import java.lang.ref.WeakReference
import java.util.WeakHashMap
import kotlin.math.min

internal object LiquidGlassButtons {
    private const val STAGE = "KEJIYU_GLASS_BUTTON_STAGE"
    val enabled: Boolean get() = LiquidGlassBar.enabled
    private var capturingRoot: View? = null
    private val sessions = WeakHashMap<View, Session>()
    private val replacements = WeakHashMap<View, WeakReference<Replacement>>()
    internal fun isSeriesEntry(view: View): Boolean {
        if (view !is ViewGroup ||
            view.height / view.resources.displayMetrics.density.coerceAtLeast(0.1f) !in 38f..88f ||
            view.width <= view.height * 2) return false
        if (labels(view).any {
            it.startsWith("观看完整") || it.startsWith("观看全集") || it.startsWith("看全集")
        }) return true
        return Hooks.viewEntryName(view) == "bottom_relate_series_container" &&
            (Hooks.isCnPlayerLayout() && Hooks.viewEntryName(view.parent as? View) == CnHost.CONTROLS ||
                Hooks.isOversea74332() && Hooks.viewEntryName(view.parent as? View) == "series_controller_content_new")
    }

    internal fun candidate(view: View): Boolean = view.visibility == View.VISIBLE &&
        view.width > 0 && view.height > 0 && isSeriesEntry(view) && findSeriesAction(view) != null

    internal fun reclaimedInfoOffset(entryHeight: Float, room: Float): Float = min(entryHeight, room).coerceAtLeast(0f)

    internal fun translucentPanel(): String = LiquidGlassShaders.PANEL.replace(
        "clamp(col, 0.0, 1.0) * mask, mask", "clamp(col, 0.0, 1.0) * mask * 0.60, mask * 0.60")

    internal fun sourceFor(view: View): View? = (view as? Replacement)?.sourceView()

    internal fun replacementFor(view: View): View? = replacements[view]?.get()

    internal fun suppressesNative(view: View): Boolean {
        if (!enabled || !Hooks.gMasterOn || !LiquidGlassBar.supported()) return false
        val replacement = replacements[view]?.get() ?: return false
        return replacement.isShown &&
            replacement.width > 0 && replacement.height > 0
    }

    fun install(module: MainHook) {
        try {
            module.hook(View::class.java.getDeclaredMethod("draw", Canvas::class.java))
                .setId("liquidGlassButtonsTakeover")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val view = chain.thisObject as? View
                    if (view != null && suppressesNative(view)) null else chain.proceed()
                })
        } catch (error: Throwable) {
            LogUtil.warn("液态玻璃按钮接管 Hook 失败: $error")
        }
    }

    fun refresh() {
        if (!enabled || !Hooks.gMasterOn || !LiquidGlassBar.supported()) {
            sessions.values.toList().forEach { it.release() }
            sessions.clear()
            replacements.clear()
            return
        }
        Hooks.gCurrentActivity?.window?.decorView?.let(::scan)
    }

    fun scan(root: View) {
        if (!enabled || !Hooks.gMasterOn || !LiquidGlassBar.supported() ||
            !Hooks.isInsideCurrentActivityDecor(root)) return
        val decor = root.rootView as? FrameLayout ?: return
        val session = sessions.getOrPut(decor) { Session(decor) }
        fun walk(view: View) {
            if (view.tag?.toString()?.startsWith("KEJIYU_") == true || view.visibility != View.VISIBLE) return
            if (isSeriesEntry(view) && !view.isClickable && view is ViewGroup) {
                val action = findSeriesAction(view)
                if (action != null) { session.attach(view, action); return }
            }
            if (candidate(view)) {
                session.attach(view)
                return
            }
            if (view is ViewGroup) {
                val children = (0 until view.childCount).map { view.getChildAt(it) }
                children.forEach(::walk)
            }
        }
        walk(root)
        session.align()
        PlayerLayoutEditor.attach(decor)
    }

    internal fun extendCapture(root: View, bounds: Rect, origin: IntArray) {
        val session = sessions[root] ?: return
        val location = IntArray(2)
        for (button in session.targets.values) {
            if (!button.isShown || button.alpha <= 0f || button.width <= 0 || button.height <= 0) continue
            button.getLocationInWindow(location)
            val x = location[0] - origin[0]
            val y = location[1] - origin[1]
            bounds.union(x, y, x + button.width, y + button.height)
        }
    }

    internal fun drawBackdrop(root: View, canvas: Canvas) {
        val previous = capturingRoot
        capturingRoot = root
        try {
            root.draw(canvas)
        } finally {
            capturingRoot = previous
        }
    }

    internal fun publishBackdrop(root: View, bitmap: Bitmap, x: Int, y: Int, scale: Float) {
        val session = sessions[root] ?: return
        session.bitmap = bitmap
        session.originX = x
        session.originY = y
        session.scale = scale
        for (button in session.targets.values) if (button.visibility == View.VISIBLE) button.invalidate()
    }

    private fun findSeriesAction(view: View): View? {
        if (view.isClickable) return view
        if (view is ViewGroup) for (i in 0 until view.childCount) {
            findSeriesAction(view.getChildAt(i))?.let { return it }
        }
        return null
    }

    private class Session(root: FrameLayout) : ViewTreeObserver.OnPreDrawListener, View.OnAttachStateChangeListener {
        val owner = WeakReference(root)
        val targets = WeakHashMap<View, Replacement>()
        val stage = FrameLayout(root.context).apply {
            tag = STAGE
            clipChildren = false
            clipToPadding = false
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }
        private var observer: ViewTreeObserver? = root.viewTreeObserver
        var bitmap: Bitmap? = null
        var originX = 0
        var originY = 0
        var scale = 1f
        private var scanning = 0
        private val infoOffsets = WeakHashMap<View, Pair<Float, Float>>()

        init {
            root.addView(stage, FrameLayout.LayoutParams(-1, -1))
            observer?.addOnPreDrawListener(this)
            root.addOnAttachStateChangeListener(this)
            root.postInvalidateOnAnimation()
        }

        fun attach(view: View, action: View = view) {
            if (targets.containsKey(view)) return
            val replacement = Replacement(view.context, this, view, action)
            targets[view] = replacement
            replacements[view] = WeakReference(replacement)
            stage.addView(replacement, FrameLayout.LayoutParams(0, 0))
        }

        fun align() {
            val root = owner.get() ?: return
            val retained = LiquidGlassBar.retainingDock(root)
            val stageLocation = IntArray(2)
            stage.getLocationInWindow(stageLocation)
            val location = IntArray(2)
            for ((view, button) in targets.entries.toList()) {
                if (!view.isAttachedToWindow || view.rootView !== root) {
                    button.restoreNative()
                    stage.removeView(button)
                    targets.remove(view)
                    replacements.remove(view)
                    continue
                }
                if (retained) {
                    button.keepNativeHidden()
                    continue
                }
                val clipped = Rect()
                if (!view.isShown || view.alpha <= 0f || !view.getGlobalVisibleRect(clipped)) {
                    if (button.visibility != View.INVISIBLE) button.visibility = View.INVISIBLE
                    button.restoreNative()
                    continue
                }
                val dock = if (button.series) LiquidGlassBar.seriesDockBounds(root) else null
                if (button.series && dock == null) {
                    if (button.visibility != View.INVISIBLE) button.visibility = View.INVISIBLE
                    button.restoreNative()
                    continue
                }
                if (button.visibility != View.VISIBLE) button.visibility = View.VISIBLE
                if (dock == null) view.getLocationInWindow(location)
                val left = (dock?.left ?: location[0]) - stageLocation[0]
                val top = (dock?.top ?: location[1]) - stageLocation[1]
                val width = dock?.width() ?: view.width
                val height = dock?.height() ?: view.height
                val lp = button.layoutParams as FrameLayout.LayoutParams
                if (lp.width != width || lp.height != height || lp.leftMargin != left || lp.topMargin != top) {
                    lp.width = width
                    lp.height = height
                    lp.leftMargin = left
                    lp.topMargin = top
                    button.layoutParams = lp
                }
                button.layout(left, top, left + width, top + height)
                val screen = IntArray(2)
                view.getLocationOnScreen(screen)
                clipped.offset(-screen[0], -screen[1])
                button.clipBounds = if (dock == null) clipped else Rect(0, 0, width, height)
                var opacity = 1f
                var node: View? = view
                while (node != null && node !== root) {
                    opacity *= node.alpha * (if (node === view) button.nativeOpacity() else node.transitionAlpha)
                    node = node.parent as? View
                }
                button.alpha = opacity.coerceIn(0f, 1f)
                button.isEnabled = view.isEnabled
                button.hideNative()
                PlayerLayoutEditor.applyView(button)
                button.contentDescription = if (button.series) labels(view).joinToString(" ") else
                    view.contentDescription ?: labels(view).joinToString(" ")
            }
            if (!retained && !PlayerLayoutEditor.isOpen) updateInfoOffsets()
        }

        private fun updateInfoOffsets() {
            val root = owner.get() ?: return
            val desired = HashMap<View, Float>()
            for ((source, replacement) in targets.entries.toList()) {
                if (!replacement.series || !replacement.isShown || !source.isShown) continue
                val controls = generateSequence(source.parent as? View) { it.parent as? View }
                    .firstOrNull { Hooks.viewEntryName(it) == if (Hooks.isOversea74332()) "series_controller_content_new" else CnHost.CONTROLS } as? ViewGroup ?: continue
                val progress = if (Hooks.isOversea74332()) Hooks.direct(controls, "short_series_seek_bar_view")
                    else controls.findViewById<View>(controls.resources.getIdentifier("i_s", "id", Hooks.gPkg))
                val bottom = IntArray(2)
                controls.getLocationInWindow(bottom)
                val limit = if (progress != null && progress.isShown) {
                    val position = IntArray(2)
                    progress.getLocationInWindow(position)
                    position[1].toFloat()
                } else (bottom[1] + controls.height).toFloat()
                fun visit(view: View) {
                    if (view === source || view === progress) return
                    if (Hooks.isVideoInfoBlock(view) || Hooks.isOversea74332() &&
                        Hooks.viewEntryName(view) == "series_info_panel" && view is FrameLayout) {
                        val position = IntArray(2)
                        view.getLocationInWindow(position)
                        val old = infoOffsets[view]?.second ?: 0f
                        val room = limit - 8f * view.resources.displayMetrics.density -
                            (position[1] + view.height - old)
                        desired[view] = reclaimedInfoOffset(source.height.toFloat(), room)
                        return
                    }
                    if (view is ViewGroup) for (i in 0 until view.childCount) visit(view.getChildAt(i))
                }
                visit(controls)
            }
            for (view in (infoOffsets.keys.toList() + desired.keys).distinct()) {
                val previous = infoOffsets[view]
                val base = if (previous == null || kotlin.math.abs(view.translationY - previous.first - previous.second) > 0.5f)
                    view.translationY else previous.first
                val shift = desired[view] ?: 0f
                view.translationY = base + shift
                if (shift > 0f) infoOffsets[view] = base to shift else infoOffsets.remove(view)
            }
        }

        override fun onPreDraw(): Boolean {
            val root = owner.get() ?: return true
            if (!enabled || !Hooks.gMasterOn || !LiquidGlassBar.supported()) {
                release()
                sessions.remove(root)
                return true
            }
            if (capturingRoot === root) return true
            if (LiquidGlassBar.retainingDock(root)) {
                align()
                return true
            }
            if (!PlayerLayoutEditor.isOpen && LiquidGlassBar.seriesDockBounds(root) == null) {
                scanning = 14
                if (targets.isNotEmpty() || infoOffsets.isNotEmpty()) align()
                return true
            }
            if (!PlayerLayoutEditor.isOpen && ++scanning % 15 == 0) scan(root) else align()
            return true
        }

        fun release() {
            observer?.takeIf { it.isAlive }?.removeOnPreDrawListener(this)
            observer = null
            owner.get()?.removeOnAttachStateChangeListener(this)
            for ((view, offset) in infoOffsets.entries.toList()) {
                if (kotlin.math.abs(view.translationY - offset.first - offset.second) < 0.5f)
                    view.translationY = offset.first
            }
            infoOffsets.clear()
            targets.values.toList().forEach { it.restoreNative() }
            targets.keys.toList().forEach { replacements.remove(it) }
            targets.clear()
            (stage.parent as? ViewGroup)?.removeView(stage)
            bitmap = null
        }

        override fun onViewAttachedToWindow(view: View) = Unit
        override fun onViewDetachedFromWindow(view: View) {
            release()
            sessions.remove(view)
        }
    }

    private fun labels(view: View): List<String> {
        val result = ArrayList<String>()
        fun walk(node: View) {
            if (node.visibility != View.VISIBLE) return
            if (node is TextView && node.text.isNotBlank()) result.add(node.text.toString())
            if (node is ViewGroup) for (i in 0 until node.childCount) walk(node.getChildAt(i))
        }
        walk(view)
        return result.distinct()
    }

    private class Replacement(context: Context, session: Session, source: View, action: View) : View(context) {
        val series = isSeriesEntry(source)
        fun sourceView(): View? = native.get()
        private val actionTarget = WeakReference(action)
        private val native = WeakReference(source)
        private val glass = GlassBackground(session, this)
        private val ink = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private val path = Path()
        private val density = resources.displayMetrics.density
        private var savedOpacity = source.transitionAlpha
        private var savedAccessibility = source.importantForAccessibility
        private var hiddenNative = false

        fun nativeOpacity(): Float {
            val source = native.get() ?: return 0f
            if (!hiddenNative || source.transitionAlpha != 0f) savedOpacity = source.transitionAlpha
            return savedOpacity
        }

        fun hideNative() {
            val source = native.get() ?: return
            nativeOpacity()
            if (!hiddenNative) savedAccessibility = source.importantForAccessibility
            hiddenNative = true
            source.transitionAlpha = 0f
            source.importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        }

        fun keepNativeHidden() {
            if (hiddenNative && visibility == VISIBLE && alpha > 0f) hideNative()
        }

        fun restoreNative() {
            val source = native.get() ?: return
            if (!hiddenNative) return
            if (source.transitionAlpha == 0f) source.transitionAlpha = savedOpacity
            if (source.importantForAccessibility == IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS)
                source.importantForAccessibility = savedAccessibility
            hiddenNative = false
        }

        init {
            tag = "KEJIYU_GLASS_REPLACEMENT"
            isClickable = true
            isLongClickable = source.isLongClickable
            isFocusable = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        }

        override fun draw(canvas: Canvas) {
            if (capturingRoot == null || capturingRoot !== rootView) super.draw(canvas)
        }

        override fun onDraw(canvas: Canvas) {
            val source = native.get() ?: return
            ink.clearShadowLayer()
            val panel = Rect(0, 0, width, height)
            canvas.save()
            if (isPressed) canvas.scale(0.94f, 0.94f, width / 2f, height / 2f)
            glass.bounds = panel
            glass.draw(canvas)
            ink.style = Paint.Style.FILL
            ink.color = Color.WHITE
            ink.setShadowLayer(0.8f * density, 0f, density * 0.3f, 0x80000000.toInt())
            canvas.save()
            canvas.translate(width / 2f - 12f * density, height / 2f - 12f * density)
            canvas.scale(density, density)
            path.reset()
            path.moveTo(9f, 5f); path.lineTo(20f, 12f); path.lineTo(9f, 19f); path.close()
            canvas.drawPath(path, ink)
            ink.style = Paint.Style.STROKE
            ink.strokeWidth = 2.2f
            canvas.drawRoundRect(2f, 2f, 23f, 22f, 5f, 5f, ink)
            canvas.restore()
            canvas.restore()
        }

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (native.get() == null || !isEnabled) return false
            val handled = super.onTouchEvent(event)
            invalidate()
            return handled
        }

        override fun performClick(): Boolean {
            super.performClick()
            return actionTarget.get()?.performClick() ?: false
        }

        override fun performLongClick(): Boolean = actionTarget.get()?.performLongClick() ?: false
    }
    private class GlassBackground(val session: Session, view: View) : Drawable() {
        private val owner = WeakReference(view)
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        private val rim = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val rect = RectF()
        private var shaders: Array<RuntimeShader>? = null
        private var attempted = false
        private var opacity = 255
        private var filter: ColorFilter? = null
        private var sourceBitmap: Bitmap? = null
        private var sourceShader: BitmapShader? = null

        override fun draw(canvas: Canvas) {
            if (capturingRoot != null && capturingRoot === session.owner.get()) return
            val view = owner.get() ?: return
            val density = view.resources.displayMetrics.density
            rect.set(bounds)
            val radius = min(rect.height() / 2f, 28f * density)
            val dark = view.resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES
            if (canvas.isHardwareAccelerated && Build.VERSION.SDK_INT >= 33 && session.bitmap != null) {
                try {
                    if (!attempted) {
                        attempted = true
                        shaders = arrayOf(LiquidGlassShaders.PAGE, LiquidGlassShaders.BLUR.replace("half(1.5)", "half(1.05)"),
                            LiquidGlassShaders.MAPPED_SOURCE, LiquidGlassShaders.LENS, translucentPanel())
                            .map { RuntimeShader(it) }.toTypedArray()
                    }
                    val list = shaders
                    if (list != null) {
                        val location = IntArray(2)
                        view.getLocationInWindow(location)
                        if (sourceBitmap !== session.bitmap) {
                            sourceBitmap = session.bitmap
                            sourceShader = BitmapShader(session.bitmap!!, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                        }
                        list[0].setInputShader("uContent", sourceShader!!)
                        list[0].setFloatUniform("uOrigin", (location[0] - session.originX).toFloat(), (location[1] - session.originY).toFloat())
                        list[0].setFloatUniform("uScale", session.scale)
                        list[0].setFloatUniform("uPad", 0f, 0f)
                        list[1].setInputShader("uSource", list[0])
                        list[1].setFloatUniform("uRadius", density * 3f)
                        list[2].setInputShader("uSource", list[1])
                        list[2].setFloatUniform("uOrigin", rect.centerX(), rect.centerY())
                        list[2].setFloatUniform("uPivot", rect.width() / 2f, rect.height() / 2f)
                        list[2].setFloatUniform("uScale", 1f, 1f)
                        list[3].setInputShader("content", list[2])
                        list[3].setFloatUniform("size", rect.width(), rect.height())
                        list[3].setFloatUniform("offset", 0f, 0f)
                        list[3].setFloatUniform("cornerRadii", radius, radius, radius, radius)
                        list[3].setFloatUniform("refractionHeight", min(4f * density, rect.height() / 2f))
                        list[3].setFloatUniform("refractionAmount", -3f * density)
                        list[3].setFloatUniform("depthEffect", 0f)
                        list[4].setInputShader("uLens", list[3])
                        list[4].setFloatUniform("uCenter", rect.centerX(), rect.centerY())
                        list[4].setFloatUniform("uHalfSize", rect.width() / 2f, rect.height() / 2f)
                        list[4].setFloatUniform("uScale", 1f, 1f)
                        list[4].setFloatUniform("uRadius", radius)
                        list[4].setFloatUniform("uPixelScale", density)
                        list[4].setFloatUniform("uTint", if (dark) 0.12f else 0.85f, if (dark) 0.14f else 0.88f,
                            if (dark) 0.18f else 0.94f, if (dark) 0.10f else 0.08f)
                        list[4].setFloatUniform("uHighlight", if (view.isPressed) 0.22f else 0.14f)
                        list[4].setFloatUniform("uLight", -0.7f, -0.7f)
                        paint.shader = list[4]
                        paint.alpha = opacity
                        paint.colorFilter = filter
                        canvas.drawRect(rect, paint)
                        paint.shader = null
                        drawEdge(canvas, radius, density)
                        return
                    }
                } catch (error: Throwable) {
                    shaders = null
                    paint.shader = null
                }
            }
            paint.color = if (dark) 0x40576370 else 0x40EEF3FA
            paint.alpha = (64 * opacity / 255)
            canvas.drawRoundRect(rect, radius, radius, paint)
            rim.strokeWidth = density * 0.7f
            rim.color = 0x2EFFFFFF
            rim.alpha = 46 * opacity / 255
            canvas.drawRoundRect(rect, radius, radius, rim)
        }

        private fun drawEdge(canvas: Canvas, radius: Float, density: Float) {
            rim.strokeWidth = 0.8f * density
            rim.shader = android.graphics.LinearGradient(rect.left, rect.top, rect.right, rect.bottom,
                intArrayOf(0x8AFFFFFF.toInt(), 0x10FFFFFF, 0x44FFFFFF), null, Shader.TileMode.CLAMP)
            val edge = RectF(rect)
            edge.inset(rim.strokeWidth / 2f, rim.strokeWidth / 2f)
            canvas.drawRoundRect(edge, radius, radius, rim)
            rim.shader = null
        }

        override fun isStateful(): Boolean = true
        override fun onStateChange(state: IntArray): Boolean { invalidateSelf(); return true }
        override fun setAlpha(alpha: Int) { opacity = alpha; invalidateSelf() }
        override fun getAlpha(): Int = opacity
        override fun setColorFilter(value: ColorFilter?) { filter = value; invalidateSelf() }
        override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
    }
}
