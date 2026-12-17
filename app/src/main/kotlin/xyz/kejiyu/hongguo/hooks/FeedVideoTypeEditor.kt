package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

internal object FeedVideoTypeEditor {
    fun show(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "视频类型过滤", "开启即屏蔽")
            sheet.tag = "KEJIYU_FEED_VIDEO_TYPE_EDITOR"
            val group = PanelSection(act, "屏蔽类型", p, true)
            val other = PanelSection(act, "其他类型", p)
            sheet.content.addView(group)
            sheet.content.addView(other, android.widget.LinearLayout.LayoutParams(-1, -2).apply {
                topMargin = Hooks.dp(act, 12f)
            })
            val common = setOf(FeedVideoTypePolicy.REAL_PERSON, "1", "7", "1004", "1007", "1002", "5", "6")
            val observed = FeedVideoTypeRegistry.snapshot().associateBy { it.key }
            val keys = (FeedVideoTypePolicy.knownKeys() + observed.keys + Hooks.gBlockedFeedVideoTypes)
                .distinct().sortedWith(compareBy<String> { if (it == FeedVideoTypePolicy.REAL_PERSON) -1 else it.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it })
            for (key in keys) {
                val info = observed[key]
                val label = FeedVideoTypePolicy.displayLabel(key, info?.officialLabels.orEmpty())
                val section = if (key in common) group else other
                val description = if (key == FeedVideoTypePolicy.REAL_PERSON) "仅匹配官方标注的真人剧" else ""
                val (row, toggle) = Hooks.makePanelRow(act, label, description,
                    key in Hooks.gBlockedFeedVideoTypes, p)
                row.tag = "KEJIYU_TYPE_ROW_$key"
                toggle.tag = "KEJIYU_TYPE_$key"
                toggle.setOnCheckedChangeListener { _, checked ->
                    val current = Hooks.gBlockedFeedVideoTypes
                    Hooks.saveBlockedFeedVideoTypes(if (checked) current + key else current - key)
                    section.refreshSummary()
                }
                row.setOnClickListener { toggle.isChecked = !toggle.isChecked }
                section.addSetting(row, toggle)
            }
            sheet.setAction("完成") { dialog.dismiss() }
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.90f, heightFraction = 0.76f, dimAmount = 0.66f)
            dialog.show()
        } catch (error: Throwable) {
            LogUtil.error("视频类型过滤设置", error)
        }
    }
}
