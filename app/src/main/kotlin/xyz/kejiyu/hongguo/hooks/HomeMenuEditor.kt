package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.Gravity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object HomeMenuEditor {
    fun show(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "首页左侧菜单", "自动读取实际区块 · 开启即屏蔽整块或整行")
            sheet.tag = "KEJIYU_PANEL_ROOT"
            val body = sheet.content
            val (modeRow, modeSwitch) = Hooks.makePanelRow(act, "逐个屏蔽侧栏内容",
                "关闭后保留名单，并恢复原生侧栏内容", HomeMenuControls.enabled, p)
            body.addView(modeRow)
            val (wholeRow, wholeSwitch) = Hooks.makePanelRow(act, "隐藏整个侧栏界面",
                "禁止打开首页左侧三横杠抽屉，并清空已有内容", HomeMenuControls.hideWhole, p)
            body.addView(wholeRow)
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
                val choices = HomeMenuControls.choices()
                if (choices.isEmpty()) {
                    group.addSetting(PanelUi.text(act, "请先点开一次首页左上角三横杠菜单，待内容加载后返回这里。",
                        12f, p.textSecondary).apply {
                        setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 12f), Hooks.dp(act, 8f), Hooks.dp(act, 12f))
                    })
                }
                for (item in choices) {
                    val (row, toggle) = Hooks.makePanelRow(act, item.title, "",
                        item.key in HomeMenuControls.hidden, p)
                    toggle.setOnCheckedChangeListener { _, hidden ->
                        HomeMenuControls.setHidden(Hooks.gPrefs, item.key, hidden)
                        group.refreshSummary()
                    }
                    row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
                    group.addSetting(row, toggle)
                    rows.add(row to toggle)
                }
                status.text = HomeMenuControls.status()
                group.refreshSummary()
                refreshRows()
            }
            modeSwitch.setOnCheckedChangeListener { _, value ->
                HomeMenuControls.setEnabled(Hooks.gPrefs, value)
                refreshRows()
            }
            modeRow.setOnClickListener { modeSwitch.isChecked = !modeSwitch.isChecked }
            wholeSwitch.setOnCheckedChangeListener { _, value ->
                HomeMenuControls.setHideWhole(Hooks.gPrefs, value)
            }
            wholeRow.setOnClickListener { wholeSwitch.isChecked = !wholeSwitch.isChecked }
            body.addView(status)
            body.addView(PanelUi.text(act, "重新读取当前名单", 14f, p.accent, true).apply {
                minimumHeight = Hooks.dp(act, 48f)
                gravity = Gravity.CENTER
                isFocusable = true
                background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                setOnClickListener { populate() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            body.addView(PanelUi.text(act,
                "这里只控制首页左上角三横杠打开的左侧菜单，不影响“我的”页面侧栏、底部 Tab 或其他页面。名单来自宿主实际加载的数据，不预设按钮名称或位置。\n\n隐藏区块时不保留标题、卡片或空白占位；隐藏常用功能按钮时不保留图标、箭头或空白占位；不删除对应功能。新入口默认显示，暂时消失的入口保留原屏蔽设置。取消勾选、关闭逐个屏蔽或关闭模块总开关后恢复原生菜单。\n\n“隐藏整个侧栏界面”会阻止抽屉打开并清空内容，仍需配合“隐藏首页左侧菜单”隐藏三横杠入口。可从宿主原生设置页的模块入口恢复名单。",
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
            LogUtil.error("首页左侧菜单设置", error)
        }
    }
}
