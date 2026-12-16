package xyz.kejiyu.hongguo.hooks

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import java.lang.ref.WeakReference
import kotlin.math.abs
import kotlin.math.roundToInt

internal object PanelUi {
    fun dp(ctx: Context, value: Float): Int = Hooks.dp(ctx, value)

    fun background(ctx: Context, color: Int, radius: Float, border: Int? = null): GradientDrawable =
        Hooks.roundedBg(ctx, color, radius, border, if (border == null) 0f else 1f)

    fun ripple(ctx: Context, color: Int, radius: Float, p: PanelPalette): RippleDrawable = RippleDrawable(
        ColorStateList.valueOf((p.text and 0x00ffffff) or (24 shl 24)),
        background(ctx, color, radius), background(ctx, Color.WHITE, radius),
    )

    fun text(ctx: Context, value: String, size: Float, color: Int, bold: Boolean = false): TextView = TextView(ctx).apply {
        text = value
        textSize = size
        setTextColor(color)
        setTypeface(Typeface.DEFAULT, if (bold) Typeface.BOLD else Typeface.NORMAL)
        includeFontPadding = false
        setLineSpacing(0f, 1.16f)
    }

    fun row(
        ctx: Context, title: String, description: String, checked: Boolean, p: PanelPalette,
        emphasis: Boolean, hasSubmenu: Boolean,
    ): Pair<LinearLayout, Switch> {
        val row = LinearLayout(ctx).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(ctx, 14f), dp(ctx, 10f), dp(ctx, 8f), dp(ctx, 10f))
            minimumHeight = dp(ctx, if (description.isEmpty()) 56f else 72f)
            background = ripple(ctx, if (emphasis) p.accentSoft else p.surfaceAlt, 14f, p)
        }
        val labels = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
        val titleView = text(ctx, title, 14.5f, p.text, emphasis)
        labels.addView(titleView)
        if (description.isNotEmpty()) labels.addView(text(ctx, description, 12f, p.textSecondary).apply {
            setPadding(0, dp(ctx, 5f), dp(ctx, 8f), 0)
        })
        row.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
        if (hasSubmenu) row.addView(PanelGlyph(ctx, p.textSecondary, true).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }, LinearLayout.LayoutParams(dp(ctx, 32f), dp(ctx, 48f)))
        val toggle = Switch(ctx).apply {
            isChecked = checked
            setShowText(false)
            minimumWidth = dp(ctx, 48f)
            minimumHeight = dp(ctx, 48f)
            setPadding(dp(ctx, 8f), 0, dp(ctx, 6f), 0)
            contentDescription = title
        }
        Hooks.styleSwitch(toggle, p)
        row.addView(toggle, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        return row to toggle
    }
}

internal class PanelGlyph(ctx: Context, color: Int, private val sliders: Boolean = false) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        strokeWidth = PanelUi.dp(ctx, 1.5f).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
        style = Paint.Style.STROKE
    }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val unit = resources.displayMetrics.density
        val x = width / 2f
        val y = height / 2f
        if (sliders) {
            for (index in -1..1) {
                val left = x + index * 5f * unit
                val center = y + (if (index == 0) -3f else 3f) * unit
                canvas.drawLine(left, y - 8f * unit, left, y + 8f * unit, paint)
                canvas.drawLine(left - 2f * unit, center, left + 2f * unit, center, paint)
            }
        } else {
            path.reset()
            path.moveTo(x - 4f * unit, y - 2f * unit)
            path.lineTo(x, y + 2f * unit)
            path.lineTo(x + 4f * unit, y - 2f * unit)
            canvas.drawPath(path, paint)
        }
    }
}

internal class PanelSection(
    ctx: Context, val title: String, private val palette: PanelPalette, expanded: Boolean = false,
    private val emptySummary: String = "更多操作",
) : LinearLayout(ctx) {
    private var expanded = expanded
    private var revealProgress = if (expanded) 1f else 0f
    private var revealAnimator: ValueAnimator? = null
    val body = object : LinearLayout(ctx) {
        override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
            super.onMeasure(widthMeasureSpec, heightMeasureSpec)
            setMeasuredDimension(measuredWidth, (measuredHeight * revealProgress).roundToInt())
        }
    }.apply {
        orientation = VERTICAL
        setPadding(PanelUi.dp(ctx, 8f), 0, PanelUi.dp(ctx, 8f), PanelUi.dp(ctx, 8f))
        clipChildren = true
    }
    private val switches = ArrayList<Switch>()
    private val subtitle = PanelUi.text(ctx, "", 12f, palette.textSecondary)
    private val arrow = PanelGlyph(ctx, palette.textSecondary)
    private val header = LinearLayout(ctx).apply {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
        setPadding(PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 14f), PanelUi.dp(ctx, 12f), PanelUi.dp(ctx, 14f))
        minimumHeight = PanelUi.dp(ctx, 64f)
        background = PanelUi.ripple(ctx, Color.TRANSPARENT, 18f, palette)
        isFocusable = true
        setOnClickListener { setExpanded(!this@PanelSection.expanded) }
    }

    init {
        orientation = VERTICAL
        background = PanelUi.background(ctx, palette.surface, 18f, palette.divider)
        clipToOutline = true
        val labels = LinearLayout(ctx).apply { orientation = VERTICAL }
        labels.addView(PanelUi.text(ctx, title, 14f, palette.text, true))
        labels.addView(subtitle, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            topMargin = PanelUi.dp(ctx, 4f)
        })
        header.addView(labels, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f))
        arrow.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        header.addView(arrow, LayoutParams(PanelUi.dp(ctx, 24f), PanelUi.dp(ctx, 24f)))
        addView(header, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        addView(body, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        settleReveal()
        refreshSummary()
    }

    fun addSetting(row: View, toggle: Switch? = null) {
        if (toggle != null) switches.add(toggle)
        body.addView(row, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply {
            if (body.childCount > 0) topMargin = PanelUi.dp(context, 8f)
        })
        refreshSummary()
    }

    fun refreshSummary() {
        val active = switches.count { it.isChecked }
        subtitle.text = if (switches.isEmpty()) emptySummary else "${body.childCount} 项设置 · $active 项已开启"
        header.contentDescription = "$title，${subtitle.text}，${if (expanded) "已展开，点击收起" else "已收起，点击展开"}"
        if (Build.VERSION.SDK_INT >= 30) header.stateDescription = if (expanded) "已展开" else "已收起"
    }

    private fun applyReveal(progress: Float) {
        revealProgress = progress.coerceIn(0f, 1f)
        body.alpha = revealProgress
        body.translationY = -PanelUi.dp(context, 4f) * (1f - revealProgress)
        arrow.rotation = 180f * revealProgress
        body.requestLayout()
    }

    private fun settleReveal() {
        applyReveal(if (expanded) 1f else 0f)
        body.visibility = if (expanded) View.VISIBLE else View.GONE
        body.importantForAccessibility = if (expanded) View.IMPORTANT_FOR_ACCESSIBILITY_AUTO
            else View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
    }

    private fun cancelReveal() {
        val running = revealAnimator
        revealAnimator = null
        running?.cancel()
    }

    fun revealForSearch() {
        cancelReveal()
        expanded = true
        settleReveal()
        refreshSummary()
    }

    private fun setExpanded(value: Boolean) {
        expanded = value
        refreshSummary()
        cancelReveal()
        val target = if (value) 1f else 0f
        val distance = abs(target - revealProgress)
        if (!isAttachedToWindow || !isLaidOut || width == 0 || !ValueAnimator.areAnimatorsEnabled() || distance < 0.001f) {
            settleReveal()
            return
        }
        body.visibility = View.VISIBLE
        body.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        val animator = ValueAnimator.ofFloat(revealProgress, target)
        animator.duration = ((if (value) 280L else 220L) * distance).toLong().coerceAtLeast(80L)
        animator.interpolator = PathInterpolator(0.2f, 0f, 0f, 1f)
        animator.addUpdateListener {
            if (revealAnimator === it) applyReveal(it.animatedValue as Float)
        }
        animator.addListener(object : AnimatorListenerAdapter() {
            override fun onAnimationEnd(animation: Animator) {
                if (revealAnimator !== animation) return
                revealAnimator = null
                settleReveal()
            }
        })
        revealAnimator = animator
        animator.start()
    }

    override fun onDetachedFromWindow() {
        cancelReveal()
        settleReveal()
        super.onDetachedFromWindow()
    }
}

internal class PanelWatermark(ctx: Context, color: Int) : Drawable() {
    private val text = "免费模块倒卖死全家"
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        alpha = 24
        textSize = 12.5f * ctx.resources.displayMetrics.scaledDensity
        typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
    }
    private val stepX = paint.measureText(text) + PanelUi.dp(ctx, 54f)
    private val stepY = PanelUi.dp(ctx, 72f).toFloat()

    override fun draw(canvas: Canvas) {
        if (bounds.isEmpty) return
        val save = canvas.save()
        canvas.clipRect(bounds)
        canvas.rotate(-24f, bounds.exactCenterX(), bounds.exactCenterY())
        var row = 0
        var y = -bounds.height().toFloat()
        while (y < bounds.height() * 2f) {
            var x = -bounds.width().toFloat() - if (row % 2 == 0) 0f else stepX / 2f
            while (x < bounds.width() * 2f) {
                canvas.drawText(text, x, y, paint)
                x += stepX
            }
            y += stepY
            row++
        }
        canvas.restoreToCount(save)
    }

    override fun setAlpha(alpha: Int) {
        paint.alpha = alpha.coerceIn(0, 255)
        invalidateSelf()
    }

    override fun setColorFilter(colorFilter: ColorFilter?) {
        paint.colorFilter = colorFilter
        invalidateSelf()
    }

    @Suppress("DEPRECATION")
    override fun getOpacity(): Int = PixelFormat.TRANSLUCENT
}

internal class PanelSheet(ctx: Context, p: PanelPalette, title: String, subtitle: String) : LinearLayout(ctx) {
    val content = LinearLayout(ctx).apply { orientation = VERTICAL }
    val scroll = ScrollView(ctx).apply {
        isFillViewport = true
        isVerticalScrollBarEnabled = false
        overScrollMode = View.OVER_SCROLL_NEVER
        clipToPadding = false
        setPadding(PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 104f))
        addView(content, ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
    }
    private val footer = LinearLayout(ctx).apply {
        orientation = VERTICAL
        setPadding(PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 30f), PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 16f))
        background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
            intArrayOf(p.page and 0x00ffffff, p.page, p.page))
    }
    private val action = object : TextView(ctx) {
        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = android.widget.Button::class.java.name
        }
    }.apply {
        text = "完成"
        textSize = 14f
        setTextColor(p.text)
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        includeFontPadding = false
        gravity = Gravity.CENTER
        minimumHeight = PanelUi.dp(ctx, 48f)
        setPadding(PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 14f), PanelUi.dp(ctx, 16f), PanelUi.dp(ctx, 14f))
        background = PanelUi.ripple(ctx, p.accentSoft, 16f, p)
        isFocusable = true
    }
    private val watermark = PanelWatermark(ctx, p.textSecondary)
    private var previous: WeakReference<PanelSheet>? = null
    private var previousVisibility = View.VISIBLE
    val heading = LinearLayout(ctx)

    init {
        orientation = VERTICAL
        background = PanelUi.background(ctx, p.page, 26f, p.divider)
        clipToOutline = true
        overlay.add(watermark)
        heading.apply {
            orientation = VERTICAL
            setPadding(PanelUi.dp(ctx, 20f), PanelUi.dp(ctx, 22f), PanelUi.dp(ctx, 20f), PanelUi.dp(ctx, 4f))
            addView(PanelUi.text(ctx, title, 21f, p.text, true).apply { isAccessibilityHeading = true })
            addView(PanelUi.text(ctx, subtitle, 12f, p.textSecondary), LayoutParams(
                LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = PanelUi.dp(ctx, 8f) })
        }
        addView(heading, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        val viewport = FrameLayout(ctx)
        viewport.addView(scroll, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.MATCH_PARENT))
        viewport.addView(View(ctx).apply {
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            background = GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM,
                intArrayOf(p.page, p.page and 0x00ffffff))
        }, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, PanelUi.dp(ctx, 16f), Gravity.TOP))
        footer.addView(action, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        viewport.addView(footer, FrameLayout.LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT, Gravity.BOTTOM))
        footer.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            val inset = bottom - top + PanelUi.dp(ctx, 12f)
            if (scroll.paddingBottom != inset) scroll.setPadding(scroll.paddingLeft, scroll.paddingTop, scroll.paddingRight, inset)
        }
        addView(viewport, LayoutParams(LayoutParams.MATCH_PARENT, 0, 1f))
    }

    fun setAction(label: String = "完成", onClick: () -> Unit) {
        action.text = label
        action.setOnClickListener { onClick() }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        watermark.setBounds(0, 0, w, h)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        val parent = active?.get()?.takeIf { it !== this && it.isAttachedToWindow }
        previous = parent?.let(::WeakReference)
        if (parent != null) {
            previousVisibility = parent.visibility
            parent.visibility = View.INVISIBLE
        }
        active = WeakReference(this)
    }

    override fun onDetachedFromWindow() {
        val parent = previous?.get()
        if (active?.get() === this) {
            active = parent?.takeIf { it.isAttachedToWindow }?.let(::WeakReference)
            if (parent?.isAttachedToWindow == true) parent.visibility = previousVisibility
        }
        previous = null
        super.onDetachedFromWindow()
    }

    companion object {
        private var active: WeakReference<PanelSheet>? = null
    }
}
