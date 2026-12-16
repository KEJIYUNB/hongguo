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
            val sheet = PanelSheet(act, p, "个人功能区", "编辑资料下方的推广横幅和功能按钮")
            sheet.tag = "KEJIYU_PANEL_ROOT"
            val body = sheet.content
            val (bannerRow, bannerSwitch) = Hooks.makePanelRow(act, "隐藏个人页推广横幅",
                "只隐藏消息、追更旁的图卡。当前没有横幅也可提前开启，不用打开下方开关。", MineCardsControls.hideBanner, p)
            bannerSwitch.setOnCheckedChangeListener { _, enabled ->
                MineCardsControls.setHideBanner(Hooks.gPrefs, enabled)
            }
            bannerRow.setOnClickListener { bannerSwitch.isChecked = !bannerSwitch.isChecked }
            body.addView(bannerRow)
            val (enableRow, enableSwitch) = Hooks.makePanelRow(act, "隐藏个人功能区",
                "默认隐藏整排，包括横幅、消息和追更", MineCardsControls.enabled, p)
            body.addView(enableRow)
            val (modeRow, modeSwitch) = Hooks.makePanelRow(act, "只屏蔽选中的按钮",
                "开启后按名单隐藏按钮，横幅由上方开关控制", MineCardsControls.individual, p)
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
                "按钮名单来自“我的”页面。新按钮默认显示，暂时消失的按钮保留原设置。整排隐藏时仍能读取名单。\n\n这些设置不删除消息、订单或观看历史。关闭模块总开关可恢复原生显示。",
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
