package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object MineSidebarEditor {
    fun show(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "我的侧边栏", "自动读取实际入口 · 开启即屏蔽整行")
            sheet.tag = "KEJIYU_PANEL_ROOT"
            val body = sheet.content
            val (modeRow, modeSwitch) = Hooks.makePanelRow(act, "逐个屏蔽侧栏入口",
                "关闭后保留名单，并恢复原生侧栏列表", MineSidebarControls.enabled, p)
            body.addView(modeRow)
            val listHost = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            var group = PanelSection(act, "屏蔽名单", p, true)
            body.addView(listHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Hooks.dp(act, 12f) })
            val rows = ArrayList<Pair<LinearLayout, Switch>>()
            val status = PanelUi.text(act, "", 12f, p.textSecondary).apply {
                setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 12f), Hooks.dp(act, 8f), Hooks.dp(act, 12f))
            }
            fun refreshRows() {
                rows.forEach { (row, toggle) ->
                    row.isEnabled = modeSwitch.isChecked
                    row.alpha = if (modeSwitch.isChecked) 1f else 0.45f
                    toggle.isEnabled = modeSwitch.isChecked
                }
            }
            fun populate() {
                listHost.removeAllViews()
                group = PanelSection(act, "屏蔽名单", p, true)
                listHost.addView(group)
                rows.clear()
                val choices = MineSidebarControls.choices()
                if (choices.isEmpty()) {
                    group.addSetting(PanelUi.text(act, "请先展开“我的”页面右侧侧栏，待入口加载后返回这里。",
                        12f, p.textSecondary).apply {
                        setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 12f), Hooks.dp(act, 8f), Hooks.dp(act, 12f))
                    })
                }
                for (item in choices) {
                    val (row, toggle) = Hooks.makePanelRow(act, item.title, "", item.key in MineSidebarControls.hidden, p)
                    toggle.setOnCheckedChangeListener { _, hidden ->
                        MineSidebarControls.setHidden(Hooks.gPrefs, item.key, hidden)
                        group.refreshSummary()
                    }
                    row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
                    group.addSetting(row, toggle)
                    rows.add(row to toggle)
                }
                status.text = MineSidebarControls.status()
                group.refreshSummary()
                refreshRows()
            }
            modeSwitch.setOnCheckedChangeListener { _, value ->
                MineSidebarControls.setEnabled(Hooks.gPrefs, value)
                refreshRows()
            }
            modeRow.setOnClickListener { modeSwitch.isChecked = !modeSwitch.isChecked }
            body.addView(status)
            body.addView(PanelUi.text(act, "重新读取当前名单", 14f, p.accent, true).apply {
                minimumHeight = Hooks.dp(act, 48f)
                gravity = android.view.Gravity.CENTER
                isFocusable = true
                background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                setOnClickListener { populate() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            body.addView(PanelUi.text(act,
                "这里只控制“我的”页面右侧侧栏，不影响首页左侧菜单、底部 Tab 或其他页面。名单来自宿主实际加载的数据，不预设按钮名称或位置。\n\n隐藏的是整行入口，不会保留图标、箭头或空白占位；不删除对应功能。新入口默认显示，暂时消失的入口保留原屏蔽设置。取消勾选、关闭逐项屏蔽或关闭模块总开关后恢复原生列表。\n\n底部隐私协议链接不属于功能列表，本次保持原样。可从宿主原生设置页的模块入口恢复名单。",
                12f, p.textSecondary).apply {
                setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 14f), Hooks.dp(act, 4f), Hooks.dp(act, 4f))
            })
            sheet.setAction { dialog.dismissAfter {} }
            populate()
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.82f, dimAmount = 0.66f)
            dialog.show()
        } catch (error: Throwable) {
            LogUtil.error("我的侧边栏设置", error)
        }
    }
}
