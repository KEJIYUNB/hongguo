package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.Toast
import xyz.kejiyu.hongguo.SmoothDialog

internal object StatusScreenEditor {
    fun populate(activity: Activity, sheet: PanelSheet, p: PanelPalette) {
        val captured = StatusScreenRules.current(activity)
        StatusScreenPolicy.remember(Hooks.gPrefs, captured)
        val group = PanelSection(activity, "按界面保留状态栏", p, true)
        sheet.content.addView(group, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Hooks.dp(activity, 14f) })
        val (row, toggle) = Hooks.makePanelRow(activity, "启用界面例外", "开启后，下方选中的界面始终显示状态栏", StatusScreenPolicy.enabled, p)
        group.addSetting(row, toggle)
        val list = LinearLayout(activity).apply { orientation = LinearLayout.VERTICAL }
        group.addSetting(list)
        fun apply() {
            StatusScreenRules.changed()
            Hooks.applyStatusBarPolicy(Hooks.gCurrentActivity)
        }
        fun rebuild() {
            list.removeAllViews()
            for (screen in StatusScreenPolicy.choices()) {
                val description = when {
                    screen.key.startsWith("tab:") -> "仅这个底部入口；进入独立播放页后不沿用"
                    screen.key == "page:settings" -> "红果设置及设置子页"
                    screen.key.startsWith("activity:") -> "整个 Activity：" + screen.key.substringAfter(':')
                    else -> "可见 Fragment：" + screen.key.substringAfter(':')
                }
                val (item, selected) = Hooks.makePanelRow(activity, "${screen.title} · 保留状态栏", description,
                    screen.key in StatusScreenPolicy.keys, p)
                item.alpha = if (StatusScreenPolicy.enabled) 1f else 0.5f
                selected.isEnabled = StatusScreenPolicy.enabled
                selected.setOnCheckedChangeListener { _, checked ->
                    StatusScreenPolicy.setSelected(Hooks.gPrefs, screen.key, checked)
                    apply()
                }
                item.setOnClickListener { if (selected.isEnabled) selected.isChecked = !selected.isChecked }
                list.addView(item, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Hooks.dp(activity, 8f) })
            }
        }
        toggle.setOnCheckedChangeListener { _, checked ->
            StatusScreenPolicy.setEnabled(Hooks.gPrefs, checked)
            if (!checked) StatusScreenRules.stopWatching()
            rebuild()
            group.refreshSummary()
            apply()
        }
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        val current = captured.firstOrNull { it.key.startsWith("tab:") } ?: captured.lastOrNull { it.key.startsWith("fragment:") }
            ?: captured.firstOrNull { it.key.startsWith("activity:") }
        val add = Button(activity).apply {
            text = "将当前界面加入保留名单"
            isAllCaps = false
            setOnClickListener {
                if (current == null) return@setOnClickListener
                StatusScreenPolicy.setSelected(Hooks.gPrefs, current.key, true)
                rebuild()
                apply()
                Toast.makeText(activity, "已添加：${current.title}；需启用界面例外才生效", Toast.LENGTH_SHORT).show()
            }
        }
        group.addSetting(add)
        group.addSetting(Button(activity).apply {
            text = "手动添加 Activity / Fragment"
            isAllCaps = false
            setOnClickListener { manual(activity, p) { rebuild(); apply() } }
        })
        group.addSetting(PanelUi.text(activity, "开启即保留。默认选中剧场、我的、设置；例外功能默认关闭。访问其他页面后重开本面板，可选择已识别界面。Activity 规则包含整个窗口，Fragment 规则只匹配当前可见页面。", 12f, p.textSecondary))
        rebuild()
    }

    private fun manual(activity: Activity, p: PanelPalette, saved: () -> Unit) {
        val dialog = SmoothDialog(activity)
        val sheet = PanelSheet(activity, p, "添加自定义界面", "填写完整类名；不支持通配符，不改变其他软件")
        val input = EditText(activity).apply {
            hint = "activity:完整类名 或 fragment:完整类名"
            setTextColor(p.text)
            setHintTextColor(p.textSecondary)
            maxLines = 3
            setSingleLine(false)
            contentDescription = "界面规则"
        }
        sheet.content.addView(input, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        sheet.setAction("添加到保留名单") {
            val key = input.text.toString().trim()
            if ((!key.startsWith("activity:") && !key.startsWith("fragment:")) || !StatusScreenPolicy.valid(key)) {
                input.error = "请填写 activity:完整类名 或 fragment:完整类名"
                return@setAction
            }
            StatusScreenPolicy.remember(Hooks.gPrefs, listOf(StatusScreen(key, key.substringAfterLast('.'))))
            StatusScreenPolicy.setSelected(Hooks.gPrefs, key, true)
            saved()
            dialog.dismiss()
        }
        dialog.setContentView(sheet)
        dialog.configureWindow(widthFraction = 0.9f, heightFraction = 0.5f, dimAmount = 0.66f)
        dialog.show()
    }
}
