package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.ColorStateList
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import xyz.kejiyu.hongguo.SmoothDialog

internal object StartupDestinationEditor {
    fun show(act: Activity, p: PanelPalette, mode: StartupDestinationMode, changed: () -> Unit) {
        Hooks.scanTreeBottomTabs(act.window.decorView)
        Hooks.scanTreeHomeCompact(act.window.decorView)
        val bottom = mode == StartupDestinationMode.BOTTOM
        val config = StartupDestinationStore.value
        val choices = if (bottom) {
            (listOf("home" to "主页") + BottomTabControls.choices().map { it.key to it.title }).distinctBy { it.first }
        } else HomeChannelControls.choices().map { it.key to it.title }.distinctBy { it.first }
        val selected = if (bottom) config.bottomKey else config.channelKey
        val title = if (bottom) "启动底部页面" else "启动顶部频道"
        val dialog = SmoothDialog(act)
        val sheet = PanelSheet(act, p, title, "单选 · 保存后下次冷启动生效")
        sheet.tag = "KEJIYU_PANEL_ROOT"
        val group = RadioGroup(act).apply { orientation = RadioGroup.VERTICAL }
        for ((index, choice) in choices.withIndex()) {
            val button = RadioButton(act).apply {
                id = index + 1
                text = choice.second
                textSize = 15f
                setTextColor(p.text)
                buttonTintList = ColorStateList.valueOf(p.accent)
                gravity = Gravity.CENTER_VERTICAL
                minimumHeight = Hooks.dp(act, 52f)
                setPadding(Hooks.dp(act, 12f), Hooks.dp(act, 6f), Hooks.dp(act, 12f), Hooks.dp(act, 6f))
                isChecked = choice.first == selected
                contentDescription = choice.second
            }
            button.setOnClickListener {
                StartupDestinationStore.choose(Hooks.gPrefs, mode, choice.first, choice.second)
                changed()
            }
            group.addView(button, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT))
        }
        sheet.content.addView(group)
        val unavailable = choices.none { it.first == selected }
        sheet.content.addView(PanelUi.text(act, when {
            choices.isEmpty() -> "尚未读取到频道。请先返回首页等待频道加载，再打开本菜单。"
            unavailable -> "已保存：${if (bottom) config.bottomTitle else config.channelTitle}。当前列表暂不可用时保留选择，启动仍使用红果默认页面。"
            bottom -> "选择后自动取消该入口的逐项隐藏。列表来自当前账号已加载入口，暂时不可用时保留红果默认页面。"
            else -> "启动进入首页并显示所选频道，播放遵循原生行为及“不自动播放”设置。选择后自动取消该频道的逐项隐藏，其他隐藏设置不变。"
        }, 12f, p.textSecondary).apply {
            setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 14f), Hooks.dp(act, 8f), Hooks.dp(act, 8f))
        })
        sheet.setAction { dialog.dismissAfter(changed) }
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.72f, dimAmount = 0.66f)
        val wasEditing = HomeChannelSource.editing
        if (!bottom) {
            HomeChannelSource.editing = true
            dialog.setOnDismissListener {
                HomeChannelSource.editing = wasEditing
                HomeChannelSource.refresh(act)
            }
        }
        try { dialog.show() } catch (error: Throwable) {
            if (!bottom) HomeChannelSource.editing = wasEditing
            throw error
        }
    }
}
