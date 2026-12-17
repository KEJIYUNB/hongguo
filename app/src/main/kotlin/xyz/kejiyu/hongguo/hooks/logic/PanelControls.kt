package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.res.ColorStateList
import android.view.ViewGroup
import android.widget.*
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal fun Hooks.makePanelRow(
    ctx: Context,
    title: String,
    description: String,
    checked: Boolean,
    p: PanelPalette,
    emphasis: Boolean = false,
    hasSubmenu: Boolean = false,
): Pair<LinearLayout, Switch> {
    return PanelUi.row(ctx, title, description, checked, p, emphasis, hasSubmenu)
}

internal fun Hooks.showOpacityEditor(act: Activity, p: PanelPalette, control: OpacityControl, onSaved: () -> Unit) {
    try {
        val dialog = SmoothDialog(act)
        val channelsEditor = control == OpacityControl.HOME_TABS
        val progressEditor = control == OpacityControl.PROGRESS
        val sheet = when {
            channelsEditor -> PanelSheet(act, p, "首页频道", "逐项移除频道与滑动页面 · 关闭面板后重建首页")
            progressEditor -> PanelSheet(act, p, "视频进度条", "固定位置可单独开启，完全隐藏时不显示进度条")
            else -> PanelSheet(act, p, "${control.label}透明度", "独立设置当前控件，不影响其他隐藏项")
        }
        val body = sheet.content
        if (channelsEditor) {
            HomeChannelSource.editing = true
            dialog.setOnDismissListener {
                HomeChannelSource.editing = false
                HomeChannelSource.refresh(act)
            }
        }
        if (progressEditor) {
            val (row, toggle) = makePanelRow(act, "固定进度条位置", "上下滑动时留在原位，停稳后显示当前视频的进度",
                ProgressPin.enabled, p)
            toggle.setOnCheckedChangeListener { _, enabled ->
                ProgressPin.enabled = enabled
                if (!enabled) ProgressPin.stop()
                savePref(ProgressPin.PREF, enabled)
                onSaved()
            }
            row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
            body.addView(row)
        }
        if (channelsEditor) {
            scanTreeHomeCompact(act.window.decorView)
            val (individualRow, individualSwitch) = makePanelRow(act, "逐个屏蔽频道", "关闭后不再应用下方的屏蔽名单",
                gHomeChannelsIndividual, p)
            body.addView(individualRow)
            val choices = HomeChannelControls.choices()
            val channelGroup = PanelSection(act, "屏蔽名单", p, true)
            body.addView(channelGroup, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(act, 12f) })
            val channelRows = ArrayList<Pair<LinearLayout, Switch>>()
            if (choices.isEmpty()) channelGroup.addSetting(PanelUi.text(act,
                "尚未发现频道。请先返回首页加载，再打开本菜单。", 12f, p.textSecondary).apply {
                setPadding(dp(act, 8f), dp(act, 12f), dp(act, 8f), dp(act, 12f))
            }) else for (channel in choices) {
                val (row, toggle) = makePanelRow(act, channel.title, "", channel.key in gHiddenHomeChannels, p)
                toggle.setOnCheckedChangeListener { _, hidden ->
                    gHiddenHomeChannels = if (hidden) gHiddenHomeChannels + channel.key else gHiddenHomeChannels - channel.key
                    gHomeChannelSelectionReady = true
                    gPrefs?.edit()?.putString(HOME_CHANNEL_BLOCKED_PREF, HomeChannelPolicy.encode(gHiddenHomeChannels))?.apply()
                    channelGroup.refreshSummary()
                    scanTreeHomeCompact(act.window.decorView)
                    applyToCurrent()
                }
                row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
                channelGroup.addSetting(row, toggle)
                channelRows.add(row to toggle)
            }
            fun refreshChannels() {
                channelRows.forEach { (row, toggle) ->
                    row.isEnabled = individualSwitch.isChecked
                    row.alpha = if (individualSwitch.isChecked) 1f else 0.45f
                    toggle.isEnabled = individualSwitch.isChecked
                }
            }
            individualSwitch.setOnCheckedChangeListener { _, enabled ->
                gHomeChannelsIndividual = enabled
                savePref(HOME_CHANNEL_MODE_PREF, enabled)
                refreshChannels()
                scanTreeHomeCompact(act.window.decorView)
                applyToCurrent()
            }
            individualRow.setOnClickListener { individualSwitch.isChecked = !individualSwitch.isChecked }
            refreshChannels()
            body.addView(PanelUi.text(act, "整栏隐藏和逐项屏蔽独立生效。逐项屏蔽会移除频道及其滑动页面；关闭本面板后重建首页，冷启动缓存同样过滤。不能把全部频道移除，全部勾选时保留原频道。",
                12f, p.textSecondary).apply {
                setPadding(dp(act, 4f), dp(act, 12f), dp(act, 4f), dp(act, 4f))
            })
        }
        val opacityGroup = PanelSection(act, if (channelsEditor) "频道栏透明度" else "透明显示", p, !channelsEditor)
        body.addView(opacityGroup, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ).apply { if (channelsEditor || progressEditor) topMargin = dp(act, 16f) })
        val (modeRow, modeSwitch) = makePanelRow(act, "透明显示",
            if (channelsEditor) "仅调整整条频道栏，已屏蔽的频道不会出现" else "保留可点击区域，使用下方设置的透明度",
            ControlOpacityStore.isEnabled(control), p)
        opacityGroup.addSetting(modeRow, modeSwitch)
        val sliderCard = LinearLayout(act).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(act, p.surfaceAlt, 14f)
            setPadding(dp(act, 14f), dp(act, 12f), dp(act, 14f), dp(act, 12f))
        }
        val value = PanelUi.text(act, "", 13f, p.text, true)
        sliderCard.addView(value)
        val slider = SeekBar(act).apply {
            max = 100
            progress = ControlOpacityStore.percentage(control)
            minimumHeight = dp(act, 48f)
            progressTintList = ColorStateList.valueOf(p.accent)
            thumbTintList = ColorStateList.valueOf(p.accent)
            contentDescription = "${control.label}透明度"
        }
        sliderCard.addView(slider, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        opacityGroup.addSetting(sliderCard)
        fun refreshEditor() {
            slider.isEnabled = modeSwitch.isChecked
            sliderCard.alpha = if (modeSwitch.isChecked) 1f else 0.45f
            value.text = "不透明度  ${slider.progress}%"
            opacityGroup.refreshSummary()
        }
        slider.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                if (fromUser) {
                    ControlOpacityStore.setPercentage(gPrefs, control, progress)
                    value.text = "不透明度  $progress%"
                    applyToCurrent()
                }
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
        modeSwitch.setOnCheckedChangeListener { _, enabled ->
            ControlOpacityStore.setEnabled(gPrefs, control, enabled)
            refreshEditor()
            applyToCurrent()
        }
        modeRow.setOnClickListener { modeSwitch.isChecked = !modeSwitch.isChecked }
        sheet.setAction { dialog.dismissAfter(onSaved) }
        refreshEditor()
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = if (channelsEditor) 0.82f else 0.62f, dimAmount = 0.66f)
        dialog.show()
    } catch (e: Throwable) {
        if (control == OpacityControl.HOME_TABS) HomeChannelSource.editing = false
        LogUtil.error("透明度设置", e)
    }
}

internal fun Hooks.showStatusBarEditor(act: Activity, p: PanelPalette) {
    try {
        val dialog = SmoothDialog(act)
        val sheet = PanelSheet(act, p, "隐藏状态栏", "暂停行为与按界面例外 · 开启即保留")
        val body = sheet.content
        val group = PanelSection(act, "暂停行为", p, true)
        body.addView(group, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        val (pauseRow, pauseSwitch) = makePanelRow(
            act,
            "暂停时显示状态栏",
            "开启后，播放时继续隐藏，暂停视频时显示状态栏",
            gStatusPauseShowOn,
            p,
        )
        group.addSetting(pauseRow, pauseSwitch)
        pauseSwitch.setOnCheckedChangeListener { _, enabled ->
            gStatusPauseShowOn = enabled
            savePref(STATUS_PAUSE_SHOW_PREF, enabled)
            refreshVideoPauseState("status-pause-switch")
            applyStatusBarPolicy(act)
            group.refreshSummary()
        }
        pauseRow.setOnClickListener { pauseSwitch.isChecked = !pauseSwitch.isChecked }
        body.addView(PanelUi.text(act, "仅在“隐藏状态栏”开启、当前页面存在可见视频时生效；分屏和小窗不强制显示。", 12f, p.textSecondary).apply {
            setPadding(dp(act, 4f), dp(act, 14f), dp(act, 4f), dp(act, 4f))
        })
        StatusScreenEditor.populate(act, sheet, p)
        sheet.setAction { dialog.dismiss() }
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.84f, dimAmount = 0.66f)
        dialog.show()
    } catch (e: Throwable) {
        LogUtil.error("状态栏扩展设置", e)
    }
}
