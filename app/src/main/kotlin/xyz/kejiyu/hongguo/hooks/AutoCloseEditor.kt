package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.ColorStateList
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import xyz.kejiyu.hongguo.SmoothDialog

internal object AutoCloseEditor {
    fun show(act: Activity, p: PanelPalette, timed: Boolean, onSaved: () -> Unit) {
        AutoClose.bind(act)
        val dialog = SmoothDialog(act)
        val sheet = PanelSheet(act, p, if (timed) "定时关闭" else "无触控自动关闭", "实验性功能 · 时间单位：分钟")
        sheet.tag = "KEJIYU_AUTO_CLOSE_EDITOR"
        sheet.content.addView(PanelUi.text(act, "当前状态：${AutoClose.status(timed)}", 13f, p.accent, true).apply {
            setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 12f))
        })
        val description = if (timed) "开启后按设定时长倒计时，触摸不会重置。每次打开红果重新计时；保存时间或重新开启此项后重算。"
            else "从开启或最近一次触摸开始计时，页面、弹窗及浮层内触摸都会重置。只按最近一次触摸事件计时，静止按住也不会无限暂停计时。"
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
        sheet.content.addView(PanelUi.text(act,
            "需要开启模块总开关和对应开关。两个条件同时开启时，先到期的生效。切到后台不会暂停计时；息屏或系统冻结可能延后，恢复运行时校验。到时结束红果主进程并停止该进程播放，不是系统级强行停止，也不影响其他软件。",
            12f, p.textSecondary).apply {
            setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 16f))
        })
        sheet.setAction("保存时间") {
            val minutes = validate() ?: return@setAction
            AutoCloseStore.setMinutes(Hooks.gPrefs, timed, minutes)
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
}
