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
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object WebDavAutoBackupEditor {
    private const val TAG = "KEJIYU_WEBDAV_AUTO"

    fun show(act: Activity, p: PanelPalette, onSaved: () -> Unit) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "自动备份", "WebDAV 自动备份 · 只在红果主进程运行时执行")
            sheet.tag = TAG
            val body = sheet.content

            body.addView(PanelUi.text(act, "备份方式", 14f, p.text, true).apply {
                isAccessibilityHeading = true
            })
            val intervalBox = LinearLayout(act).apply {
                orientation = LinearLayout.VERTICAL
                setPadding(0, Hooks.dp(act, 4f), 0, Hooks.dp(act, 4f))
                tag = TAG + "_INTERVAL"
            }
            val modes = listOf(
                WebDavBackupStore.AUTO_OFF to "关闭自动备份",
                WebDavBackupStore.AUTO_TIMED to "按时间备份",
                WebDavBackupStore.AUTO_CHANGE to "修改后备份",
            )
            var selected = WebDavBackupStore.autoMode
            fun syncInterval() {
                intervalBox.visibility = if (selected == WebDavBackupStore.AUTO_TIMED) View.VISIBLE else View.GONE
            }
            val group = RadioGroup(act).apply {
                orientation = RadioGroup.VERTICAL
                tag = TAG + "_MODE"
            }
            for ((mode, title) in modes) {
                val button = RadioButton(act).apply {
                    id = View.generateViewId()
                    tag = mode
                    text = title
                    textSize = 14f
                    setTextColor(p.text)
                    buttonTintList = ColorStateList(
                        arrayOf(intArrayOf(android.R.attr.state_checked), intArrayOf()),
                        intArrayOf(p.accent, p.textSecondary),
                    )
                    minimumHeight = Hooks.dp(act, 48f)
                    isChecked = WebDavBackupStore.autoMode == mode
                }
                button.setOnCheckedChangeListener { _, checked ->
                    if (checked) {
                        selected = mode
                        syncInterval()
                    }
                }
                group.addView(button, LinearLayout.LayoutParams(-1, -2))
            }
            body.addView(group, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))

            val input = EditText(act).apply {
                id = View.generateViewId()
                tag = TAG + "_MINUTES"
                inputType = InputType.TYPE_CLASS_NUMBER
                setSingleLine(true)
                textSize = 14.5f
                setTextColor(p.text)
                setHintTextColor(p.textSecondary)
                backgroundTintList = ColorStateList.valueOf(p.accent)
                minimumHeight = Hooks.dp(act, 52f)
                setText(WebDavBackupStore.autoMinutes.toString())
                setSelectAllOnFocus(true)
                contentDescription = "备份间隔分钟"
            }
            intervalBox.addView(PanelUi.text(act,
                "备份间隔（分钟，${WebDavBackupStore.AUTO_MIN_MINUTES}～${WebDavBackupStore.AUTO_MAX_MINUTES}）",
                14f, p.text, true).apply { labelFor = input.id })
            intervalBox.addView(input, LinearLayout.LayoutParams(-1, -2))
            val presets = LinearLayout(act).apply {
                orientation = LinearLayout.HORIZONTAL
                setPadding(0, Hooks.dp(act, 10f), 0, Hooks.dp(act, 10f))
            }
            for ((label, minutes) in listOf("30 分" to 30, "1 小时" to 60, "6 小时" to 360, "24 小时" to 1440)) {
                presets.addView(PanelUi.text(act, label, 13f, p.accent, true).apply {
                    gravity = Gravity.CENTER
                    isFocusable = true
                    minimumHeight = Hooks.dp(act, 44f)
                    background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                    setOnClickListener { input.setText(minutes.toString()); input.error = null }
                }, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = Hooks.dp(act, 4f)
                })
            }
            intervalBox.addView(presets)
            body.addView(intervalBox, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))
            syncInterval()

            body.addView(PanelUi.text(act,
                "按时间备份：红果运行时每分钟检查一次，距上次成功备份超过设定间隔就上传；进程被系统结束后，下次打开会补做。修改后备份：任一开关或输入项改动后约 4 秒自动上传，连续改动只上传一次。自动备份沿用本页的服务器地址、账号、密码和远程目录，备份内容与手动备份相同；请先保存设置并确认能够连通。",
                13f, p.textSecondary).apply {
                setPadding(0, Hooks.dp(act, 6f), 0, Hooks.dp(act, 10f))
            })

            val status = PanelUi.text(act, WebDavBackupStore.statusText(), 12f, p.textSecondary).apply {
                setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 10f))
            }
            body.addView(status, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))

            fun validate(): Int? {
                if (selected != WebDavBackupStore.AUTO_TIMED) return WebDavBackupStore.autoMinutes
                val minutes = input.text.toString().trim().toIntOrNull()
                if (minutes == null || minutes < WebDavBackupStore.AUTO_MIN_MINUTES ||
                    minutes > WebDavBackupStore.AUTO_MAX_MINUTES) {
                    input.error = "请输入 ${WebDavBackupStore.AUTO_MIN_MINUTES}～${WebDavBackupStore.AUTO_MAX_MINUTES} 的整数分钟"
                    return null
                }
                input.error = null
                return minutes
            }
            input.setOnFocusChangeListener { _, focused -> if (!focused) validate() }

            sheet.setAction("保存设置") {
                val minutes = validate() ?: return@setAction
                WebDavBackupStore.saveAuto(Hooks.gPrefs, selected, minutes)
                WebDavAutoBackup.refresh()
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
            dialog.configureWindow(
                widthFraction = 0.90f,
                heightFraction = 0.78f,
                dimAmount = 0.35f,
                softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE,
            )
            dialog.show()
        } catch (e: Exception) {
            LogUtil.error("自动备份", e)
        }
    }
}
