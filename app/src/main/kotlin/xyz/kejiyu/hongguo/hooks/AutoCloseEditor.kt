package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import xyz.kejiyu.hongguo.SmoothDialog

internal object AutoCloseEditor {
    fun show(act: Activity, p: PanelPalette, timed: Boolean, onSaved: () -> Unit) {
        AutoClose.bind(act)
        val dialog = SmoothDialog(act)
        val sheet = PanelSheet(act, p, if (timed) "定时关闭" else "无触控自动关闭", "实验性功能 · 时间单位：分钟")
        sheet.tag = "KEJIYU_AUTO_CLOSE_EDITOR"
        sheet.content.addView(AutoCloseStatusText(act, p, timed).apply {
            setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 12f))
        })
        val description = if (timed) "只累计在红果内的使用时间，触摸不会重置。切到后台或息屏后暂停，返回继续；保存设置或重新开启后重算。"
            else "只在红果内计时，页面、弹窗及浮层内触摸都会重置。切到后台或息屏后暂停，返回继续；静止按住也会计时。"
        sheet.content.addView(PanelUi.text(act, description, 13f, p.textSecondary).apply {
            setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 16f))
        })
        val input = EditText(act).apply {
            id = View.generateViewId()
            tag = "KEJIYU_AUTO_CLOSE_MINUTES"
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setTextColor(p.text)
            setHintTextColor(p.textSecondary)
            backgroundTintList = ColorStateList.valueOf(p.accent)
            minimumHeight = Hooks.dp(act, 56f)
            setText(AutoCloseStore.minutes(timed).toString())
            setSelectAllOnFocus(true)
        }
        sheet.content.addView(PanelUi.text(act, "关闭时间（分钟，1～1440）", 14f, p.text, true).apply { labelFor = input.id })
        sheet.content.addView(input, LinearLayout.LayoutParams(-1, -2))
        fun validate(): Int? {
            val minutes = AutoClosePolicy.parseMinutes(input.text.toString())
            input.error = if (minutes == null) "请输入 1～1440 的整数分钟" else null
            return minutes
        }
        input.setOnFocusChangeListener { _, focused -> if (!focused) validate() }
        val choices = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Hooks.dp(act, 12f), 0, Hooks.dp(act, 12f))
        }
        for (minutes in intArrayOf(15, 30, 60, 120)) {
            choices.addView(PanelUi.text(act, "$minutes 分", 13f, p.accent, true).apply {
                gravity = Gravity.CENTER
                isFocusable = true
                minimumHeight = Hooks.dp(act, 48f)
                background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                setOnClickListener { input.setText(minutes.toString()); input.error = null }
            }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                marginEnd = Hooks.dp(act, 4f)
            })
        }
        sheet.content.addView(choices)
        sheet.content.addView(PanelUi.text(act, "到时执行", 14f, p.text, true).apply { isAccessibilityHeading = true })
        val actions = RadioGroup(act).apply {
            orientation = RadioGroup.VERTICAL
            tag = "KEJIYU_AUTO_CLOSE_ACTION"
        }
        for (action in AutoCloseAction.entries) {
            actions.addView(RadioButton(act).apply {
                id = View.generateViewId()
                tag = action.value
                text = action.title
                textSize = 14f
                setTextColor(p.text)
                buttonTintList = ColorStateList(arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                    intArrayOf(p.accent, p.textSecondary))
                minimumHeight = Hooks.dp(act, 48f)
                isChecked = AutoCloseStore.action(timed) == action
            }, LinearLayout.LayoutParams(-1, -2))
        }
        sheet.content.addView(actions)
        val reminder = PanelUi.text(act, "", 14f, p.accent, true).apply {
            tag = "KEJIYU_AUTO_CLOSE_REMINDER_MENU"
            gravity = Gravity.CENTER_VERTICAL
            isFocusable = true
            minimumHeight = Hooks.dp(act, 56f)
            setPadding(Hooks.dp(act, 12f), 0, Hooks.dp(act, 12f), 0)
            background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
        }
        fun refreshReminder() {
            val seconds = AutoCloseStore.reminderSeconds(timed)
            reminder.text = "关闭前提醒 · " + if (seconds == 0) "未开启 ›" else "剩余 $seconds 秒时提醒 ›"
        }
        refreshReminder()
        reminder.setOnClickListener { showReminder(act, p, timed) { refreshReminder(); onSaved() } }
        sheet.content.addView(reminder, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Hooks.dp(act, 8f) })
        sheet.content.addView(PanelUi.text(act,
            "直接结束进程：关闭红果页面并结束主进程播放。退出到桌面：保留进程和页面，不主动停止后台播放。两个定时条件同时开启时，按先到期条件的选择执行。执行关闭后再次进入红果，开始新一轮计时。需要开启模块总开关和对应开关。",
            12f, p.textSecondary).apply {
            setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 16f))
        })
        sheet.setAction("保存设置") {
            val minutes = validate() ?: return@setAction
            val action = AutoCloseAction.parse(actions.findViewById<RadioButton>(actions.checkedRadioButtonId)?.tag as? String)
            AutoCloseStore.setMinutes(Hooks.gPrefs, timed, minutes, action)
            onSaved()
            dialog.dismiss()
        }
        sheet.content.addView(PanelUi.text(act, "取消", 14f, p.textSecondary).apply {
            gravity = Gravity.CENTER
            isFocusable = true
            minimumHeight = Hooks.dp(act, 48f)
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Hooks.dp(act, 8f) })
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.84f, dimAmount = 0.35f,
            softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
    }

    private fun showReminder(act: Activity, p: PanelPalette, timed: Boolean, onSaved: () -> Unit) {
        val dialog = SmoothDialog(act)
        val sheet = PanelSheet(act, p, "关闭前提醒", if (timed) "定时关闭 · 单位：秒" else "无触控自动关闭 · 单位：秒")
        sheet.tag = "KEJIYU_AUTO_CLOSE_REMINDER_EDITOR"
        sheet.content.addView(AutoCloseStatusText(act, p, timed).apply {
            setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 12f))
        })
        val input = EditText(act).apply {
            id = View.generateViewId()
            tag = "KEJIYU_AUTO_CLOSE_REMINDER_SECONDS"
            inputType = InputType.TYPE_CLASS_NUMBER
            setSingleLine(true)
            setTextColor(p.text)
            setHintTextColor(p.textSecondary)
            backgroundTintList = ColorStateList.valueOf(p.accent)
            minimumHeight = Hooks.dp(act, 56f)
            setText(AutoCloseStore.reminderSeconds(timed).toString())
            setSelectAllOnFocus(true)
        }
        sheet.content.addView(PanelUi.text(act, "剩余多少秒时提醒（0～86400，0 为关闭）", 14f, p.text, true).apply { labelFor = input.id })
        sheet.content.addView(input, LinearLayout.LayoutParams(-1, -2))
        fun validate(): Int? {
            val seconds = AutoClosePolicy.parseReminderSeconds(input.text.toString())
            input.error = if (seconds == null) "请输入 0～86400 的整数秒，0 为关闭提醒" else null
            return seconds
        }
        input.setOnFocusChangeListener { _, focused -> if (!focused) validate() }
        val choices = LinearLayout(act).apply {
            orientation = LinearLayout.HORIZONTAL
            setPadding(0, Hooks.dp(act, 12f), 0, Hooks.dp(act, 12f))
        }
        for (seconds in intArrayOf(0, 5, 10, 30, 60)) {
            choices.addView(PanelUi.text(act, if (seconds == 0) "关闭" else "$seconds 秒", 13f, p.accent, true).apply {
                gravity = Gravity.CENTER
                isFocusable = true
                minimumHeight = Hooks.dp(act, 48f)
                background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                setOnClickListener { input.setText(seconds.toString()); input.error = null }
            }, LinearLayout.LayoutParams(0, -2, 1f).apply { marginEnd = Hooks.dp(act, 4f) })
        }
        sheet.content.addView(choices)
        sheet.content.addView(PanelUi.text(act,
            "例如填写 10，会在剩余 10 秒时提示“剩余 10 秒，即将结束红果进程”或“即将退出到桌面”。每轮只提醒一次，切到后台暂停。当前剩余时间不足设定秒数时立即提醒实际剩余秒数。两个条件同时开启时，只提醒先到期的条件。保存提醒不会重置倒计时，也不会开启定时功能。",
            13f, p.textSecondary))
        sheet.setAction("保存提醒") {
            val seconds = validate() ?: return@setAction
            AutoCloseStore.setReminderSeconds(Hooks.gPrefs, timed, seconds)
            onSaved()
            dialog.dismiss()
        }
        sheet.content.addView(PanelUi.text(act, "取消", 14f, p.textSecondary).apply {
            gravity = Gravity.CENTER
            isFocusable = true
            minimumHeight = Hooks.dp(act, 48f)
            setOnClickListener { dialog.dismiss() }
        }, LinearLayout.LayoutParams(-1, -2).apply { topMargin = Hooks.dp(act, 8f) })
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.78f, dimAmount = 0.35f,
            softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE)
        dialog.show()
    }

}
