package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.ColorStateList
import android.text.InputType
import android.view.View
import android.view.ViewGroup
import android.view.inputmethod.EditorInfo
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import xyz.kejiyu.hongguo.BuildConfig
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object WebDavBackupEditor {
    fun show(act: Activity, p: PanelPalette, onChanged: () -> Unit = {}) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "配置备份到 WebDAV", "备份模块全部开关；不含 WebDAV 账号密码")
            val body = sheet.content
            val (urlBox, urlInput) = field(act, p, "服务器地址", "https://dav.jianguoyun.com/dav/", WebDavBackupStore.url, false)
            val (userBox, userInput) = field(act, p, "账号", "邮箱或用户名", WebDavBackupStore.user, false)
            val (passwordBox, passwordInput) = field(act, p, "密码", "应用密码", WebDavBackupStore.password, true)
            val (dirBox, dirInput) = field(act, p, "远程目录", WebDavBackupStore.DEFAULT_DIR, WebDavBackupStore.dir, false)
            for (box in listOf(urlBox, userBox, passwordBox, dirBox)) {
                body.addView(box, LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { bottomMargin = Hooks.dp(act, 12f) })
            }

            val (historyRow, historySwitch) = Hooks.makePanelRow(
                act, "保留历史备份", "每次备份另存带时间的副本，最多保留 10 份", WebDavBackupStore.history, p,
            )
            historyRow.setOnClickListener { historySwitch.isChecked = !historySwitch.isChecked }
            body.addView(historyRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = Hooks.dp(act, 12f) })

            val (autoRow, autoSwitch) = Hooks.makePanelRow(
                act, "自动备份", WebDavBackupStore.autoSummary(), false, p, hasSubmenu = true,
            )
            autoSwitch.visibility = View.GONE
            autoRow.setOnClickListener {
                WebDavAutoBackupEditor.show(act, p) {
                    val labels = autoRow.getChildAt(0) as? ViewGroup
                    (labels?.getChildAt(1) as? TextView)?.text = WebDavBackupStore.autoSummary()
                    onChanged()
                }
            }
            body.addView(autoRow, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = Hooks.dp(act, 12f) })

            val status = PanelUi.text(act, WebDavBackupStore.statusText(), 12f, p.textSecondary).apply {
                setPadding(Hooks.dp(act, 6f), Hooks.dp(act, 4f), Hooks.dp(act, 6f), Hooks.dp(act, 10f))
            }
            body.addView(status, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ))

            val buttons = ArrayList<Button>()
            fun button(title: String, primary: Boolean): Button = Button(act).apply {
                text = title
                isAllCaps = false
                textSize = 14f
                minimumHeight = Hooks.dp(act, 46f)
                background = PanelUi.ripple(act, if (primary) p.accentSoft else p.surfaceAlt, 14f, p)
                setTextColor(p.text)
                buttons.add(this)
            }
            fun setButtonsEnabled(enabled: Boolean) {
                for (item in buttons) item.isEnabled = enabled
            }
            fun busy(message: String) {
                status.text = message
                setButtonsEnabled(false)
            }
            fun idle(message: String) {
                status.text = message
                setButtonsEnabled(true)
            }

            fun saveInputs(): Boolean {
                val url = urlInput.text.toString().trim()
                if (url.isNotEmpty() && !WebDavBackupStore.validUrl(url)) {
                    urlInput.error = "需以 http:// 或 https:// 开头并包含域名"
                    return false
                }
                urlInput.error = null
                WebDavBackupStore.save(
                    Hooks.gPrefs, url, userInput.text.toString(), passwordInput.text.toString(),
                    dirInput.text.toString(), historySwitch.isChecked,
                )
                return true
            }

            val test = button("测试连通性", false)
            test.setOnClickListener {
                if (!saveInputs()) return@setOnClickListener
                busy("正在测试连接…")
                WebDavBackup.ping { _, message ->
                    Hooks.mainHandler.post {
                        idle(message)
                        Toast.makeText(act, message, Toast.LENGTH_SHORT).show()
                    }
                }
            }
            body.addView(test, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = Hooks.dp(act, 8f) })

            val backup = button("立即备份到 WebDAV", true)
            backup.setOnClickListener {
                if (!saveInputs()) return@setOnClickListener
                val prefs = Hooks.gPrefs
                if (prefs == null) {
                    idle("配置尚未就绪，请重开面板")
                    return@setOnClickListener
                }
                busy("正在备份到 WebDAV…")
                WebDavBackup.upload(prefs, BuildConfig.VERSION_NAME) { ok, message ->
                    Hooks.mainHandler.post {
                        idle(if (ok) "$message\n${WebDavBackupStore.statusText()}" else message)
                        Toast.makeText(act, message, Toast.LENGTH_SHORT).show()
                        if (ok) onChanged()
                    }
                }
            }
            body.addView(backup, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = Hooks.dp(act, 8f) })

            val restore = button("从 WebDAV 恢复", false)
            restore.setOnClickListener {
                if (!saveInputs()) return@setOnClickListener
                confirm(act, p, "从 WebDAV 恢复", "云端备份会覆盖当前全部开关，并立即重新加载配置") {
                    val prefs = Hooks.gPrefs
                    if (prefs == null) {
                        idle("配置尚未就绪，请重开面板")
                        return@confirm
                    }
                    busy("正在读取云端备份…")
                    WebDavBackup.download(prefs) { ok, message ->
                        Hooks.mainHandler.post {
                            if (ok) {
                                Hooks.reloadConfig(act.applicationContext)
                                onChanged()
                            }
                            idle(if (ok) "$message\n${WebDavBackupStore.statusText()}" else message)
                            Toast.makeText(act, message, Toast.LENGTH_SHORT).show()
                        }
                    }
                }
            }
            body.addView(restore, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = Hooks.dp(act, 8f) })

            val save = button("保存设置", false)
            save.setOnClickListener {
                if (!saveInputs()) return@setOnClickListener
                idle("设置已保存\n${WebDavBackupStore.statusText()}")
                onChanged()
                Toast.makeText(act, "WebDAV 设置已保存", Toast.LENGTH_SHORT).show()
            }
            body.addView(save, LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = Hooks.dp(act, 8f) })

            sheet.setAction("关闭") { dialog.dismiss() }
            dialog.setContentView(sheet)
            dialog.configureWindow(
                widthFraction = 0.90f,
                heightFraction = 0.86f,
                dimAmount = 0.66f,
                softInputMode = android.view.WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE or
                    android.view.WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN,
            )
            dialog.show()
        } catch (e: Exception) {
            LogUtil.error("配置备份", e)
        }
    }

    private fun confirm(act: Activity, p: PanelPalette, title: String, detail: String, onConfirm: () -> Unit) {
        val dialog = SmoothDialog(act)
        val sheet = PanelSheet(act, p, title, detail)
        sheet.content.addView(PanelUi.text(
            act,
            "恢复后 WebDAV 地址、账号、密码保持本机当前设置不变；其余开关以云端备份为准。",
            13f, p.text,
        ).apply { setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 8f), Hooks.dp(act, 4f), Hooks.dp(act, 8f)) })
        sheet.setAction("确认恢复") {
            dialog.dismiss()
            onConfirm()
        }
        dialog.setContentView(sheet)
        dialog.configureWindow(widthFraction = 0.86f, heightFraction = 0.46f, dimAmount = 0.66f)
        dialog.show()
    }

    private fun field(
        act: Activity,
        p: PanelPalette,
        label: String,
        placeholder: String,
        value: String,
        secret: Boolean,
    ): Pair<LinearLayout, EditText> {
        val box = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
        box.addView(PanelUi.text(act, label, 12.5f, p.textSecondary).apply {
            setPadding(Hooks.dp(act, 4f), 0, 0, Hooks.dp(act, 6f))
        })
        val input = EditText(act).apply {
            inputType = if (secret) {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            } else {
                InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS
            }
            setSingleLine(true)
            textSize = 14.5f
            setTextColor(p.text)
            setHintTextColor(p.textSecondary)
            backgroundTintList = ColorStateList.valueOf(p.accent)
            setPadding(Hooks.dp(act, 6f), Hooks.dp(act, 8f), Hooks.dp(act, 8f), Hooks.dp(act, 8f))
            minimumHeight = Hooks.dp(act, 48f)
            hint = placeholder
            setText(value)
            contentDescription = label
            imeOptions = EditorInfo.IME_ACTION_DONE
        }
        box.addView(input, LinearLayout.LayoutParams(
            ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT,
        ))
        return box to input
    }
}
