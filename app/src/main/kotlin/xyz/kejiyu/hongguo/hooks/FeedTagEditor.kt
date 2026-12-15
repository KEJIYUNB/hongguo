package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.text.Editable
import android.text.InputType
import android.text.TextWatcher
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

/** Add-with-plus and delete-each-row editor; bulk input uses pipes and diagnostics stay read-only below. */
internal object FeedTagEditor {
    private const val MAX_TAGS = 80

    private fun parse(raw: String): List<String> = FeedTagPolicy.parseInput(raw)

    private fun diagnostics(): String {
        val s = FeedFilterDiagnostics.snapshot()
        val matched = FeedTagRegistry.tagsMatched.get()
        val unknown = FeedTagRegistry.tagsUnknown.get()
        return "当前屏蔽标签：${Hooks.gBlockedFeedTags.size} 个\n" +
            "推荐流检查 ${s.evaluated} 次：个人 ${s.blockedPugc}，直播 ${s.blockedLive}，视频类型 ${s.blockedType}，标签 ${s.blockedTag}\n" +
            "进入题材规则的卡片 ${FeedTagRegistry.tagsLookedUp.get()} 张：有分类证据 ${matched}，未读到分类 ${unknown}\n" +
            "读到原生分类条目：分类表 ${FeedTagRegistry.schemaLabelsRead.get()}，官方反馈选项 ${FeedTagRegistry.selectionLabelsRead.get()}"
    }

    private fun observedText(): String {
        val labels = FeedTagRegistry.observedLabels()
        if (labels.isEmpty()) return "本次实际读到的原生题材：暂无（需题材开关和屏蔽名单均生效，并有卡片进入题材规则检查）"
        val shown = labels.take(30).joinToString("、") { "${it.label} ${it.count}" }
        return "本次实际读到的原生题材（次数）：$shown" +
            if (labels.size > 30) "\n另有 ${labels.size - 30} 种未展开" else ""
    }

    fun show(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "推荐标签过滤", "添加过滤词 · 搜索并逐条移除 · 精确同名匹配")
            sheet.tag = "KEJIYU_FEED_TAG_EDITOR"
            val body = sheet.content
            val pad = Hooks.dp(act, 4f)
            val selected = LinkedHashSet(Hooks.gBlockedFeedTags.sorted())

            // Entry line: the plus appends one or several pipe-separated keywords to the editable list.
            val entry = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            val input = EditText(act).apply {
                id = View.generateViewId()
                tag = "KEJIYU_FEED_TAG_INPUT"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setSingleLine(true)
                textSize = 15f
                setTextColor(p.text)
                setHintTextColor(p.textSecondary)
                backgroundTintList = ColorStateList.valueOf(p.accent)
                minimumHeight = Hooks.dp(act, 48f)
                setPadding(Hooks.dp(act, 6f), Hooks.dp(act, 8f), Hooks.dp(act, 8f), Hooks.dp(act, 8f))
                hint = "输入过滤词，多个用 | 分隔"
                imeOptions = EditorInfo.IME_ACTION_DONE
                contentDescription = "添加过滤词，多个用竖线分隔"
            }
            entry.addView(input, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            lateinit var addInput: () -> Unit
            val add = TagIconView(act, p.accent, TagGlyph.PLUS).apply {
                tag = "KEJIYU_FEED_TAG_ADD"
                contentDescription = "添加过滤词"
                isFocusable = true
                isClickable = true
                background = PanelUi.ripple(act, p.accentSoft, 22f, p)
                setOnClickListener { addInput() }
            }
            entry.addView(add, LinearLayout.LayoutParams(Hooks.dp(act, 44f), Hooks.dp(act, 44f)).apply {
                marginStart = Hooks.dp(act, 8f)
            })
            body.addView(entry, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            val entryHint = PanelUi.text(act,
                "点 + 添加；可一次输入 玄幻|奇幻。顿号、逗号、分号和旧换行名单仍兼容，保存后统一用竖线格式。",
                12f, p.textSecondary).apply { setPadding(pad, Hooks.dp(act, 4f), pad, Hooks.dp(act, 12f)) }
            body.addView(entryHint)

            // Search bar: filters only the visible rows; it never changes the list being edited.
            val searchBox = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                background = PanelUi.background(act, p.surfaceAlt, 15f)
                setPadding(Hooks.dp(act, 12f), 0, Hooks.dp(act, 2f), 0)
                minimumHeight = Hooks.dp(act, 46f)
            }
            searchBox.addView(TagIconView(act, p.textSecondary, TagGlyph.SEARCH).apply {
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(Hooks.dp(act, 20f), Hooks.dp(act, 20f)))
            val search = EditText(act).apply {
                id = View.generateViewId()
                tag = "KEJIYU_FEED_TAG_SEARCH"
                inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
                setSingleLine(true)
                textSize = 14f
                setTextColor(p.text)
                setHintTextColor(p.textSecondary)
                background = null
                setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 8f), Hooks.dp(act, 6f), Hooks.dp(act, 8f))
                hint = "搜索过滤词"
                imeOptions = EditorInfo.IME_ACTION_SEARCH
                contentDescription = "搜索过滤词"
            }
            searchBox.addView(search, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            val clearSearch = PanelUi.text(act, "×", 22f, p.textSecondary, false).apply {
                gravity = Gravity.CENTER
                contentDescription = "清空搜索"
                minimumWidth = Hooks.dp(act, 40f)
                minimumHeight = Hooks.dp(act, 44f)
                background = PanelUi.ripple(act, p.surfaceAlt, 20f, p)
                isFocusable = true
                visibility = View.GONE
                setOnClickListener { search.setText("") }
            }
            searchBox.addView(clearSearch, LinearLayout.LayoutParams(Hooks.dp(act, 40f), Hooks.dp(act, 44f)))
            body.addView(searchBox, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            val status = PanelUi.text(act, "", 12f, p.textSecondary).apply {
                tag = "KEJIYU_FEED_TAG_COUNT"
                setPadding(pad, Hooks.dp(act, 10f), pad, Hooks.dp(act, 6f))
            }
            body.addView(status)
            val rows = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                tag = "KEJIYU_FEED_TAG_ROWS"
            }
            body.addView(rows, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))

            fun renderRows() {
                val query = search.text.toString().trim()
                val visible = FeedTagPolicy.filterByKeyword(selected, query)
                clearSearch.visibility = if (query.isNotEmpty()) View.VISIBLE else View.GONE
                rows.removeAllViews()
                status.text = when {
                    selected.isEmpty() -> "还没有过滤词。在上方输入关键词后点 + 添加。"
                    query.isNotEmpty() && visible.isEmpty() -> "没有匹配“${query.take(32)}”的过滤词；搜索不会改动名单。"
                    query.isNotEmpty() -> "找到 ${visible.size} / ${selected.size} 个过滤词"
                    else -> "共 ${selected.size} 个过滤词 · 点右侧图标即可移除"
                }
                for (label in visible) {
                    val row = LinearLayout(act).apply {
                        orientation = LinearLayout.HORIZONTAL
                        gravity = Gravity.CENTER_VERTICAL
                        minimumHeight = Hooks.dp(act, 54f)
                        setPadding(Hooks.dp(act, 18f), Hooks.dp(act, 3f), Hooks.dp(act, 5f), Hooks.dp(act, 3f))
                        background = PanelUi.ripple(act, p.surfaceAlt, 16f, p)
                        tag = "KEJIYU_FEED_TAG_ROW_$label"
                    }
                    row.addView(PanelUi.text(act, label, 15f, p.text, false).apply {
                        setPadding(0, Hooks.dp(act, 8f), Hooks.dp(act, 8f), Hooks.dp(act, 8f))
                    }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                    val remove = TagIconView(act, p.accent, TagGlyph.TRASH).apply {
                        tag = "KEJIYU_FEED_TAG_DELETE_$label"
                        contentDescription = "移除过滤词 $label"
                        isFocusable = true
                        isClickable = true
                        background = PanelUi.ripple(act, p.accentSoft, 22f, p)
                        setOnClickListener {
                            if (selected.remove(label)) {
                                LogUtil.info("推荐标签编辑 | 移除过滤词 | remaining=${selected.size}")
                                renderRows()
                            }
                        }
                    }
                    row.addView(remove, LinearLayout.LayoutParams(Hooks.dp(act, 44f), Hooks.dp(act, 44f)))
                    rows.addView(row, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                        bottomMargin = Hooks.dp(act, 8f)
                    })
                }
            }
            addInput = {
                val raw = input.text.toString()
                val incoming = parse(raw)
                when {
                    incoming.isEmpty() -> {
                        if (raw.isNotEmpty()) LogUtil.info("推荐标签编辑 | 忽略仅含分隔符或空白的输入")
                    }
                    else -> {
                        val fresh = incoming.filterNot { it in selected }
                        if (selected.size + fresh.size > MAX_TAGS) {
                            input.error = "最多设置 $MAX_TAGS 个过滤词"
                        } else {
                            selected.addAll(fresh)
                            input.error = null
                            input.setText("")
                            LogUtil.info("推荐标签编辑 | 添加过滤词 | added=${fresh.size} | skipped=${incoming.size - fresh.size} | total=${selected.size}")
                            renderRows()
                        }
                    }
                }
            }
            input.setOnEditorActionListener { _, actionId, _ ->
                if (actionId == EditorInfo.IME_ACTION_DONE) { addInput(); true } else false
            }
            input.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) { input.error = null }
            })
            search.addTextChangedListener(object : TextWatcher {
                override fun beforeTextChanged(s: CharSequence?, start: Int, count: Int, after: Int) = Unit
                override fun onTextChanged(s: CharSequence?, start: Int, before: Int, count: Int) = Unit
                override fun afterTextChanged(s: Editable?) { renderRows() }
            })

            val stats = PanelUi.text(act, diagnostics(), 12f, p.textSecondary).apply {
                tag = "KEJIYU_FEED_TAG_STATS"
                setPadding(pad, Hooks.dp(act, 14f), pad, Hooks.dp(act, 4f))
                setTextIsSelectable(true)
            }
            val observed = PanelUi.text(act, observedText(), 12f, p.textSecondary).apply {
                tag = "KEJIYU_FEED_TAG_OBSERVED"
                setPadding(pad, 0, pad, Hooks.dp(act, 10f))
                setTextIsSelectable(true)
            }
            val reset = PanelUi.text(act, "清空已观察的分类映射与读取统计", 13f, p.accent, true).apply {
                gravity = Gravity.CENTER
                isFocusable = true
                minimumHeight = Hooks.dp(act, 48f)
                background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                tag = "KEJIYU_FEED_TAG_RESET_STATS"
                setOnClickListener {
                    FeedTagRegistry.reset()
                    FeedVideoTypeRegistry.reset()
                    FeedFilterDiagnostics.reset()
                    stats.text = diagnostics()
                    observed.text = observedText()
                }
            }
            body.addView(reset, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = Hooks.dp(act, 14f)
            })
            body.addView(stats, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            body.addView(observed, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            body.addView(PanelUi.text(act,
                "只在模块总开关、本开关和屏蔽名单均生效，且有卡片进入题材规则时读取。题材来自当前宿主卡片自带的 categorySchema 名称，以及长按操作中带结构化 category_id 的官方分类选项。缺少文字时，可用本次运行已读到的同一分类 ID 的名称。标题、副标题、推荐理由、主题、用户、剧名和视频类型选项都不作为题材依据。只做完整同名匹配（忽略首尾和连续空白、英文大小写），例如“都市爱情”不会自动等同“爱情”。\n\n每张进入题材规则的卡片都直接读取，不按作品 ID 缓存，也不会把启动时未读到的卡片永久记为未知。有分类证据但未命中的卡片不算未知；没有读到可用分类的卡片不会被拦截并计为未知。个人上传、直播、视频类型规则优先，被前面规则移除的卡片不再进入题材检查。\n\n名单保存在本机，新格式用竖线分隔；旧换行名单打开时自动兼容。搜索只筛选显示的词条，不改动名单。本次运行只保留曾读到的分类 ID 到名称的映射和统计，不保存响应正文；清理按钮会清空这些观察记录，不影响屏蔽名单。",
                12f, p.textSecondary).apply {
                    setPadding(pad, Hooks.dp(act, 10f), pad, Hooks.dp(act, 12f))
                })
            renderRows()
            sheet.setAction("保存并关闭") {
                if (selected.size > MAX_TAGS) {
                    input.error = "最多设置 $MAX_TAGS 个过滤词"
                    return@setAction
                }
                // A typed but not yet added entry is committed by Save rather than silently discarded.
                val typed = parse(input.text.toString())
                val pending = typed.filterNot { it in selected }
                if (selected.size + pending.size > MAX_TAGS) {
                    input.error = "最多设置 $MAX_TAGS 个过滤词"
                    return@setAction
                }
                selected.addAll(pending)
                Hooks.saveBlockedFeedTags(selected)
                LogUtil.info("推荐标签名单已保存 | count=${Hooks.gBlockedFeedTags.size} | format=pipe")
                dialog.dismiss()
            }
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.92f, heightFraction = 0.88f, dimAmount = 0.35f,
                softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
            dialog.show()
        } catch (error: Throwable) {
            LogUtil.error("推荐标签设置", error)
        }
    }
}

private enum class TagGlyph { PLUS, TRASH, SEARCH }

/** Small theme-colored icons drawn locally so the dialog has no dependency on host resources. */
private class TagIconView(ctx: Context, color: Int, private val glyph: TagGlyph) : View(ctx) {
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        this.color = color
        style = Paint.Style.STROKE
        strokeWidth = Hooks.dp(ctx, 1.8f).toFloat()
        strokeCap = Paint.Cap.ROUND
        strokeJoin = Paint.Join.ROUND
    }
    private val path = Path()

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val unit = resources.displayMetrics.density
        when (glyph) {
            TagGlyph.PLUS -> {
                canvas.drawLine(cx - 6f * unit, cy, cx + 6f * unit, cy, paint)
                canvas.drawLine(cx, cy - 6f * unit, cx, cy + 6f * unit, paint)
            }
            TagGlyph.SEARCH -> {
                canvas.drawCircle(cx - 2f * unit, cy - 2f * unit, 5.2f * unit, paint)
                canvas.drawLine(cx + 1.8f * unit, cy + 1.8f * unit, cx + 6.6f * unit, cy + 6.6f * unit, paint)
            }
            TagGlyph.TRASH -> {
                canvas.drawLine(cx - 7f * unit, cy - 4.7f * unit, cx + 7f * unit, cy - 4.7f * unit, paint)
                canvas.drawLine(cx - 2.4f * unit, cy - 4.7f * unit, cx - 2.4f * unit, cy - 6.7f * unit, paint)
                canvas.drawLine(cx - 2.4f * unit, cy - 6.7f * unit, cx + 2.4f * unit, cy - 6.7f * unit, paint)
                canvas.drawLine(cx + 2.4f * unit, cy - 6.7f * unit, cx + 2.4f * unit, cy - 4.7f * unit, paint)
                path.reset()
                path.moveTo(cx - 4.8f * unit, cy - 3.1f * unit)
                path.lineTo(cx - 4.1f * unit, cy + 6.7f * unit)
                path.lineTo(cx + 4.1f * unit, cy + 6.7f * unit)
                path.lineTo(cx + 4.8f * unit, cy - 3.1f * unit)
                canvas.drawPath(path, paint)
                canvas.drawLine(cx - 1.6f * unit, cy - 0.3f * unit, cx - 1.6f * unit, cy + 3.8f * unit, paint)
                canvas.drawLine(cx + 1.6f * unit, cy - 0.3f * unit, cx + 1.6f * unit, cy + 3.8f * unit, paint)
            }
        }
    }
}
