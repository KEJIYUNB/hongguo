package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.Switch
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object MineCardsEditor {
    fun show(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "个人功能区", "编辑资料下方 · 商城、消息等实际按钮")
            sheet.tag = "KEJIYU_PANEL_ROOT"
            val body = sheet.content
            val (enableRow, enableSwitch) = Hooks.makePanelRow(act, "隐藏个人功能区",
                "默认隐藏整块；下方可切换为只隐藏选中按钮", MineCardsControls.enabled, p)
            body.addView(enableRow)
            val (modeRow, modeSwitch) = Hooks.makePanelRow(act, "只屏蔽选中的按钮",
                "关闭为整块隐藏；开启后只隐藏下方勾选项", MineCardsControls.individual, p)
            body.addView(modeRow)
            val listHost = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            body.addView(listHost, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Hooks.dp(act, 12f) })
            var group = PanelSection(act, "按钮屏蔽名单", p, true)
            val rows = ArrayList<Pair<LinearLayout, Switch>>()
            val status = PanelUi.text(act, "", 12f, p.textSecondary).apply {
                setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 12f), Hooks.dp(act, 8f), Hooks.dp(act, 12f))
            }
            fun refreshRows() {
                val enabled = enableSwitch.isChecked
                modeRow.isEnabled = enabled
                modeRow.alpha = if (enabled) 1f else 0.45f
                modeSwitch.isEnabled = enabled
                val individual = enabled && modeSwitch.isChecked
                rows.forEach { (row, toggle) ->
                    row.isEnabled = individual
                    row.alpha = if (individual) 1f else 0.45f
                    toggle.isEnabled = individual
                }
            }
            fun populate() {
                listHost.removeAllViews()
                group = PanelSection(act, "按钮屏蔽名单", p, true)
                listHost.addView(group)
                rows.clear()
                val choices = MineCardsControls.choices()
                if (choices.isEmpty()) group.addSetting(PanelUi.text(act,
                    "尚未读取按钮，请先进入“我的”主页加载，再返回此菜单。", 12f, p.textSecondary).apply {
                    setPadding(Hooks.dp(act, 8f), Hooks.dp(act, 12f), Hooks.dp(act, 8f), Hooks.dp(act, 12f))
                })
                for (item in choices) {
                    val (row, toggle) = Hooks.makePanelRow(act, item.title, "", item.key in MineCardsControls.hidden, p)
                    toggle.setOnCheckedChangeListener { _, hidden ->
                        MineCardsControls.setHidden(Hooks.gPrefs, item.key, hidden)
                        group.refreshSummary()
                    }
                    row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
                    group.addSetting(row, toggle)
                    rows.add(row to toggle)
                }
                status.text = MineCardsControls.status()
                group.refreshSummary()
                refreshRows()
            }
            enableSwitch.setOnCheckedChangeListener { _, enabled ->
                MineCardsControls.setEnabled(Hooks.gPrefs, enabled)
                refreshRows()
            }
            enableRow.setOnClickListener { enableSwitch.isChecked = !enableSwitch.isChecked }
            modeSwitch.setOnCheckedChangeListener { _, value ->
                MineCardsControls.setIndividual(Hooks.gPrefs, value)
                refreshRows()
            }
            modeRow.setOnClickListener { modeSwitch.isChecked = !modeSwitch.isChecked }
            body.addView(status)
            body.addView(PanelUi.text(act, "重新读取当前按钮", 14f, p.accent, true).apply {
                minimumHeight = Hooks.dp(act, 48f)
                gravity = android.view.Gravity.CENTER
                isFocusable = true
                background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                setOnClickListener { populate() }
            }, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            body.addView(PanelUi.text(act,
                "直接开启主设置时隐藏整个功能区，包括该区块的横幅和更多入口；开启“只屏蔽选中的按钮”后，只移除勾选的按钮，其余保留原生布局。\n\n按钮名称来自宿主实际加载的数据，不按按钮位置或固定名称匹配。新增按钮默认显示；暂时消失的按钮保留原设置。整块模式下仍会查询完整名单，不需要先把区块显示出来。\n\n此功能不隐藏头像、昵称、编辑资料、作品列表、底部导航或右侧栏，也不删除订单和消息。关闭本功能或模块总开关后恢复原生显示。",
                12f, p.textSecondary).apply {
                setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 14f), Hooks.dp(act, 4f), Hooks.dp(act, 4f))
            })
            sheet.setAction { dialog.dismissAfter {} }
            populate()
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.84f, dimAmount = 0.66f)
            dialog.show()
        } catch (error: Throwable) {
            LogUtil.error("个人功能区扩展设置", error)
        }
    }
}
