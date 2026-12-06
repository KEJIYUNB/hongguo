package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import xyz.kejiyu.hongguo.SmoothDialog

internal object DoubleTapCommentEditor {
    fun show(activity: Activity, palette: PanelPalette) {
        val dialog = SmoothDialog(activity)
        val sheet = PanelSheet(activity, palette, "双击打开评论区", "扩展设置 · 不改变原有竖屏双击功能")
        sheet.tag = "KEJIYU_PANEL_ROOT"
        val section = PanelSection(activity, "全屏播放", palette, true)
        val (row, toggle) = Hooks.makePanelRow(activity, "全屏时也可双击打开评论区",
            "在原生横屏全屏播放页打开当前视频评论；需同时开启上级双击功能", Hooks.gDoubleTapFullscreenOn, palette)
        section.addSetting(row, toggle)
        toggle.setOnCheckedChangeListener { _, checked ->
            Hooks.gDoubleTapFullscreenOn = checked
            Hooks.savePref(Hooks.DOUBLE_TAP_FULLSCREEN_PREF, checked)
            section.refreshSummary()
        }
        row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
        sheet.content.addView(section)
        sheet.setAction { dialog.dismiss() }
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.48f, dimAmount = 0.66f)
        dialog.show()
    }
}
