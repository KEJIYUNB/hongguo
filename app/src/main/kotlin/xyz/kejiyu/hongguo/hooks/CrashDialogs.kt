package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import xyz.kejiyu.hongguo.HostCrashStore
import xyz.kejiyu.hongguo.SmoothDialog

internal object CrashDialogs {
    fun confirmation(activity: Activity, onDismiss: () -> Unit, onConfirm: () -> Unit): SmoothDialog {
        val card = Card(activity, "确认测试闪退？", "仅测试一次 · 开关自动关闭", true)
        card.dialog.setOnDismissListener { onDismiss() }
        card.note("没事不要开启", "请先保存当前操作。确认后约 1.5 秒，红果会闪退一次。", true)
        card.detail("不会循环闪退", "开关不持久保存，触发前自动关闭；重新打开软件仍为关闭，不会循环闪退。")
        card.detail("等待期间可以取消", "关闭测试开关即可取消尚未执行的测试。")
        card.detail("验证保存与提醒", "通过 Java 未捕获异常验证堆栈保存和下次启动提醒，不验证 native 崩溃、ANR 或系统强杀。")
        card.caption("本次记录会标注为用户主动测试，不代表自然故障。")
        var confirmed = false
        card.actions("取消", "确认闪退一次", { card.dialog.dismiss() }) {
            if (!confirmed) {
                confirmed = true
                onConfirm()
                card.dialog.dismiss()
            }
        }
        return card.show()
    }

    fun reports(activity: Activity, reports: List<HostCrashStore.Report>, onCopy: () -> Boolean,
        onAcknowledge: () -> Unit): SmoothDialog {
        val card = Card(activity, "检测到异常闪退", "已保存 ${reports.size} 份完整堆栈", false)
        card.note("记录已保留在本机", "不会自动上传。异常摘要仅供排查，不代表已确定根因。", false)
        reports.forEachIndexed { index, report ->
            val box = card.box()
            box.addView(PanelUi.text(activity, "异常记录 ${index + 1}", 12f, card.palette.textSecondary, true))
            box.addView(PanelUi.text(activity, report.summary, 14f, card.palette.text, true).apply {
                tag = "KEJIYU_CRASH_SUMMARY"
                setTextIsSelectable(true)
            }, card.gap(8f))
            box.addView(PanelUi.text(activity, "保存位置", 12f, card.palette.textSecondary), card.gap(14f))
            box.addView(PanelUi.text(activity, report.file.absolutePath, 12.5f, card.palette.text).apply {
                tag = "KEJIYU_CRASH_PATH"
                typeface = Typeface.MONOSPACE
                textDirection = View.TEXT_DIRECTION_LTR
                setTextIsSelectable(true)
                setLineSpacing(0f, 1.28f)
            }, card.gap(6f))
        }
        if (reports.any { it.file.absolutePath.startsWith("/data/") }) {
            card.note("文件位于宿主私有目录", "外部目录不可写时已自动回退。读取该目录通常需要 root 权限。", true)
        }
        card.caption("长按可选择摘要或路径。“复制路径”会复制全部文件位置；确认后只取消提醒，不删除堆栈文件。")
        card.actions("知道了", "复制路径", {
            onAcknowledge()
            card.dialog.dismiss()
        }) {
            if (onCopy()) {
                onAcknowledge()
                card.dialog.dismiss()
            }
        }
        return card.show()
    }

    private class Card(val activity: Activity, title: String, subtitle: String, val danger: Boolean) {
        val palette = Hooks.panelPalette(activity)
        val dialog = SmoothDialog(activity, enterOffsetDp = 8f, enterScale = 0.985f)
        private val night = (activity.resources.configuration.uiMode and 0x30) == 0x20
        private val warning = if (night) 0xffffb5a4.toInt() else 0xff973b29.toInt()
        private val saved = if (night) 0xff9ddcbd.toInt() else 0xff216749.toInt()
        private val savedSoft = if (night) 0xff22392e.toInt() else 0xffeaf5ee.toInt()
        private val bounds = Rect().also { activity.window.decorView.getWindowVisibleDisplayFrame(it) }
        private val availableWidth = bounds.width().takeIf { it > 0 } ?: activity.resources.displayMetrics.widthPixels
        private val availableHeight = bounds.height().takeIf { it > 0 } ?: activity.resources.displayMetrics.heightPixels
        private val width = minOf(dp(480f), (availableWidth * 0.91f).toInt())
        private val height = (availableHeight * 0.86f).toInt()
        private val compact = width / activity.resources.displayMetrics.density < 340f || activity.resources.configuration.fontScale > 1.2f
        private val root = object : LinearLayout(activity) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val parentLimit = View.MeasureSpec.getSize(heightMeasureSpec).takeIf { it > 0 } ?: this@Card.height
                super.onMeasure(widthMeasureSpec, View.MeasureSpec.makeMeasureSpec(minOf(this@Card.height, parentLimit), View.MeasureSpec.AT_MOST))
            }
        }.apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20f), dp(22f), dp(20f), dp(18f))
            background = PanelUi.background(activity, palette.surface, 26f, palette.divider)
            tag = if (danger) "KEJIYU_CRASH_CONFIRM" else "KEJIYU_CRASH_NOTICE"
        }
        private val content = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        private val footer = LinearLayout(activity).apply {
            orientation = if (compact) LinearLayout.VERTICAL else LinearLayout.HORIZONTAL
            setPadding(0, dp(16f), 0, 0)
        }

        init {
            dialog.setTitle(title)
            val header = LinearLayout(activity).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(0, 0, 0, dp(18f))
            }
            header.addView(StatusIcon(activity, if (danger) warning else saved,
                if (danger) palette.accentSoft else savedSoft, danger), LinearLayout.LayoutParams(dp(44f), dp(44f)).apply {
                marginEnd = dp(12f)
            })
            val labels = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
            labels.addView(PanelUi.text(activity, title, 21f, palette.text, true).apply {
                id = android.R.id.title
                isAccessibilityHeading = true
            })
            labels.addView(PanelUi.text(activity, subtitle, 12f, palette.textSecondary), gap(7f))
            header.addView(labels, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            content.addView(header)
            root.addView(ScrollView(activity).apply {
                tag = "KEJIYU_CRASH_SCROLL"
                isFillViewport = false
                clipToPadding = false
                isVerticalScrollBarEnabled = true
                addView(content, ViewGroup.LayoutParams(-1, -2))
            }, LinearLayout.LayoutParams(-1, -2, 1f))
            root.addView(footer)
            dialog.setContentView(root)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.91f, dimAmount = 0.60f)
        }

        fun gap(top: Float) = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(top) }
        private fun dp(value: Float) = PanelUi.dp(activity, value)

        fun box(): LinearLayout = LinearLayout(activity).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(14f), dp(14f), dp(14f), dp(14f))
            background = PanelUi.background(activity, palette.surfaceAlt, 16f)
            content.addView(this, gap(if (content.childCount <= 1) 0f else 12f))
        }

        fun note(title: String, description: String, caution: Boolean) {
            val color = if (caution) warning else saved
            box().apply {
                background = PanelUi.background(activity, if (caution) palette.accentSoft else savedSoft, 16f)
                addView(PanelUi.text(activity, title, 14f, color, true))
                addView(PanelUi.text(activity, description, 13f, palette.text), gap(7f))
            }
        }

        fun detail(title: String, description: String) {
            content.addView(PanelUi.text(activity, title, 14f, palette.text, true), gap(18f))
            content.addView(PanelUi.text(activity, description, 13f, palette.textSecondary), gap(6f))
        }

        fun caption(text: String) {
            content.addView(PanelUi.text(activity, text, 12f, palette.textSecondary), gap(16f))
        }

        fun actions(secondary: String, primary: String, onSecondary: () -> Unit, onPrimary: () -> Unit) {
            fun button(text: String, main: Boolean, action: () -> Unit): Button = Button(activity).apply {
                id = if (main) android.R.id.button1 else android.R.id.button2
                this.text = text
                textSize = 14f
                isAllCaps = false
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                includeFontPadding = false
                minWidth = 0
                minimumHeight = dp(48f)
                minHeight = dp(48f)
                setPadding(dp(12f), dp(13f), dp(12f), dp(13f))
                setTextColor(if (main) {
                    if (danger && night) 0xff3b1209.toInt() else if (danger) 0xffffffff.toInt() else palette.surface
                } else palette.text)
                background = PanelUi.ripple(activity, if (main) {
                    if (danger) warning else palette.text
                } else palette.surfaceAlt, 14f, palette)
                setOnClickListener { action() }
            }
            footer.addView(button(secondary, false, onSecondary), LinearLayout.LayoutParams(if (compact) -1 else 0, -2,
                if (compact) 0f else 1f))
            footer.addView(button(primary, true, onPrimary), LinearLayout.LayoutParams(if (compact) -1 else 0, -2,
                if (compact) 0f else 1f).apply {
                if (compact) topMargin = dp(10f) else marginStart = dp(10f)
            })
        }

        fun show(): SmoothDialog {
            dialog.show()
            dialog.window?.setLayout(width, ViewGroup.LayoutParams.WRAP_CONTENT)
            return dialog
        }
    }

    private class StatusIcon(activity: Activity, color: Int, backgroundColor: Int, val warning: Boolean) : View(activity) {
        private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            this.color = color
            style = Paint.Style.STROKE
            strokeWidth = 1.8f
            strokeCap = Paint.Cap.ROUND
            strokeJoin = Paint.Join.ROUND
        }
        private val path = Path()

        init {
            background = PanelUi.background(activity, backgroundColor, 15f)
            importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
        }

        override fun onDraw(canvas: Canvas) {
            super.onDraw(canvas)
            val scale = width / 44f
            canvas.save()
            canvas.scale(scale, scale)
            if (warning) {
                path.reset()
                path.moveTo(22f, 11f)
                path.lineTo(34f, 32f)
                path.lineTo(10f, 32f)
                path.close()
                canvas.drawPath(path, paint)
                canvas.drawLine(22f, 19f, 22f, 24f, paint)
                canvas.drawPoint(22f, 28f, paint)
            } else {
                canvas.drawRoundRect(13f, 10f, 31f, 34f, 3f, 3f, paint)
                canvas.drawLine(18f, 17f, 26f, 17f, paint)
                path.reset()
                path.moveTo(17f, 25f)
                path.lineTo(21f, 29f)
                path.lineTo(28f, 22f)
                canvas.drawPath(path, paint)
            }
            canvas.restore()
        }
    }
}
