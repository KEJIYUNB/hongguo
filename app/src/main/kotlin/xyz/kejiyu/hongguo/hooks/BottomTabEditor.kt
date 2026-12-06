package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object BottomTabEditor {
    fun show(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "底部 Tab 栏", "按当前账号实际入口生成 · 开启即屏蔽")
            sheet.tag = "KEJIYU_PANEL_ROOT"
            Hooks.scanTreeBottomTabs(act.window.decorView)
            val body = sheet.content
            val (modeRow, modeSwitch) = Hooks.makePanelRow(act, "逐个屏蔽底部入口",
                "关闭后保留名单，但不再应用逐项屏蔽", Hooks.gBottomTabsIndividual, p)
            body.addView(modeRow)
            val group = PanelSection(act, "屏蔽名单", p, true)
            body.addView(group, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Hooks.dp(act, 12f) })
            val rows = ArrayList<Pair<LinearLayout, Switch>>()
            val choices = BottomTabControls.choices()
            if (choices.isEmpty()) {
                group.addSetting(PanelUi.text(act, "尚未发现底部入口。请先返回首页加载，再打开本菜单。",
                    12f, p.textSecondary).apply {
                    setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 12f), Hooks.dp(act, 8f), Hooks.dp(act, 12f))
                })
            }
            for (tab in choices) {
                val (row, toggle) = Hooks.makePanelRow(act, tab.title, "", tab.key in Hooks.gHiddenBottomTabs, p)
                toggle.setOnCheckedChangeListener { _, hidden ->
                    Hooks.gHiddenBottomTabs = if (hidden) Hooks.gHiddenBottomTabs + tab.key else Hooks.gHiddenBottomTabs - tab.key
                    Hooks.gPrefs?.edit()?.putString(Hooks.BOTTOM_TABS_BLOCKED_PREF,
                        BottomTabPolicy.encode(Hooks.gHiddenBottomTabs))?.apply()
                    group.refreshSummary()
                    Hooks.applyToCurrent()
                }
                row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
                group.addSetting(row, toggle)
                rows.add(row to toggle)
            }
            fun refreshRows() {
                rows.forEach { (row, toggle) ->
                    row.isEnabled = modeSwitch.isChecked
                    row.alpha = if (modeSwitch.isChecked) 1f else 0.45f
                    toggle.isEnabled = modeSwitch.isChecked
                }
            }
            modeSwitch.setOnCheckedChangeListener { _, enabled ->
                Hooks.gBottomTabsIndividual = enabled
                Hooks.savePref(Hooks.BOTTOM_TABS_MODE_PREF, enabled)
                refreshRows()
                Hooks.applyToCurrent()
            }
            modeRow.setOnClickListener { modeSwitch.isChecked = !modeSwitch.isChecked }
            body.addView(PanelUi.text(act,
                "“福利”等入口只在当前账号实际加载后出现，不按第几个按钮识别。新入口默认不屏蔽；原有屏蔽名单在入口暂时消失后保留。\n\n播放时按「隐藏底部 Tab 栏」隐藏整栏；开启暂停恢复后显示未勾选入口，逐项勾选的入口仍隐藏。「隐藏基础控件」不控制整条底栏。\n\n这里只隐藏入口，不删除页面，也不自动切换当前页面。若全部隐藏，可从宿主设置页的模块入口恢复。",
                12f, p.textSecondary).apply {
                setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 14f), Hooks.dp(act, 4f), Hooks.dp(act, 4f))
            })
            sheet.setAction { dialog.dismissAfter {} }
            refreshRows()
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.82f, dimAmount = 0.66f)
            dialog.show()
        } catch (error: Throwable) {
            LogUtil.error("底部 Tab 设置", error)
        }
    }
}
