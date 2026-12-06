package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Paint
import android.graphics.Shader
import android.graphics.drawable.GradientDrawable
import android.text.Editable
import android.text.TextWatcher
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import java.util.Locale

internal class SolidColorPicker(ctx: Context, private val palette: PanelPalette, initial: Int,
    private val changed: (Int) -> Unit) : LinearLayout(ctx) {
    private val hsv = FloatArray(3).also { Color.colorToHSV(initial, it) }
    private var updating = false
    private val swatch = TextView(ctx).apply { gravity = android.view.Gravity.CENTER; minimumHeight = PanelUi.dp(ctx, 56f) }
    internal val hex = EditText(ctx).apply {
        tag = "solid_color_hex"
        isSingleLine = true
        textSize = 16f
        setTextColor(palette.text)
        setHintTextColor(palette.textSecondary)
        hint = "#RRGGBB"
        contentDescription = "颜色代码，六位十六进制"
        inputType = android.text.InputType.TYPE_CLASS_TEXT or android.text.InputType.TYPE_TEXT_FLAG_CAP_CHARACTERS
        minimumHeight = PanelUi.dp(ctx, 48f)
    }
    internal val plane = ColorPlane(ctx)
    private val hue: SeekBar
    private val saturation: SeekBar
    private val brightness: SeekBar
    val color: Int get() = Color.HSVToColor(hsv)

    init {
        orientation = VERTICAL
        addView(PanelUi.text(ctx, "拖动色板选颜色，滑动色相条切换色系", 12f, palette.textSecondary))
        addView(swatch, LayoutParams(LayoutParams.MATCH_PARENT, PanelUi.dp(ctx, 56f)).apply { topMargin = PanelUi.dp(ctx, 12f) })
        addView(plane, LayoutParams(LayoutParams.MATCH_PARENT, PanelUi.dp(ctx, 180f)).apply { topMargin = PanelUi.dp(ctx, 12f) })
        fun slider(label: String, maximum: Int, action: (Int) -> Unit): SeekBar {
            addView(PanelUi.text(ctx, label, 12f, palette.textSecondary).apply { setPadding(0, PanelUi.dp(ctx, 10f), 0, 0) })
            return SeekBar(ctx).apply {
                tag = "solid_color_$label"
                contentDescription = label
                max = maximum
                minimumHeight = PanelUi.dp(ctx, 48f)
                progressTintList = android.content.res.ColorStateList.valueOf(palette.accent)
                thumbTintList = android.content.res.ColorStateList.valueOf(palette.accent)
                setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                    override fun onProgressChanged(bar: SeekBar?, value: Int, fromUser: Boolean) {
                        if (!updating && fromUser) { action(value); publish() }
                    }
                    override fun onStartTrackingTouch(bar: SeekBar?) {}
                    override fun onStopTrackingTouch(bar: SeekBar?) {}
                })
                addView(this, LayoutParams(LayoutParams.MATCH_PARENT, PanelUi.dp(ctx, 48f)))
            }
        }
        hue = slider("色相", 359) { hsv[0] = it.toFloat() }
        hue.background = GradientDrawable(GradientDrawable.Orientation.LEFT_RIGHT,
            intArrayOf(Color.RED, Color.YELLOW, Color.GREEN, Color.CYAN, Color.BLUE, Color.MAGENTA, Color.RED)).apply {
            cornerRadius = PanelUi.dp(ctx, 12f).toFloat()
        }
        saturation = slider("饱和度", 100) { hsv[1] = it / 100f }
        brightness = slider("明度", 100) { hsv[2] = it / 100f }
        addView(PanelUi.text(ctx, "颜色代码", 12f, palette.textSecondary))
        addView(hex, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT))
        hex.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(text: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(text: CharSequence?, start: Int, before: Int, count: Int) {
                if (updating) return
                val value = text?.toString().orEmpty().removePrefix("#")
                if (!value.matches(Regex("[0-9a-fA-F]{6}"))) {
                    hex.error = "请输入六位颜色代码，例如 #202020"
                    return
                }
                hex.error = null
                Color.colorToHSV(Color.parseColor("#$value"), hsv)
                publish(false)
            }
            override fun afterTextChanged(text: Editable?) {}
        })
        val presets = LinearLayout(ctx)
        for ((label, value) in listOf("纯黑" to Color.BLACK, "深灰" to 0xff202020.toInt(), "纯白" to Color.WHITE)) {
            presets.addView(PanelUi.text(ctx, label, 13f, palette.text, true).apply {
                gravity = android.view.Gravity.CENTER
                minimumHeight = PanelUi.dp(ctx, 48f)
                background = PanelUi.ripple(ctx, palette.surfaceAlt, 12f, palette)
                setOnClickListener { Color.colorToHSV(value, hsv); publish() }
            }, LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f).apply { marginEnd = PanelUi.dp(ctx, 8f) })
        }
        addView(presets, LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT).apply { topMargin = PanelUi.dp(ctx, 12f) })
        update()
    }

    private fun update(updateHex: Boolean = true) {
        updating = true
        try {
            hue.progress = hsv[0].toInt()
            saturation.progress = (hsv[1] * 100).toInt()
            brightness.progress = (hsv[2] * 100).toInt()
            val code = String.format(Locale.US, "#%06X", color and 0xffffff)
            swatch.text = code
            swatch.contentDescription = "当前颜色 $code"
            swatch.background = PanelUi.background(context, color, 12f, palette.divider)
            val light = Color.red(color) * 0.299 + Color.green(color) * 0.587 + Color.blue(color) * 0.114
            swatch.setTextColor(if (light > 150) Color.BLACK else Color.WHITE)
            if (updateHex) {
                hex.error = null
                if (hex.text.toString() != code) { hex.setText(code); hex.setSelection(code.length) }
            }
            plane.invalidate()
        } finally { updating = false }
    }

    private fun publish(updateHex: Boolean = true) { update(updateHex); changed(color) }

    internal inner class ColorPlane(ctx: Context) : View(ctx) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
        private var hueShader: Shader? = null
        private var shadeShader: Shader? = null
        private var lastHue = Float.NaN
        init {
            tag = "solid_color_plane"
            contentDescription = "颜色板，横向饱和度、纵向明度；也可使用下方滑块调节"
            isClickable = true
            isFocusable = true
        }
        override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
            lastHue = Float.NaN
            shadeShader = LinearGradient(0f, 0f, 0f, h.coerceAtLeast(1).toFloat(), Color.TRANSPARENT, Color.BLACK, Shader.TileMode.CLAMP)
        }
        override fun onDraw(canvas: Canvas) {
            if (lastHue != hsv[0]) {
                hueShader = LinearGradient(0f, 0f, width.coerceAtLeast(1).toFloat(), 0f, Color.WHITE,
                    Color.HSVToColor(floatArrayOf(hsv[0], 1f, 1f)), Shader.TileMode.CLAMP)
                lastHue = hsv[0]
            }
            paint.style = Paint.Style.FILL
            paint.shader = hueShader
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = shadeShader
            canvas.drawRect(0f, 0f, width.toFloat(), height.toFloat(), paint)
            paint.shader = null
            paint.style = Paint.Style.STROKE
            paint.strokeWidth = PanelUi.dp(context, 3f).toFloat()
            paint.color = Color.BLACK
            val x = hsv[1] * width
            val y = (1f - hsv[2]) * height
            canvas.drawCircle(x, y, PanelUi.dp(context, 8f).toFloat(), paint)
            paint.strokeWidth = PanelUi.dp(context, 2f).toFloat()
            paint.color = Color.WHITE
            canvas.drawCircle(x, y, PanelUi.dp(context, 6f).toFloat(), paint)
        }
        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (event.actionMasked == MotionEvent.ACTION_CANCEL) {
                parent?.requestDisallowInterceptTouchEvent(false)
                return true
            }
            if (event.actionMasked !in listOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE, MotionEvent.ACTION_UP)) return true
            parent?.requestDisallowInterceptTouchEvent(true)
            hsv[1] = (event.x / width.coerceAtLeast(1)).coerceIn(0f, 1f)
            hsv[2] = 1f - (event.y / height.coerceAtLeast(1)).coerceIn(0f, 1f)
            publish()
            if (event.actionMasked == MotionEvent.ACTION_UP) { performClick(); parent?.requestDisallowInterceptTouchEvent(false) }
            return true
        }
        override fun performClick(): Boolean { super.performClick(); return true }
    }
}
