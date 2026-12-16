package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal fun Hooks.showDefaultSpeedEditor(act: Activity, p: PanelPalette, onSelected: (Float) -> Unit) {
    try {
        val dialog = SmoothDialog(act)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "默认倍速"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "选择后立即生效，并记住为以后播放的默认速度"
            textSize = 11.5f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(0, dp(act, 6f), 0, dp(act, 10f))
        })

        DEFAULT_SPEED_OPTIONS.forEach { speed ->
            val selected = kotlin.math.abs(speed - gDefaultSpeed) < 0.001f
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(act, 15f), dp(act, 12f), dp(act, 15f), dp(act, 12f))
                background = roundedBg(act, if (selected) p.accentSoft else p.surfaceAlt, 16f)
                minimumHeight = dp(act, 50f)
            }
            row.addView(TextView(act).apply {
                text = formatSpeed(speed)
                textSize = 15f
                setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) p.accent else p.text)
                includeFontPadding = false
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            row.addView(TextView(act).apply {
                text = if (selected) "✓" else ""
                textSize = 18f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.accent)
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, LinearLayout.LayoutParams(dp(act, 30f), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.setOnClickListener {
                saveDefaultSpeedValue(speed)

                if (!gDefaultSpeedOn) {
                    gDefaultSpeedOn = true
                    savePref(DEFAULT_SPEED_PREF, true)
                }
                onSelected(speed)
                dialog.dismissAfter {
                    scheduleDefaultSpeedApply("menu-select")
                    Toast.makeText(act, "默认倍速已设为 ${formatSpeed(speed)}", Toast.LENGTH_SHORT).show()
                }
            }
            root.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(act, 7f)
            })
        }

        val (manualRow, manualSwitch) = makePanelRow(
            act, "长按手势优先", "长按边缘加速时跟随红果原生手势，不强制固定默认倍速；松手后恢复默认速度。",
            gManualSpeedPriority, p,
        )
        manualSwitch.setOnCheckedChangeListener { _, enabled ->
            gManualSpeedPriority = enabled
            savePref(MANUAL_SPEED_PRIORITY_PREF, enabled)
            if (!enabled) scheduleDefaultSpeedApply("manual-priority-off")
        }
        manualRow.setOnClickListener { manualSwitch.isChecked = !manualSwitch.isChecked }
        root.addView(manualRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(act, 14f) })
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
            addView(root)
        }
        root.background = null
        dialog.setContentView(scroll)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.82f, heightFraction = 0.84f, dimAmount = 0.60f)
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("默认倍速编辑", e)
    }
}

internal fun Hooks.downloadLimitSummary(): String {
    val (episode, series, total) = currentDownloadLimitValues()
    return "单日集数 $episode  ·  单日剧数 $series  ·  总缓存 $total"
}

internal fun Hooks.showDownloadLimitEditor(act: Activity, p: PanelPalette, onSaved: () -> Unit) {
    try {
        val (episodeNow, seriesNow, totalNow) = currentDownloadLimitValues()
        val dialog = SmoothDialog(act)

        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "自定义下载限制"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "默认 99999。测试时可以改成 2、3 等小数值。"
            textSize = 11.5f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(0, dp(act, 6f), 0, dp(act, 12f))
        })

        fun field(label: String, value: Int): EditText {
            root.addView(TextView(act).apply {
                text = label
                textSize = 12f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setPadding(dp(act, 2f), dp(act, 7f), 0, dp(act, 5f))
            })
            return EditText(act).apply {
                setText(value.toString())
                textSize = 15f
                setTextColor(p.text)
                setHintTextColor(p.textSecondary)
                inputType = android.text.InputType.TYPE_CLASS_NUMBER
                setSingleLine(true)
                setSelectAllOnFocus(true)
                setPadding(dp(act, 13f), 0, dp(act, 13f), 0)
                background = roundedBg(act, p.surfaceAlt, 12f, p.divider, 1f)
                root.addView(this, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT,
                    dp(act, 48f),
                ))
            }
        }

        val episodeField = field("单日最大下载集数", episodeNow)
        val seriesField = field("单日最大下载剧数", seriesNow)
        val totalField = field("总缓存剧数上限", totalNow)

        root.addView(TextView(act).apply {
            text = "修改数值后需要强停红果并重新打开，确保主进程和 :downloader 的缓存配置全部刷新。"
            textSize = 10.8f
            setTextColor(p.accent)
            includeFontPadding = false
            setPadding(dp(act, 2f), dp(act, 12f), dp(act, 2f), dp(act, 4f))
        })

        val buttons = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(act, 12f), 0, 0)
        }
        val cancel = TextView(act).apply {
            text = "取消"
            textSize = 14f
            gravity = Gravity.CENTER
            setTextColor(p.text)
            background = roundedBg(act, p.surfaceAlt, 12f)
            setOnClickListener { dialog.dismiss() }
        }
        val save = TextView(act).apply {
            text = "保存"
            textSize = 14f
            gravity = Gravity.CENTER
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(Color.WHITE)
            background = roundedBg(act, p.accent, 12f)
            setOnClickListener {
                val episode = episodeField.text?.toString()?.trim()?.toIntOrNull()
                val series = seriesField.text?.toString()?.trim()?.toIntOrNull()
                val total = totalField.text?.toString()?.trim()?.toIntOrNull()
                if (episode == null || series == null || total == null ||
                    episode !in 1..999_999_999 || series !in 1..999_999_999 || total !in 1..999_999_999
                ) {
                    Toast.makeText(act, "请输入 1 ~ 999999999 的整数", Toast.LENGTH_SHORT).show()
                    return@setOnClickListener
                }
                saveDownloadLimitValues(episode, series, total)
                LogUtil.info("download limit custom values saved: episode=$episode series=$series total=$total")
                onSaved()
                dialog.dismissAfter {
                    Toast.makeText(act, "已保存，需要强停红果后重新打开生效", Toast.LENGTH_LONG).show()
                }
            }
        }
        buttons.addView(cancel, LinearLayout.LayoutParams(0, dp(act, 44f), 1f).apply { rightMargin = dp(act, 6f) })
        buttons.addView(save, LinearLayout.LayoutParams(0, dp(act, 44f), 1f).apply { leftMargin = dp(act, 6f) })
        root.addView(buttons)

        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(
            widthFraction = 0.86f,
            dimAmount = 0.60f,
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
        )
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("下载限制编辑", e)
    }
}
