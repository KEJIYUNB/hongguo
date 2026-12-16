package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Rect
import android.text.Editable
import android.text.InputFilter
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.ViewGroup.LayoutParams.WRAP_CONTENT
import android.view.accessibility.AccessibilityNodeInfo
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.LinearLayout.LayoutParams

internal class PanelSearch(private val sheet: PanelSheet, private val p: PanelPalette) {
    private val ctx = sheet.context
    private fun dp(size: Int) = PanelUi.dp(ctx, size.toFloat())
    private class Target(val section: PanelSection, val row: View)
    private val targets = linkedMapOf<PanelSearchIndex.Item, Target>()
    val menu = LinearLayout(ctx).apply { orientation = LinearLayout.VERTICAL }
    private val results = LinearLayout(ctx).apply {
        orientation = LinearLayout.VERTICAL
        visibility = View.GONE
    }
    private var previousScroll = 0
    private var revision = 0
    private var clearHighlight: Runnable? = null
    private val input = EditText(ctx).apply {
        hint = "搜索功能，如倍速、睡眠"
        contentDescription = "搜索模块设置"
        textSize = 14f
        setTextColor(p.text)
        setHintTextColor(p.textSecondary)
        setSingleLine(true)
        inputType = InputType.TYPE_CLASS_TEXT
        imeOptions = EditorInfo.IME_ACTION_SEARCH or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING
        filters = arrayOf(InputFilter.LengthFilter(80))
        background = null
        setPadding(0, dp(8), dp(4), dp(8))
        minHeight = dp(48)
        isSaveEnabled = false
        importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO
    }
    private val clear = PanelUi.text(ctx, "清空", 13f, p.text, true).apply {
        contentDescription = "清空搜索"
        gravity = Gravity.CENTER
        background = PanelUi.ripple(ctx, Color.TRANSPARENT, 14f, p)
        visibility = View.GONE
        isFocusable = true
        setOnClickListener { exit() }
    }

    init {
        sheet.isFocusableInTouchMode = true
        sheet.requestFocus()
        val bar = LinearLayout(ctx).apply {
            gravity = Gravity.CENTER_VERTICAL
            background = PanelUi.background(ctx, p.surface, 15f, p.divider)
            addView(SearchIcon(ctx, p.textSecondary), LayoutParams(dp(40), dp(48)))
            addView(input, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(clear, LayoutParams(dp(56), dp(48)))
        }
        sheet.addView(bar, 1, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply {
            setMargins(dp(16), dp(10), dp(16), 0)
        })
        sheet.content.addView(menu, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        sheet.content.addView(results, LayoutParams(MATCH_PARENT, WRAP_CONTENT))
        sheet.addOnLayoutChangeListener { _, _, top, _, bottom, _, _, _, _ ->
            sheet.heading.visibility = if (bottom - top < dp(405)) View.GONE else View.VISIBLE
        }
        input.setOnFocusChangeListener { _, focused ->
            bar.background = PanelUi.background(ctx, p.surface, 15f, if (focused) p.accent else p.divider)
        }
        input.setOnEditorActionListener { _, action, _ ->
            if (action != EditorInfo.IME_ACTION_SEARCH) false else {
                dismissKeyboard()
                true
            }
        }
        input.addTextChangedListener(object : TextWatcher {
            override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) {}
            override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) {}
            override fun afterTextChanged(s: Editable?) { update(s?.toString().orEmpty()) }
        })
    }

    fun add(section: PanelSection, row: View, title: String, description: String) {
        targets[PanelSearchIndex.Item(title, section.title, description)] = Target(section, row)
    }

    fun onKey(key: Int, event: KeyEvent): Boolean {
        if ((key != KeyEvent.KEYCODE_BACK && key != KeyEvent.KEYCODE_ESCAPE) || input.text.isEmpty()) return false
        if (event.action == KeyEvent.ACTION_UP && !event.isCanceled) exit()
        return true
    }

    private fun dismissKeyboard() {
        ctx.getSystemService(InputMethodManager::class.java)?.hideSoftInputFromWindow(input.windowToken, 0)
        sheet.requestFocus()
    }

    private fun exit() {
        dismissKeyboard()
        input.text.clear()
    }

    private fun update(raw: String) {
        val current = ++revision
        clear.visibility = if (raw.isEmpty()) View.GONE else View.VISIBLE
        val searching = raw.isNotBlank()
        val wasSearching = results.visibility == View.VISIBLE
        if (searching && !wasSearching) previousScroll = sheet.scroll.scrollY
        results.removeAllViews()
        menu.visibility = if (searching) View.GONE else View.VISIBLE
        results.visibility = if (searching) View.VISIBLE else View.GONE
        if (!searching) {
            if (wasSearching) afterLayout(current) { sheet.scroll.scrollTo(0, previousScroll) }
            return
        }
        sheet.scroll.scrollTo(0, 0)
        val found = PanelSearchIndex.search(targets.keys.toList(), raw)
        if (found.matches.isEmpty()) {
            heading("没有找到相关设置，试试这些关键词")
            for (word in listOf("播放", "进度条", "侧边栏", "睡眠").filter {
                PanelSearchIndex.search(targets.keys.toList(), it).matches.isNotEmpty()
            }) {
                val suggestion = PanelUi.text(ctx, word, 14f, p.text).apply {
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(dp(14), 0, dp(14), 0)
                    minimumHeight = dp(48)
                    isFocusable = true
                    background = PanelUi.ripple(ctx, p.surface, 14f, p)
                    setOnClickListener { input.setText(word); input.setSelection(word.length) }
                }
                results.addView(suggestion, rowParams())
            }
            return
        }
        heading("找到 ${found.matches.size} 项 · 点按定位到设置")
        found.matches.forEach(::result)
        if (found.suggestions.isNotEmpty()) {
            heading("你可能还想找")
            found.suggestions.forEach(::result)
        }
    }

    private fun rowParams() = LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(6) }

    private fun heading(label: String) {
        results.addView(PanelUi.text(ctx, label, 12f, p.textSecondary, true).apply {
            isAccessibilityHeading = true
            accessibilityLiveRegion = View.ACCESSIBILITY_LIVE_REGION_POLITE
            setPadding(dp(4), if (results.childCount == 0) 0 else dp(14), dp(4), dp(3))
        })
    }

    private fun result(item: PanelSearchIndex.Item) {
        val target = targets.getValue(item)
        val title = PanelUi.text(ctx, item.label, 14.5f, p.text, true)
        val category = PanelUi.text(ctx, target.section.title, 12f, p.textSecondary)
        val labels = LinearLayout(ctx).apply {
            orientation = LinearLayout.VERTICAL
            addView(title)
            addView(category, LayoutParams(MATCH_PARENT, WRAP_CONTENT).apply { topMargin = dp(4) })
        }
        val entry = LinearLayout(ctx).apply {
            minimumHeight = dp(60)
            gravity = Gravity.CENTER_VERTICAL
            background = PanelUi.ripple(ctx, p.surface, 14f, p)
            setPadding(dp(14), dp(10), dp(10), dp(10))
            addView(labels, LayoutParams(0, WRAP_CONTENT, 1f))
            addView(PanelGlyph(ctx, p.textSecondary).apply {
                rotation = -90f
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LayoutParams(dp(24), dp(24)))
            isFocusable = true
            contentDescription = "定位到${target.section.title}中的${item.label}"
            setOnClickListener { locate(target) }
        }
        results.addView(entry, rowParams())
    }

    private fun afterLayout(current: Int, action: () -> Unit) {
        sheet.scroll.addOnLayoutChangeListener(object : View.OnLayoutChangeListener {
            override fun onLayoutChange(view: View, l: Int, t: Int, r: Int, b: Int, ol: Int, ot: Int, or: Int, ob: Int) {
                view.removeOnLayoutChangeListener(this)
                if (current == revision) action()
            }
        })
        sheet.scroll.requestLayout()
    }

    private fun locate(target: Target) {
        exit()
        target.section.revealForSearch()
        afterLayout(++revision) {
            val row = target.row
            val bounds = Rect(0, 0, row.width, row.height)
            sheet.scroll.offsetDescendantRectToMyCoords(row, bounds)
            sheet.scroll.scrollTo(0, bounds.top - sheet.scroll.paddingTop - dp(8))
            clearHighlight?.run()
            val ring = PanelUi.background(ctx, Color.TRANSPARENT, 14f, p.accent)
            val previous = row.foreground
            row.foreground = ring
            val restore = Runnable { if (row.foreground === ring) row.foreground = previous }
            clearHighlight = restore
            row.postDelayed(restore, 1600L)
            row.performAccessibilityAction(AccessibilityNodeInfo.ACTION_ACCESSIBILITY_FOCUS, null)
        }
    }
}

private class SearchIcon(ctx: Context, color: Int) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density * 1.8f
        strokeCap = Paint.Cap.ROUND
    }
    override fun onDraw(canvas: Canvas) {
        val u = resources.displayMetrics.density
        val x = width / 2f
        val y = height / 2f
        canvas.drawCircle(x - u, y - u, 6.5f * u, paint)
        canvas.drawLine(x + 4f * u, y + 4f * u, x + 8.5f * u, y + 8.5f * u, paint)
    }
}
