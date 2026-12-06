package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.widget.LinearLayout
import xyz.kejiyu.hongguo.SmoothDialog

internal object StartupPlaybackEditor {
    fun show(activity: Activity, palette: PanelPalette) {
        val dialog = SmoothDialog(activity)
        val sheet = PanelSheet(activity, palette, "打开后不自动播放", "启动暂停的扩展设置")
        sheet.tag = "KEJIYU_PANEL_ROOT"
        val (row, toggle) = PanelUi.row(activity, "暂停时不加入最近观看",
            "仅阻止启动自动暂停期间的新观看记录；手动点击播放后恢复正常记录，不删除原有记录", StartupHistory.enabled,
            palette, false, false)
        toggle.setOnCheckedChangeListener { _, enabled ->
            StartupHistory.enabled = enabled
            Hooks.savePref(StartupHistory.PREF, enabled)
        }
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        sheet.content.addView(row, LinearLayout.LayoutParams(-1, -2))
        sheet.content.addView(PanelUi.text(activity,
            "需要同时开启模块总开关和“打开后不自动播放”。仅针对模块保持的启动暂停，不是所有手动暂停。为避免首帧播放就入记录，启动保护期间的播放／暂停写入都会拦截；关闭扩展不补写，主动播放后沿用原生记录。已有最近观看条目不会被删除。",
            12f, palette.textSecondary).apply {
            setPadding(Hooks.dp(activity, 4f), Hooks.dp(activity, 14f), Hooks.dp(activity, 4f), Hooks.dp(activity, 4f))
        })
        sheet.setAction { dialog.dismiss() }
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.66f, dimAmount = 0.35f)
        dialog.show()
    }
}
