package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PorterDuff
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.os.Build
import android.view.HapticFeedbackConstants
import android.view.MotionEvent
import android.view.VelocityTracker
import android.view.View
import android.view.ViewTreeObserver
import android.view.ViewConfiguration
import xyz.kejiyu.hongguo.LogUtil
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sign

internal class LiquidGlassView(context: Context) : View(context) {

    internal var capturing = false
        private set
    private val videoBackdrop = LiquidVideoBackdrop { postInvalidateOnAnimation() }
    private var released = false
    internal var historyDock: HistoryTrashView? = null
    private val historyPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val historyMatrix = android.graphics.Matrix()
    private var historyShader: RuntimeShader? = null
    private var historyPage: RuntimeShader? = null
    private var historyShaderFailed = false
    private var captureObserver: ViewTreeObserver? = null
    private val captureListener = ViewTreeObserver.OnPreDrawListener {
        LiquidGlassBar.prepareFrame(this)
        if (!LiquidGlassBar.retainingDock(rootView)) {
            HistoryEditDelete.sync(this)
            requestBackdrop()
        }
        true
    }
    private val location = IntArray(2)
    private val rootLocation = IntArray(2)
    private var snapshotOriginX = 0f
    private var snapshotOriginY = 0f
    private var snapshotBitmap: Bitmap? = null
    private var spareSnapshot: Bitmap? = null
    private var captureScale = 1f
    private var captureErrorLogged = false
    var onTabSelected: ((Int) -> Unit)? = null

    
    var onTabDragProgress: ((fraction: Float) -> Unit)? = null

    
    var onTabDragEnd: ((Int) -> Unit)? = null
    var currentIndex = 0
        private set

    private val tabs = ArrayList<LiquidGlassTab>()
    private val icons = ArrayList<Drawable?>()
    private val tabCount: Int get() = tabs.size
    private val padPx = dp(4f)
    private val overflowPx = dp(40f).roundToInt()
    val layoutOverflowPx: Int get() = overflowPx
    private val normalColor: Int
        get() = if (night()) 0xFFE8EAED.toInt() else 0xFF333943.toInt()
    private val accentColor: Int
        get() = if (night()) 0xFFFF6B52.toInt() else 0xFFE6432E.toInt()
    private var iconsDirty = true

    
    private var iconSignature = 0L
    private var iconTheme: Boolean? = null

    private val invalidateSelf = {
        invalidate()
    }
    private val valueAnim = LiquidSpringAnim(1000f, 1f, 0.001f, invalidateSelf)
    private val pressAnim = LiquidSpringAnim(1000f, 1f, 0.001f, invalidateSelf)
    private val scaleXAnim = LiquidSpringAnim(250f, 0.6f, 0.001f, invalidateSelf)
    private val scaleYAnim = LiquidSpringAnim(250f, 0.7f, 0.001f, invalidateSelf)
    private val offsetAnim = LiquidSpringAnim(300f, 1f, 0.5f, invalidateSelf)
    private var smoothedVelocity = 0f
    private var pendingRelease = false
    private var fingerDown = false
    private var tracker: VelocityTracker? = null
    private var pointerId = MotionEvent.INVALID_POINTER_ID
    private var dragMode = false
    private var dragged = false
    private var tapIndex = -1
    private var downX = 0f
    private var downY = 0f
    private var lastX = 0f
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val maxFling = ViewConfiguration.get(context).scaledMaximumFlingVelocity.toFloat()
    private val releaseRunnable = Runnable { if (!fingerDown) releaseBall() }

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private val fillPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val strokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = dp(0.7f)
        color = 0x38FFFFFF
    }
    private val labelPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        textSize = 11.5f * resources.displayMetrics.scaledDensity
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
    }
    private val rect = RectF()
    private val ballPath = Path()
    private var normalBitmap: Bitmap? = null
    private var accentBitmap: Bitmap? = null
    private var normalCanvas: Canvas? = null
    private var accentCanvas: Canvas? = null
    private var accentShader: BitmapShader? = null
    private var contentShader: BitmapShader? = null
    private var contentBitmap: Bitmap? = null
    private var shaderAttempted = false
    private var shaderReady = false
    private var page: RuntimeShader? = null
    private var blur: RuntimeShader? = null
    private var barSource: RuntimeShader? = null
    private var barLens: RuntimeShader? = null
    private var bar: RuntimeShader? = null
    private var hiddenSource: RuntimeShader? = null
    private var hiddenLens: RuntimeShader? = null
    private var hiddenPanel: RuntimeShader? = null
    private var combined: RuntimeShader? = null
    private var ballSource: RuntimeShader? = null
    private var ballLens: RuntimeShader? = null
    private var ball: RuntimeShader? = null
    private var lightX = 0f
    private var lightY = -1f

    private var glassRetry = 0

    

    init {
        valueAnim.onTick = { _, dt ->
            val velocity = valueAnim.velocity / (tabCount - 1).coerceAtLeast(1)
            smoothedVelocity += (velocity - smoothedVelocity) * (dt * 10f).coerceIn(0f, 1f)
        }
        valueAnim.onSettle = {
            smoothedVelocity = 0f
            if (pendingRelease && !fingerDown) {
                pendingRelease = false
                releaseBall()
            }
        }
        scaleXAnim.snapTo(1f)
        scaleYAnim.snapTo(1f)
        isFocusable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
    }

    private fun dp(v: Float) = v * resources.displayMetrics.density
    private fun logicalWidth() = (width - 2 * overflowPx).coerceAtLeast(0).toFloat()
    private fun logicalHeight() = (height - 2 * overflowPx).coerceAtLeast(0).toFloat()
    private fun slotWidth() = (logicalWidth() - 2f * padPx) / tabCount.coerceAtLeast(1)
    private fun ballWidth() = slotWidth().coerceAtLeast(dp(1f))
    private fun ballHeight() = (logicalHeight() - 2f * padPx).coerceAtLeast(dp(1f))
    private fun centerY() = overflowPx + logicalHeight() / 2f
    private fun scaleX() = scaleXAnim.value / (1f - (smoothedVelocity * 0.075f).coerceIn(-0.2f, 0.2f))
    private fun scaleY() = scaleYAnim.value * (1f - (smoothedVelocity * 0.025f).coerceIn(-0.2f, 0.2f))

    private fun panelOffset(): Float {
        val fraction = (offsetAnim.value / logicalWidth().coerceAtLeast(1f)).coerceIn(-1f, 1f)
        val t = 1f - abs(fraction)
        return dp(4f) * sign(fraction) * (1f - t * t * t)
    }

    private fun centerX() = overflowPx + padPx + slotWidth() * (valueAnim.value + 0.5f) + panelOffset()

    fun setTabs(items: List<LiquidGlassTab>, selectedIndex: Int) {
        cancelGesture()
        tabs.clear()
        tabs.addAll(items)
        icons.clear()
        icons.addAll(items.map { it.icon })
        currentIndex = selectedIndex.coerceIn(0, (tabCount - 1).coerceAtLeast(0))
        valueAnim.snapTo(currentIndex.toFloat())
        contentDescription = tabs.getOrNull(currentIndex)?.title
        iconsDirty = true
        invalidate()
    }

    fun updateIcon(index: Int, icon: Drawable?) {
        val tab = tabs.getOrNull(index) ?: return
        tab.icon = icon
        icons[index] = icon
        iconsDirty = true
        invalidate()
    }

    fun tabs(): List<LiquidGlassTab> = tabs

    fun selectedIndex(): Int = currentIndex

    fun select(index: Int) {
        if (index != currentIndex) setSelectedTab(index)
    }

    var onTabClick: ((Int) -> Unit)?
        get() = onTabSelected
        set(value) { onTabSelected = value }

    private fun night(): Boolean =
        resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK == Configuration.UI_MODE_NIGHT_YES

    fun requestBackdrop() {
        if (PlayerLayoutEditor.isOpen) return
        if (released || capturing || !isAttachedToWindow || width <= 0 || height <= 0) return
        if (!isShown || windowVisibility != VISIBLE) return
        val root = rootView
        LiquidGlassBar.syncBackdropMasks(root)
        if (root === this || root.width <= 0 || root.height <= 0) return
        getLocationInWindow(location)
        root.getLocationInWindow(rootLocation)
        val pad = dp(32f)
        val x = location[0] - rootLocation[0]
        val y = location[1] - rootLocation[1]
        val region = android.graphics.Rect(x, y, x + width, y + height)
        LiquidGlassButtons.extendCapture(root, region, rootLocation)
        region.inset(-pad.roundToInt(), -pad.roundToInt())
        if (!region.intersect(0, 0, root.width, root.height)) return
        val left = region.left
        val top = region.top
        videoBackdrop.prepare(root, region)
        val scale = minOf(0.5f, kotlin.math.sqrt(600_000f / (region.width().toFloat() * region.height())))
        val target = spareSnapshot.glassTarget((region.width() * scale).roundToInt().coerceAtLeast(1),
            (region.height() * scale).roundToInt().coerceAtLeast(1))
        spareSnapshot = null
        val canvas = Canvas(target)
        canvas.scale(scale, scale)
        canvas.translate(-left.toFloat(), -top.toFloat())
        capturing = true
        try {
            videoBackdrop.drawInto { LiquidGlassButtons.drawBackdrop(root, canvas) }
            snapshotOriginX = (x - left).toFloat()
            snapshotOriginY = (y - top).toFloat()
            captureScale = scale
            spareSnapshot = snapshotBitmap
            snapshotBitmap = target
            LiquidGlassButtons.publishBackdrop(root, target, left + rootLocation[0], top + rootLocation[1], scale)
            contentBitmap = null
            contentShader = null
            invalidate()
        } catch (error: Throwable) {
            target.recycle()
            if (!captureErrorLogged) {
                captureErrorLogged = true
                LogUtil.warn("液态玻璃真实背景抓取失败: $error")
            }
        } finally {
            capturing = false
        }
    }

    fun release() {
        HistoryEditDelete.detach(this)
        released = true
        removeCallbacks(warmup)
        videoBackdrop.release()
        captureObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(captureListener)
        captureObserver = null
        removeCallbacks(releaseRunnable)
        clearTracker()
        listOf(valueAnim, pressAnim, scaleXAnim, scaleYAnim, offsetAnim).forEach { it.stop() }
        snapshotBitmap = null
        spareSnapshot = null
        contentBitmap = null
        contentShader = null
        iconsDirty = true
        normalBitmap = null
        accentBitmap = null
        normalCanvas = null
        accentCanvas = null
        accentShader = null
    }

    fun setSelectedTab(index: Int, animated: Boolean = true) {
        if (tabCount == 0) return
        val target = index.coerceIn(0, tabCount - 1)
        cancelGesture()
        currentIndex = target
        contentDescription = tabs.getOrNull(target)?.title
        if (animated) {
            valueAnim.animateTo(target.toFloat())
        } else {
            valueAnim.snapTo(target.toFloat())
        }
        invalidate()
    }

    private fun pressBall() {
        removeCallbacks(releaseRunnable)
        pressAnim.animateTo(1f)
        scaleXAnim.animateTo(78f / 56f)
        scaleYAnim.animateTo(78f / 56f)
    }

    private fun releaseBall() {
        pressAnim.animateTo(0f)
        scaleXAnim.animateTo(1f)
        scaleYAnim.animateTo(1f)
    }

    private fun select(index: Int, velocity: Float) {
        if (tabCount == 0) return
        val target = index.coerceIn(0, tabCount - 1)
        if (target != currentIndex) {
            currentIndex = target
            contentDescription = tabs[target].title
            onTabSelected?.invoke(target)
            performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        }
        pressBall()
        val flight = abs(valueAnim.value - target) > 0.001f || valueAnim.running || abs(velocity) > 0.1f
        pendingRelease = flight
        valueAnim.velocity = velocity.coerceIn(-20f, 20f)
        if (flight) {
            valueAnim.animateTo(target.toFloat())
        } else {
            valueAnim.snapTo(target.toFloat())
            postDelayed(releaseRunnable, 130L)
        }
        offsetAnim.animateTo(0f)
    }

    override fun performClick(): Boolean {
        super.performClick()
        return true
    }

    private fun clearTracker() {
        tracker?.recycle()
        tracker = null
        pointerId = MotionEvent.INVALID_POINTER_ID
        parent?.requestDisallowInterceptTouchEvent(false)
    }

    private fun cancelGesture() {
        val wasDragging = fingerDown && dragMode && dragged
        val settleAt = currentIndex
        fingerDown = false
        pendingRelease = false
        dragMode = false
        dragged = false
        tapIndex = -1
        removeCallbacks(releaseRunnable)
        clearTracker()
        valueAnim.animateTo(currentIndex.toFloat())
        offsetAnim.animateTo(0f)
        releaseBall()
        if (wasDragging) onTabDragEnd?.invoke(settleAt)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val panel = historyDock?.shape?.panel ?: return handleTabTouch(event)
        val margin = dp(6f)
        if (event.actionMasked == MotionEvent.ACTION_DOWN &&
            (event.x < panel.left - margin || event.x > panel.right + margin ||
                event.y < panel.top - margin || event.y > panel.bottom + margin)) return false
        val local = MotionEvent.obtain(event)
        val transform = android.graphics.Matrix().apply {
            setTranslate(-panel.left, -panel.top)
            postScale(logicalWidth() / panel.width().coerceAtLeast(1f),
                logicalHeight() / panel.height().coerceAtLeast(1f))
            postTranslate(overflowPx.toFloat(), overflowPx.toFloat())
        }
        return try {
            local.transform(transform)
            handleTabTouch(local)
        } finally { local.recycle() }
    }

    private fun handleTabTouch(event: MotionEvent): Boolean {
        if (tabCount == 0 || slotWidth() <= 0f) return false
        if (event.actionMasked == MotionEvent.ACTION_DOWN) {
            val margin = dp(6f)
            if (event.x < overflowPx - margin || event.x > width - overflowPx + margin ||
                abs(event.y - centerY()) > logicalHeight() / 2f + margin) return false
            clearTracker()
            pointerId = event.getPointerId(0)
            tracker = VelocityTracker.obtain().also { it.addMovement(event) }
            downX = event.x
            downY = event.y
            lastX = event.x
            fingerDown = true
            dragged = false
            pendingRelease = false
            removeCallbacks(releaseRunnable)
            dragMode = abs(event.x - centerX()) <= ballWidth() * scaleX() / 2f + margin
            tapIndex = ((event.x - overflowPx - padPx) / slotWidth()).toInt().coerceIn(0, tabCount - 1)
            if (dragMode) {
                pressBall()
                performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
            }
            parent?.requestDisallowInterceptTouchEvent(true)
            return true
        }
        if (!fingerDown) return false
        if (event.actionMasked == MotionEvent.ACTION_CANCEL ||
            (event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.getPointerId(event.actionIndex) == pointerId)) {
            cancelGesture()
            return true
        }
        val pointer = event.findPointerIndex(pointerId)
        if (pointer < 0) {
            cancelGesture()
            return true
        }
        tracker?.addMovement(event)
        val eventX = event.getX(pointer)
        val eventY = event.getY(pointer)
        when (event.actionMasked) {
            MotionEvent.ACTION_MOVE -> {
                val dx = eventX - lastX
                val moved = hypot(eventX - downX, eventY - downY)
                if (moved > touchSlop) dragged = true
                if (dragMode && dragged) {
                    valueAnim.animateTo((valueAnim.target + dx / slotWidth()).coerceIn(0f, (tabCount - 1).toFloat()))
                    offsetAnim.snapTo(offsetAnim.value + dx)
                    onTabDragProgress?.invoke(valueAnim.value.coerceIn(0f, (tabCount - 1).toFloat()))
                } else if (dragged) {
                    tapIndex = -1
                }
                lastX = eventX
            }
            MotionEvent.ACTION_UP -> {
                tracker?.computeCurrentVelocity(1000, maxFling)
                val velocity = (tracker?.getXVelocity(pointerId) ?: 0f) / slotWidth()
                fingerDown = false
                if (dragMode) {
                    val settled = if (dragged) valueAnim.target.roundToInt() else currentIndex
                    if (dragged) onTabDragEnd?.invoke(settled)
                    select(settled, if (dragged) velocity else 0f)
                } else if (!dragged && tapIndex >= 0) {
                    select(tapIndex, 0f)
                }
                if (!dragged) performClick()
                dragMode = false
                tapIndex = -1
                clearTracker()
            }
        }
        return true
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        iconsDirty = true
    }

    private fun ensureIcons(press: Float) {
        if (normalBitmap?.width != width || normalBitmap?.height != height) {
            normalBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            accentBitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            normalCanvas = Canvas(normalBitmap!!)
            accentCanvas = Canvas(accentBitmap!!)
            accentShader = BitmapShader(accentBitmap!!, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
            iconsDirty = true
        }
        val signature = (width.toLong() shl 40) xor
            (height.toLong() shl 24) xor
            ((panelOffset() * 16f).roundToInt().toLong() and 0xFFFFF) xor
            ((press * 64f).roundToInt().toLong() and 0x7F)
        val dark = night()
        if (!iconsDirty && signature == iconSignature && iconTheme == dark) return
        iconTheme = dark
        drawIcons(normalCanvas ?: return, normalColor, 1f)
        drawIcons(accentCanvas ?: return, accentColor, 1f + 0.2f * press)
        iconSignature = signature
        iconsDirty = false
    }

    private fun drawIcons(canvas: Canvas, color: Int, scale: Float) {
        canvas.drawColor(Color.TRANSPARENT, PorterDuff.Mode.CLEAR)
        val iconSize = dp(24f)
        val cy = centerY()
        for (i in tabs.indices) {
            val cx = overflowPx + padPx + slotWidth() * (i + 0.5f) + panelOffset()
            canvas.save()
            canvas.scale(scale, scale, cx, cy)
            val isShop = (tabs[i].type as? Enum<*>)?.name == "ShopMall" || tabs[i].title == "商城"
            if (isShop) drawShopIcon(canvas, cx, cy - dp(8.5f), color)
            else icons[i]?.let { drawable ->
                drawable.setColorFilter(color, PorterDuff.Mode.SRC_IN)
                val iconY = cy - dp(8.5f)
                drawable.setBounds((cx - iconSize / 2f).roundToInt(), (iconY - iconSize / 2f).roundToInt(),
                    (cx + iconSize / 2f).roundToInt(), (iconY + iconSize / 2f).roundToInt())
                drawable.draw(canvas)
            }
            labelPaint.color = color
            canvas.drawText(tabs[i].title, cx, cy + dp(3.5f) - labelPaint.fontMetrics.top, labelPaint)
            canvas.restore()
        }
    }

    internal fun drawShopIcon(canvas: Canvas, cx: Float, cy: Float, color: Int) {
        shopPaint.color = color
        shopPaint.alpha = (Color.alpha(color) * 0.38f).roundToInt()
        val unit = dp(1f)
        val left = cx - 8f * unit
        val top = cy - 4f * unit
        shopBounds.set(left, top, cx + 8f * unit, cy + 9f * unit)
        canvas.drawRoundRect(shopBounds, 2f * unit, 2f * unit, shopPaint)
        shopPaint.style = Paint.Style.STROKE
        shopPaint.strokeWidth = 2.2f * unit
        shopBounds.set(cx - 3.8f * unit, cy - 9f * unit, cx + 3.8f * unit, cy + 0.5f * unit)
        canvas.drawArc(shopBounds, 180f, 180f, false, shopPaint)
        shopPaint.style = Paint.Style.FILL
    }

    private val shopBounds = android.graphics.RectF()

    private val shopPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
        strokeCap = Paint.Cap.ROUND
    }

    private var warmStep = 0
    private val warmup = object : Runnable {
        override fun run() {
            if (released || !isAttachedToWindow || !Hooks.gAppForeground || !Hooks.gMasterOn ||
                !LiquidGlassBar.enabled || visibility == VISIBLE || shaderAttempted) return
            if (Build.VERSION.SDK_INT >= 33) prepareShaders(incremental = true)
            if (Build.VERSION.SDK_INT >= 33 && !shaderAttempted) postDelayed(this, 16L)
            else if (width > 0 && height > 0 && tabCount > 0) ensureIcons(0f)
        }
    }

    private fun ensureShaders() {
        if (!shaderAttempted && Build.VERSION.SDK_INT >= 33) prepareShaders(incremental = false)
    }

    private fun prepareShaders(incremental: Boolean) {
        try {
            do {
                when (warmStep++) {
                    0 -> page = RuntimeShader(LiquidGlassShaders.PAGE)
                    1 -> blur = RuntimeShader(LiquidGlassShaders.BLUR)
                    2 -> barSource = RuntimeShader(LiquidGlassShaders.MAPPED_SOURCE)
                    3 -> barLens = RuntimeShader(LiquidGlassShaders.LENS)
                    4 -> bar = RuntimeShader(LiquidGlassShaders.PANEL)
                    5 -> hiddenSource = RuntimeShader(LiquidGlassShaders.MAPPED_SOURCE)
                    6 -> hiddenLens = RuntimeShader(LiquidGlassShaders.LENS)
                    7 -> hiddenPanel = RuntimeShader(LiquidGlassShaders.PANEL)
                    8 -> combined = RuntimeShader(LiquidGlassShaders.COMBINED)
                    9 -> ballSource = RuntimeShader(LiquidGlassShaders.MAPPED_SOURCE)
                    10 -> ballLens = RuntimeShader(LiquidGlassShaders.LENS_DISPERSION)
                    11 -> {
                        ball = RuntimeShader(LiquidGlassShaders.BALL)
                        shaderReady = true
                        shaderAttempted = true
                    }
                }
            } while (!incremental && !shaderAttempted)
        } catch (e: Exception) {
            shaderAttempted = true
            LogUtil.warn("液态玻璃着色器初始化失败: $e")
        }
    }

    private fun configureMap(shader: RuntimeShader, source: Shader, cx: Float, cy: Float,
                             halfX: Float, halfY: Float, sx: Float, sy: Float) {
        shader.setInputShader("uSource", source)
        shader.setFloatUniform("uOrigin", cx, cy)
        shader.setFloatUniform("uPivot", halfX, halfY)
        shader.setFloatUniform("uScale", sx, sy)
    }

    private fun configureLens(shader: RuntimeShader, source: Shader, halfX: Float, halfY: Float,
                              height: Float, amount: Float, depth: Boolean, dispersion: Boolean) {
        val radius = minOf(halfX, halfY)
        shader.setInputShader("content", source)
        shader.setFloatUniform("size", halfX * 2f, halfY * 2f)
        shader.setFloatUniform("offset", 0f, 0f)
        shader.setFloatUniform("cornerRadii", radius, radius, radius, radius)
        shader.setFloatUniform("refractionHeight", height.coerceAtLeast(0.001f))
        shader.setFloatUniform("refractionAmount", -amount)
        shader.setFloatUniform("depthEffect", if (depth) 1f else 0f)
        if (dispersion) shader.setFloatUniform("chromaticAberration", 0.5f)
    }

    private fun setLight(shader: RuntimeShader, degrees: Float) {
        val a = degrees * Math.PI.toFloat() / 180f
        shader.setFloatUniform(
            "uLight",
            cos(a) * lightX - sin(a) * lightY,
            sin(a) * lightX + cos(a) * lightY
        )
    }

    private fun configurePanel(shader: RuntimeShader, lens: Shader, cx: Float, cy: Float,
                               halfX: Float, halfY: Float, scale: Float, highlight: Float) {
        shader.setInputShader("uLens", lens)
        shader.setFloatUniform("uCenter", cx, cy)
        shader.setFloatUniform("uHalfSize", halfX, halfY)
        shader.setFloatUniform("uScale", scale, scale)
        shader.setFloatUniform("uRadius", minOf(halfX, halfY))
        shader.setFloatUniform("uPixelScale", dp(1f))
        val tint = if (night()) {
            floatArrayOf(0.30f, 0.32f, 0.37f, 0.22f)
        } else {
            floatArrayOf(0.82f, 0.86f, 0.92f, 0.14f)
        }
        shader.setFloatUniform("uTint", tint[0], tint[1], tint[2], tint[3])
        shader.setFloatUniform("uHighlight", highlight + if (night()) 0.035f else 0.08f)
        setLight(shader, -45f)
    }

    internal fun historyPanelBounds(out: RectF) {
        val press = pressAnim.value.coerceIn(0f, 1f)
        val scale = 1f + dp(16f) / logicalWidth().coerceAtLeast(1f) * press
        val halfW = logicalWidth() * scale * 0.5f
        val halfH = logicalHeight() * scale * 0.5f
        val cx = overflowPx + logicalWidth() * 0.5f + panelOffset()
        out.set(cx - halfW, centerY() - halfH, cx + halfW, centerY() + halfH)
    }

    private fun historyScaleX(panel: RectF) = panel.width() / logicalWidth().coerceAtLeast(1f)
    private fun historyScaleY(panel: RectF) = panel.height() / logicalHeight().coerceAtLeast(1f)

    private fun configurePage(bitmap: Bitmap, foreground: RectF? = null): RuntimeShader? {
        val page = page ?: return null
        val blur = blur ?: return null
        if (contentBitmap !== bitmap || contentShader == null) {
            contentBitmap = bitmap
            contentShader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        }
        page.setInputShader("uContent", contentShader!!)
        page.setFloatUniform("uOrigin", snapshotOriginX, snapshotOriginY)
        page.setFloatUniform("uScale", captureScale)
        page.setFloatUniform("uPad", 0f, 0f)
        val sample = if (foreground == null) page else {
            val mapped = historyPage ?: RuntimeShader(LiquidGlassShaders.MAPPED_SOURCE).also { historyPage = it }
            configureMap(mapped, page, foreground.left, foreground.top, overflowPx.toFloat(), overflowPx.toFloat(),
                historyScaleX(foreground), historyScaleY(foreground))
            mapped
        }
        blur.setInputShader("uSource", sample)
        blur.setFloatUniform("uRadius", dp(1.5f))
        return sample
    }

    private fun configureBar(press: Float, bounds: RectF? = null): RuntimeShader? {
        val blur = blur ?: return null
        val source = barSource ?: return null
        val lens = barLens ?: return null
        val panel = bar ?: return null
        val halfW = (bounds?.width() ?: logicalWidth()) * 0.5f
        val halfH = (bounds?.height() ?: logicalHeight()) * 0.5f
        val cx = bounds?.centerX() ?: (overflowPx + halfW + panelOffset())
        val cy = bounds?.centerY() ?: centerY()
        val scale = if (bounds != null) 1f else 1f + dp(16f) / logicalWidth().coerceAtLeast(1f) * press
        configureMap(source, blur, cx, cy, halfW, halfH, scale, scale)
        configureLens(lens, source, halfW, halfH, dp(24f), dp(24f), false, false)
        configurePanel(panel, lens, cx, cy, halfW, halfH, scale, 0.16f)
        return panel
    }

    internal fun drawHistorySurface(canvas: Canvas, shape: HistoryDockShape) {
        val bitmap = snapshotBitmap?.takeUnless { it.isRecycled }
        val p = historyPaint
        p.style = Paint.Style.FILL
        p.color = Color.WHITE
        p.shader = null
        if (bitmap != null && Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated && !historyShaderFailed) {
            try {
                ensureShaders()
                lightX = LiquidGravityLight.x
                lightY = LiquidGravityLight.y
                checkNotNull(configurePage(bitmap))
                val original = configureBar(pressAnim.value.coerceIn(0f, 1f), shape.panel)
                    ?: throw IllegalStateException("Glass panel shader unavailable")
                val shader = historyShader ?: RuntimeShader(LiquidGlassShaders.HISTORY_DOCK).also { historyShader = it }
                shader.setInputShader("uOriginal", original)
                shader.setFloatUniform("uMorph", kotlin.math.sin(Math.PI.toFloat() * shape.progress).coerceAtLeast(0f))
                shader.setInputShader("uContent", BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP))
                shader.setFloatUniform("uOrigin", snapshotOriginX, snapshotOriginY)
                shader.setFloatUniform("uScale", captureScale)
                shader.setFloatUniform("uPanel", shape.panel.left, shape.panel.top, shape.panel.right, shape.panel.bottom)
                shader.setFloatUniform("uBud", shape.bud.centerX(), shape.bud.centerY(), shape.bud.width() * 0.5f,
                    shape.bud.height() * 0.5f)
                shader.setFloatUniform("uMerge", shape.neckHalf)
                shader.setFloatUniform("uPixelScale", dp(1f))
                shader.setFloatUniform("uDark", if (night()) 1f else 0f)
                p.shader = shader
                canvas.drawPath(shape.path, p)
            } catch (error: Exception) {
                historyShaderFailed = true
                p.shader = null
                LogUtil.warn("历史分裂玻璃折射降级: $error")
            }
        }
        if (p.shader == null) {
            if (bitmap != null) {
                historyMatrix.setScale(1f / captureScale, 1f / captureScale)
                historyMatrix.postTranslate(-snapshotOriginX, -snapshotOriginY)
                p.shader = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
                    setLocalMatrix(historyMatrix)
                }
            } else p.color = 0x30FFFFFF
            canvas.drawPath(shape.path, p)
        }
        if (p.shader == null || !canvas.isHardwareAccelerated) {
            p.shader = null
            p.style = Paint.Style.STROKE
            p.strokeWidth = dp(0.8f)
            p.color = 0x60FFFFFF
            canvas.drawPath(shape.path, p)
            p.style = Paint.Style.FILL
        }
        p.shader = null
    }

    internal fun drawHistoryForeground(canvas: Canvas, shape: HistoryDockShape) {
        if (tabCount == 0 || capturing) return
        val saved = canvas.save()
        canvas.translate(shape.panel.left, shape.panel.top)
        canvas.scale(historyScaleX(shape.panel), historyScaleY(shape.panel))
        canvas.translate(-overflowPx.toFloat(), -overflowPx.toFloat())
        try {
            drawHistoryForeground(canvas, shape.panel)
        } finally {
            canvas.restoreToCount(saved)
        }
    }

    private fun drawHistoryForeground(canvas: Canvas, panel: RectF) {
        lightX = LiquidGravityLight.x
        lightY = LiquidGravityLight.y
        val press = pressAnim.value.coerceIn(0f, 1f)
        ensureIcons(press)
        ensureShaders()
        if (shaderReady && canvas.isHardwareAccelerated) {
            try {
                if (drawGlass(canvas, press, panel)) return
            } catch (error: Exception) {
                paint.shader = null
                shaderReady = false
                LogUtil.warn("历史分裂底栏前景降级: $error")
            }
        }
        normalBitmap?.let { canvas.drawBitmap(it, 0f, 0f, paint) }
        drawSelectedIndicator(canvas, press)
    }

    private fun drawGlass(canvas: Canvas, press: Float, foreground: RectF? = null): Boolean {
        val bitmap = snapshotBitmap ?: return false
        val accent = accentShader ?: return false
        val page = configurePage(bitmap, foreground) ?: return false
        val blur = blur ?: return false
        val hiddenSource = hiddenSource ?: return false
        val hiddenLens = hiddenLens ?: return false
        val hiddenPanel = hiddenPanel ?: return false
        val combined = combined ?: return false
        val ballSource = ballSource ?: return false
        val ballLens = ballLens ?: return false
        val ball = ball ?: return false
        val halfW = logicalWidth() / 2f
        val halfH = logicalHeight() / 2f
        val cx = overflowPx + halfW + panelOffset()
        val cy = centerY()
        val ballX = centerX()
        val ballHalfX = ballWidth() / 2f
        val ballHalfY = ballHeight() / 2f
        val sx = scaleX().coerceAtLeast(0.1f)
        val sy = scaleY().coerceAtLeast(0.1f)

        configureMap(hiddenSource, blur, cx, cy, halfW - padPx, halfH - padPx, 1f, 1f)
        configureLens(hiddenLens, hiddenSource, halfW - padPx, halfH - padPx,
            dp(24f), dp(24f), false, false)
        configurePanel(hiddenPanel, hiddenLens, cx, cy, halfW - padPx, halfH - padPx, 1f, 0f)
        combined.setInputShader("uPage", page)
        combined.setInputShader("uPanel", hiddenPanel)
        combined.setInputShader("uAccentIcons", accent)
        combined.setFloatUniform("uIconOffset", 0f, 0f)

        configureMap(ballSource, combined, ballX, cy, ballHalfX, ballHalfY, sx, sy)
        configureLens(ballLens, ballSource, ballHalfX, ballHalfY, dp(10f) * press,
            dp(14f) * press, true, true)
        ball.setInputShader("uLens", ballLens)
        ball.setFloatUniform("uCenter", ballX, cy)
        ball.setFloatUniform("uHalfSize", ballHalfX, ballHalfY)
        ball.setFloatUniform("uScale", sx, sy)
        ball.setFloatUniform("uRadius", minOf(ballHalfX, ballHalfY))
        ball.setFloatUniform("uPixelScale", dp(1f))
        ball.setFloatUniform("uPress", press)
        setLight(ball, 90f)

        if (foreground == null) {
            paint.shader = configureBar(press) ?: return false
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null
        }
        normalBitmap?.let { canvas.drawBitmap(it, 0f, 0f, paint) }
        paint.shader = ball
        canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
        paint.shader = null
        return true
    }

    private fun drawSelectedIndicator(canvas: Canvas, press: Float) {
        val cy = centerY()
        val bx = centerX()
        val halfX = ballWidth() / 2f
        val halfY = ballHeight() / 2f
        val radius = minOf(halfX, halfY)
        ballPath.reset()
        rect.set(-halfX, -halfY, halfX, halfY)
        ballPath.addRoundRect(rect, radius, radius, Path.Direction.CW)
        val matrix = android.graphics.Matrix()
        matrix.setScale(scaleX(), scaleY())
        matrix.postTranslate(bx, cy)
        ballPath.transform(matrix)
        canvas.save()
        canvas.clipPath(ballPath)
        fillPaint.color = if (night()) 0xFF3B3B3D.toInt() else 0xFFD7DCE5.toInt()
        canvas.drawPath(ballPath, fillPaint)
        accentBitmap?.let { canvas.drawBitmap(it, 0f, 0f, paint) }
        canvas.restore()
        canvas.drawPath(ballPath, strokePaint)
    }

    private fun drawFallback(canvas: Canvas, press: Float) {
        val cy = centerY()
        val cx = overflowPx + logicalWidth() / 2f + panelOffset()
        val panelScale = 1f + dp(16f) / logicalWidth() * press
        val hw = logicalWidth() / 2f * panelScale
        val hh = logicalHeight() / 2f * panelScale
        rect.set(cx - hw, cy - hh, cx + hw, cy + hh)
        fillPaint.color = if (night()) 0xB82A2D33.toInt() else 0xC9F1F3F7.toInt()
        canvas.drawRoundRect(rect, hh, hh, fillPaint)
        canvas.drawRoundRect(rect, hh, hh, strokePaint)
        normalBitmap?.let { canvas.drawBitmap(it, 0f, 0f, paint) }
        drawSelectedIndicator(canvas, press)
    }

    override fun draw(canvas: Canvas) {
        if (!capturing) super.draw(canvas)
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (tabCount == 0 || logicalWidth() <= 0f || logicalHeight() <= 0f) return
        if (historyDock?.let { it.parent === parent && it.visibility == VISIBLE && it.alpha > 0f } == true) return
        lightX = LiquidGravityLight.x
        lightY = LiquidGravityLight.y
        val press = pressAnim.value.coerceIn(0f, 1f)
        ensureIcons(press)
        ensureShaders()
        if (shaderReady && canvas.isHardwareAccelerated) {
            try {
                if (drawGlass(canvas, press)) {
                    glassRetry = 0
                    return
                }
            } catch (e: Exception) {
                paint.shader = null
                shaderReady = false
                LogUtil.warn("液态玻璃着色器绘制失败: $e")
            }
        }
        drawFallback(canvas, press)
        if (shaderReady && glassRetry < GLASS_RETRY_FRAMES) {
            glassRetry++
            postInvalidateOnAnimation()
        }
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        LiquidGravityLight.attach(context, this)
        released = false
        if (!shaderAttempted) postDelayed(warmup, 48L)
        captureObserver = viewTreeObserver.also { it.addOnPreDrawListener(captureListener) }
    }

    override fun onDetachedFromWindow() {
        captureObserver?.takeIf { it.isAlive }?.removeOnPreDrawListener(captureListener)
        captureObserver = null
        LiquidGravityLight.detach(this)
        removeCallbacks(releaseRunnable)
        fingerDown = false
        pendingRelease = false
        clearTracker()
        valueAnim.snapTo(currentIndex.toFloat())
        pressAnim.snapTo(0f)
        scaleXAnim.snapTo(1f)
        scaleYAnim.snapTo(1f)
        offsetAnim.snapTo(0f)
        smoothedVelocity = 0f
        release()
        super.onDetachedFromWindow()
    }

    private companion object {

        const val GLASS_RETRY_FRAMES = 60
    }
}
