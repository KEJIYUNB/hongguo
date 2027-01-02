package xyz.kejiyu.hongguo.hooks

import android.animation.ValueAnimator
import android.graphics.Canvas
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import kotlin.math.ceil
import kotlin.math.min

internal class HistoryTrashView(val glass: LiquidGlassView, private val action: () -> Unit) : View(glass.context) {
    private val density = resources.displayMetrics.density
    val side = ceil(52f * density).toInt()
    private val radius = side * 0.5f
    internal val shape = HistoryDockShape(density)
    private val panel = RectF()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
        strokeCap = Paint.Cap.ROUND
    }
    private val lid = RectF(-10.2f, -9.1f, 10.2f, -6.9f)
    private val handle = RectF(-4.1f, -11.4f, 4.1f, -8.1f)
    private val body = Path().apply {
        moveTo(-8.6f, -5.9f)
        lineTo(8.6f, -5.9f)
        lineTo(7.45f, 8.4f)
        quadTo(7.15f, 11.1f, 4.55f, 11.1f)
        lineTo(-4.55f, 11.1f)
        quadTo(-7.15f, 11.1f, -7.45f, 8.4f)
        close()
    }
    private val enamel = LinearGradient(-6f, -10f, 7f, 11f,
        intArrayOf(0xFFFFC4B5.toInt(), 0xFFFF706B.toInt(), 0xFFFF344D.toInt(), 0xFFF92749.toInt()),
        floatArrayOf(0f, 0.28f, 0.68f, 1f), Shader.TileMode.CLAMP)
    private val motion = LiquidSpringAnim(145f, 22f / (2f * kotlin.math.sqrt(145f)), 0.002f) { position() }
    private val touch = LiquidSpringAnim(420f, 0.78f, 0.003f) { position() }
    private var count = 0
    private var disposed = false

    init {
        tag = "KEJIYU_HISTORY_GLASS_TRASH"
        alpha = glass.alpha
        glass.historyDock = this
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_NO
        motion.onSettle = { if (count == 0) dispose() }
    }

    fun present(next: Int) {
        if (disposed) return
        if (parent !is ViewGroup) return
        if (count != next) {
            val toggled = (count == 0) != (next == 0)
            count = next
            contentDescription = if (next > 0) "删除已选的 ${next} 条历史记录" else null
            if (toggled) {
                val target = if (next == 0) 0f else 1f
                if (ValueAnimator.areAnimatorsEnabled()) motion.animateTo(target) else {
                    motion.snapTo(target)
                    if (next == 0) return dispose()
                }
            }
        }
        position()
    }

    private fun updateShape() {
        glass.historyPanelBounds(panel)
        shape.update(panel, radius, motion.value, touch.value)
        val group = parent as? ViewGroup
        val center = glass.x + panel.centerX()
        val half = (maxOf(shape.panel.right, shape.bud.right) - shape.panel.left) * 0.5f
        val shift = if (group != null && group.width >= half * 2f + 16f * density) {
            center.coerceIn(half + 8f * density, group.width - half - 8f * density) - center
        } else 0f
        if (shift != 0f) shape.translate(shift)
        x = glass.x + shape.bud.centerX() - radius
        y = glass.y + shape.bud.centerY() - radius
    }

    private fun position() {
        val p = motion.value.coerceIn(0f, 1f)
        updateShape()
        alpha = glass.alpha
        glass.invalidate()
        (parent as? ViewGroup)?.invalidate(
            min(glass.x, x).toInt(), min(glass.y, y).toInt(),
            ceil(maxOf(glass.x + glass.width, x + width)).toInt(),
            ceil(maxOf(glass.y + glass.height, y + height)).toInt())
        val interactive = count > 0 && p >= 0.94f && alpha >= 0.9f
        if (isClickable != interactive) {
            isClickable = interactive
            isFocusable = interactive
            importantForAccessibility = if (interactive) IMPORTANT_FOR_ACCESSIBILITY_YES else IMPORTANT_FOR_ACCESSIBILITY_NO
            if (!interactive) isPressed = false
        }
        invalidate()
    }

    private fun releaseSurface() {
        disposed = true
        motion.stop()
        touch.stop()
        if (glass.historyDock === this) glass.historyDock = null
        glass.invalidate()
        isClickable = false
    }

    fun dispose() {
        if (disposed) return
        releaseSurface()
        (parent as? ViewGroup)?.removeView(this)
    }

    override fun onDetachedFromWindow() {
        releaseSurface()
        super.onDetachedFromWindow()
    }

    override fun getAccessibilityClassName(): CharSequence = Button::class.java.name

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (!isClickable || disposed) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val dx = event.x - radius
            val dy = event.y - radius
            if (dx * dx + dy * dy > radius * radius) return false
        }
        return super.onTouchEvent(event)
    }

    override fun setPressed(pressed: Boolean) {
        super.setPressed(pressed)
        if (disposed) return
        val target = if (pressed) 1f else 0f
        if (ValueAnimator.areAnimatorsEnabled()) touch.animateTo(target) else touch.snapTo(target)
    }

    override fun performClick(): Boolean {
        if (!isClickable || disposed || count <= 0) return false
        super.performClick()
        action()
        return true
    }

    override fun draw(canvas: Canvas) {
        if (!glass.capturing && !disposed) super.draw(canvas)
    }

    override fun onDraw(canvas: Canvas) {
        val p = motion.value.coerceIn(0f, 1f)
        updateShape()
        val surface = canvas.save()
        canvas.translate(glass.x - x, glass.y - y)
        glass.drawHistorySurface(canvas, shape)
        val foreground = canvas.save()
        canvas.clipPath(shape.path)
        glass.drawHistoryForeground(canvas, shape)
        canvas.restoreToCount(foreground)
        canvas.restoreToCount(surface)
        val saved = canvas.save()
        val r = radius
        val reveal = smooth(p, 0.45f, 0.85f)
        if (reveal > 0f) {
            canvas.translate(r, r)
            val zoom = density * (0.74f + 0.33f * reveal) * (1f - 0.08f * touch.value)
            canvas.scale(zoom, zoom)
            canvas.rotate(-12f * (1f - reveal))
            paint.style = Paint.Style.FILL
            paint.shader = enamel
            paint.alpha = (255 * reveal).toInt()
            canvas.drawPath(body, paint)
            canvas.drawRoundRect(lid, 1.1f, 1.1f, paint)
            canvas.drawRoundRect(handle, 1.65f, 1.65f, paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = 1.6f
            paint.color = 0xFF680F2B.toInt()
            paint.alpha = (214 * reveal).toInt()
            canvas.drawLine(-3.35f, -2.4f, -2.8f, 7.2f, paint)
            canvas.drawLine(0f, -2.4f, 0f, 7.2f, paint)
            canvas.drawLine(3.35f, -2.4f, 2.8f, 7.2f, paint)
            paint.strokeWidth = 0.68f
            paint.color = 0xFFFFDAD3.toInt()
            paint.alpha = (184 * reveal).toInt()
            canvas.drawPath(body, paint)
        }
        canvas.restoreToCount(saved)
    }

    private fun smooth(value: Float, start: Float, end: Float): Float {
        val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}

internal class HistoryDockShape(private val density: Float) {
    val path = Path()
    val panel = RectF()
    val bud = RectF()
    private val contour = Path()
    private val lower = FloatArray(768)
    private val previous = RectF()
    private var previousRadius = Float.NaN
    private var previousValue = Float.NaN
    private var previousPressed = Float.NaN
    private var shift = 0f
    var neckHalf = 0f
        private set
    var progress = 0f
        private set

    fun update(base: RectF, radius: Float, value: Float, pressed: Float = 0f) {
        if (previous == base && previousRadius == radius && previousValue == value && previousPressed == pressed) {
            if (shift != 0f) translate(-shift)
            return
        }
        previous.set(base)
        previousRadius = radius
        previousValue = value
        previousPressed = pressed
        shift = 0f
        progress = value.coerceIn(0f, 1f)
        val p = progress
        val mainRadius = base.height() * 0.5f
        val compact = minOf(base.width(), maxOf(mainRadius * 2f, 200f * density, base.width() - 8f * density))
        val width = base.width() + (compact - base.width()) * p
        val separation = (mainRadius + 22f * density + radius) * p
        val extra = maxOf(0f, separation + radius - mainRadius)
        val left = base.centerX() - (width + extra) * 0.5f
        panel.set(left, base.top, left + width, base.bottom)
        val cx = panel.right - mainRadius + separation
        val r = radius * (1f - 0.08f * pressed.coerceIn(0f, 1f))
        bud.set(cx - r, base.centerY() - r, cx + r, base.centerY() + r)
        val limit = 4f * (kotlin.math.sqrt(separation * separation * 0.25f + mainRadius * mainRadius) - mainRadius)
        val k = minOf(26f * density, limit * 0.95f) * (1f - smooth(p, 0.74f, 0.96f))
        neckHalf = k / 1.6f
        path.rewind()
        if (k <= 0.001f * density) {
            path.addRoundRect(panel, mainRadius, mainRadius, Path.Direction.CW)
            contour.rewind()
            contour.addOval(bud, Path.Direction.CW)
            path.op(contour, Path.Op.UNION)
            return
        }
        val end = maxOf(panel.right, bud.right)
        val steps = kotlin.math.ceil((end - panel.left) / density).toInt().coerceIn(2, lower.size - 1)
        val dx = (end - panel.left) / steps
        var start = -1
        fun finish(last: Int) {
            if (start < 0) return
            for (i in last downTo start) path.lineTo(panel.left + dx * i, panel.centerY() + lower[i])
            path.close()
            start = -1
        }
        for (i in 0..steps) {
            val x = panel.left + dx * i
            if (distance(x, panel.centerY(), k) > 0f) {
                finish(i - 1)
                continue
            }
            var lo = 0f
            var hi = mainRadius
            repeat(13) {
                val mid = (lo + hi) * 0.5f
                if (distance(x, panel.centerY() + mid, k) <= 0f) lo = mid else hi = mid
            }
            lower[i] = lo
            val y = panel.centerY() - lo
            if (start < 0) {
                start = i
                path.moveTo(x, y)
            } else path.lineTo(x, y)
        }
        finish(steps)
    }

    fun translate(dx: Float) {
        shift += dx
        panel.offset(dx, 0f)
        bud.offset(dx, 0f)
        path.offset(dx, 0f)
    }

    private fun distance(x: Float, y: Float, k: Float): Float {
        val r = panel.height() * 0.5f
        val halfSpan = (panel.width() * 0.5f - r).coerceAtLeast(0f)
        val px = x - panel.centerX()
        val dx = px - px.coerceIn(-halfSpan, halfSpan)
        val dy = y - panel.centerY()
        val a = kotlin.math.sqrt(dx * dx + dy * dy) - r
        val bx = x - bud.centerX()
        val by = y - bud.centerY()
        val b = kotlin.math.sqrt(bx * bx + by * by) - bud.width() * 0.5f
        val h = (k - kotlin.math.abs(a - b)).coerceAtLeast(0f) / k
        return minOf(a, b) - h * h * k * 0.25f
    }

    private fun smooth(value: Float, start: Float, end: Float): Float {
        val t = ((value - start) / (end - start)).coerceIn(0f, 1f)
        return t * t * (3f - 2f * t)
    }
}
