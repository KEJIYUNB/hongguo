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

internal fun Hooks.customSpeedInputRow(
    act: Activity,
    p: PanelPalette,
    prefill: String,
    hintText: String,
    onApply: (Float) -> Unit,
): LinearLayout {
    val row = LinearLayout(act).apply {
        orientation = LinearLayout.HORIZONTAL
        gravity = Gravity.CENTER_VERTICAL
    }
    val input = EditText(act).apply {
        setText(prefill)
        setHint(hintText)
        textSize = 15f
        setTextColor(p.text)
        setHintTextColor(p.textSecondary)
        inputType = android.text.InputType.TYPE_CLASS_NUMBER or android.text.InputType.TYPE_NUMBER_FLAG_DECIMAL
        setSingleLine(true)
        setSelectAllOnFocus(true)
        setPadding(dp(act, 13f), 0, dp(act, 13f), 0)
        background = roundedBg(act, p.surfaceAlt, 12f, p.divider, 1f)
    }
    row.addView(input, LinearLayout.LayoutParams(0, dp(act, 48f), 1f))
    val apply = TextView(act).apply {
        text = "应用"
        textSize = 14f
        gravity = Gravity.CENTER
        setTypeface(Typeface.DEFAULT, Typeface.BOLD)
        setTextColor(Color.WHITE)
        background = roundedBg(act, p.accent, 12f)
        setOnClickListener {
            val value = parseSpeedInput(input.text?.toString())
            if (value == null) {
                Toast.makeText(act, "请输入 0.1 ~ 100 之间的倍速，例如 2.35", Toast.LENGTH_SHORT).show()
                return@setOnClickListener
            }
            onApply(value)
        }
    }
    row.addView(apply, LinearLayout.LayoutParams(dp(act, 78f), dp(act, 48f)).apply { leftMargin = dp(act, 8f) })
    return row
}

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
            text = "点下面的选项立即生效，或在最下面自己写倍率（0.1x ~ 100x，想写多少就写多少），并记住为以后播放的默认速度"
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

        root.addView(TextView(act).apply {
            text = "自定义默认倍速"
            textSize = 12f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(dp(act, 2f), dp(act, 14f), 0, dp(act, 6f))
        })
        root.addView(
            customSpeedInputRow(act, p, formatSpeed(gDefaultSpeed).trimEnd('x'), "自己写倍率，例如 2.35") { value ->
                saveDefaultSpeedValue(value)
                if (!gDefaultSpeedOn) {
                    gDefaultSpeedOn = true
                    savePref(DEFAULT_SPEED_PREF, true)
                }
                LogUtil.info("默认倍速自定义输入 | value=$value | text=${formatSpeed(value)}")
                onSelected(value)
                dialog.dismissAfter {
                    scheduleDefaultSpeedApply("custom-input")
                    Toast.makeText(act, "默认倍速已设为 ${formatSpeed(value)}", Toast.LENGTH_SHORT).show()
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(TextView(act).apply {
            text = "想写多少就写多少：0.1x ~ 100x，最多两位小数"
            textSize = 10.8f
            setTextColor(p.accent)
            includeFontPadding = false
            setPadding(dp(act, 2f), dp(act, 6f), 0, 0)
        })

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
        val (longPressRow, longPressSwitch) = makePanelRow(
            act, "长按倍速", longPressSpeedSummary(), false, p, false, true,
        )
        longPressSwitch.visibility = View.GONE
        longPressRow.setOnClickListener {
            showLongPressSpeedEditor(act, p) {
                val labels = longPressRow.getChildAt(0) as? ViewGroup
                (labels?.getChildAt(1) as? TextView)?.text = longPressSpeedSummary()
            }
        }
        root.addView(longPressRow, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { topMargin = dp(act, 10f) })
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
            addView(root)
        }
        root.background = null
        dialog.setContentView(scroll)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(
            widthFraction = 0.82f,
            heightFraction = 0.84f,
            dimAmount = 0.60f,
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
        )
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("默认倍速编辑", e)
    }
}

internal fun Hooks.showLongPressSpeedEditor(act: Activity, p: PanelPalette, onSelected: () -> Unit) {
    try {
        val dialog = SmoothDialog(act)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "长按倍速"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "长按边缘加速时使用的速度，松手后仍恢复默认倍速；选下面的选项或自己写倍率（0.1x ~ 100x，想写多少就写多少），跟随原生时使用红果原本的长按速度"
            textSize = 11.5f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(0, dp(act, 6f), 0, dp(act, 10f))
        })
        val options = listOf(0f) + LONG_PRESS_SPEED_OPTIONS.toList()
        options.forEach { speed ->
            val selected = kotlin.math.abs(speed - normalizeLongPressSpeed(gLongPressSpeed)) < 0.001f
            val label = if (speed <= 0f) "跟随红果原生手势" else formatSpeedValue(speed)
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                setPadding(dp(act, 15f), dp(act, 12f), dp(act, 15f), dp(act, 12f))
                background = roundedBg(act, if (selected) p.accentSoft else p.surfaceAlt, 16f)
                minimumHeight = dp(act, 50f)
            }
            row.addView(TextView(act).apply {
                text = label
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
                saveLongPressSpeed(speed)
                onSelected()
                dialog.dismissAfter {
                    Toast.makeText(act, "长按倍速已设为 $label", Toast.LENGTH_SHORT).show()
                }
            }
            root.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(act, 7f)
            })
        }
        root.addView(TextView(act).apply {
            text = "自定义长按倍速"
            textSize = 12f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(dp(act, 2f), dp(act, 14f), 0, dp(act, 6f))
        })
        val currentLongPress = normalizeLongPressSpeed(gLongPressSpeed)
        root.addView(
            customSpeedInputRow(
                act,
                p,
                if (currentLongPress > 0f) formatSpeedValue(currentLongPress).trimEnd('x') else "",
                "自己写倍率，例如 2.35",
            ) { value ->
                saveLongPressSpeed(value)
                LogUtil.info("长按倍速自定义输入 | value=$value | text=${formatSpeedValue(value)}")
                onSelected()
                dialog.dismissAfter {
                    Toast.makeText(act, "长按倍速已设为 ${formatSpeedValue(value)}", Toast.LENGTH_SHORT).show()
                }
            },
            LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT),
        )
        root.addView(TextView(act).apply {
            text = "想写多少就写多少：0.1x ~ 100x，最多两位小数；要跟随红果原生长按速度就选上面的“跟随红果原生手势”"
            textSize = 10.8f
            setTextColor(p.accent)
            includeFontPadding = false
            setPadding(dp(act, 2f), dp(act, 6f), 0, 0)
        })
        val scroll = ScrollView(act).apply {
            isVerticalScrollBarEnabled = false
            overScrollMode = View.OVER_SCROLL_NEVER
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
            addView(root)
        }
        root.background = null
        dialog.setContentView(scroll)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(
            widthFraction = 0.82f,
            heightFraction = 0.84f,
            dimAmount = 0.60f,
            softInputMode = WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
        )
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("长按倍速编辑", e)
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

internal fun Hooks.landscapeFlipSummary(): String {
    val direction = when (gLandscapeFlipDirection) {
        RotationPosture.LANDSCAPE.orientation -> "固定左翻转方向"
        RotationPosture.REVERSE_LANDSCAPE.orientation -> "固定右翻转方向"
        else -> "跟随重力在左右两个横屏方向间翻转"
    }
    return "仅在手动点击官方横屏播放后生效：点击全屏后$direction，不自动进入或退出横屏"
}

internal fun Hooks.showLandscapeFlipEditor(act: Activity, p: PanelPalette, onSelected: () -> Unit) {
    try {
        val dialog = SmoothDialog(act)
        val root = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(act, 18f), dp(act, 18f), dp(act, 18f), dp(act, 16f))
            background = roundedBg(act, p.page, 26f, p.divider, 1f)
        }
        root.addView(TextView(act).apply {
            text = "横屏翻转"
            textSize = 20f
            setTypeface(Typeface.DEFAULT, Typeface.BOLD)
            setTextColor(p.text)
            includeFontPadding = false
        })
        root.addView(TextView(act).apply {
            text = "选择手动点击官方全屏进入横屏后的翻转方向"
            textSize = 11.5f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(0, dp(act, 6f), 0, dp(act, 10f))
        })
        val options = listOf(
            Triple(LANDSCAPE_FLIP_FOLLOW_GRAVITY, "跟随重力", "进入横屏后手机往哪边倾就翻到哪边，左右两个横屏方向都能用"),
            Triple(RotationPosture.LANDSCAPE.orientation, "左翻转", "进入横屏后固定左横屏方向，不再跟随重力左右翻"),
            Triple(RotationPosture.REVERSE_LANDSCAPE.orientation, "右翻转", "进入横屏后固定右横屏方向，不再跟随重力左右翻"),
        )
        options.forEach { (value, label, detail) ->
            val selected = gLandscapeFlipDirection == value
            val row = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(dp(act, 15f), dp(act, 11f), dp(act, 15f), dp(act, 11f))
                background = roundedBg(act, if (selected) p.accentSoft else p.surfaceAlt, 16f)
                minimumHeight = dp(act, 54f)
            }
            val titleRow = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
            }
            titleRow.addView(TextView(act).apply {
                text = label
                textSize = 15f
                setTypeface(Typeface.DEFAULT, if (selected) Typeface.BOLD else Typeface.NORMAL)
                setTextColor(if (selected) p.accent else p.text)
                includeFontPadding = false
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            titleRow.addView(TextView(act).apply {
                text = if (selected) "✓" else ""
                textSize = 18f
                setTypeface(Typeface.DEFAULT, Typeface.BOLD)
                setTextColor(p.accent)
                gravity = Gravity.CENTER
                includeFontPadding = false
            }, LinearLayout.LayoutParams(dp(act, 30f), ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(titleRow, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            row.addView(TextView(act).apply {
                text = detail
                textSize = 11.5f
                setTextColor(p.textSecondary)
                includeFontPadding = false
                setPadding(0, dp(act, 4f), 0, 0)
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            row.setOnClickListener {
                gLandscapeFlipDirection = value
                gPrefs?.edit()?.putInt(LANDSCAPE_FLIP_DIRECTION_PREF, value)?.apply()
                applyToCurrent()
                onSelected()
                dialog.dismissAfter {
                    Toast.makeText(act, "横屏翻转：$label", Toast.LENGTH_SHORT).show()
                }
            }
            root.addView(row, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                topMargin = dp(act, 7f)
            })
        }
        root.addView(TextView(act).apply {
            text = "“左翻转 / 右翻转”会把手动打开的原生横屏页固定到所选方向；“跟随重力”在横屏页内跟随手机左右翻转。都需要先开启“横屏翻转”。"
            textSize = 10.8f
            setTextColor(p.textSecondary)
            includeFontPadding = false
            setPadding(dp(act, 2f), dp(act, 12f), dp(act, 2f), dp(act, 2f))
        })
        dialog.setContentView(root)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.86f, dimAmount = 0.60f)
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("横屏翻转编辑", e)
    }
}
