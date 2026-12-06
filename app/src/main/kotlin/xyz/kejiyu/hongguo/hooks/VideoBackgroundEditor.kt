package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import xyz.kejiyu.hongguo.SmoothDialog

internal object VideoBackgroundEditor {
    fun show(activity: Activity, palette: PanelPalette, onSaved: () -> Unit) {
        val dialog = SmoothDialog(activity)
        val sheet = PanelSheet(activity, palette, "视频留白颜色", "只改变视频外的背景，不改画面、字幕和进度条")
        sheet.tag = "KEJIYU_PANEL_ROOT"
        val picker = SolidColorPicker(activity, palette, VideoBackgroundStore.color) { VideoBackground.preview(it) }
        sheet.content.addView(picker)
        var committed = false
        sheet.setAction("保存颜色") {
            if (picker.hex.error != null) {
                picker.hex.requestFocus()
                return@setAction
            }
            VideoBackgroundStore.setColor(Hooks.gPrefs, picker.color)
            committed = true
            VideoBackground.preview(null)
            onSaved()
            dialog.dismiss()
        }
        dialog.setOnDismissListener {
            if (!committed) VideoBackground.preview(null)
        }
        dialog.setContentView(sheet)
        dialog.setCanceledOnTouchOutside(true)
        dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.84f, dimAmount = 0.35f)
        dialog.show()
    }
}
