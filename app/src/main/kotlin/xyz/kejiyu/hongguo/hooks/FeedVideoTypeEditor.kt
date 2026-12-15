package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.SmoothDialog

/** Shows values actually read from cards and lets the user edit exactly which type ids are blocked. */
internal object FeedVideoTypeEditor {
    fun show(act: Activity, p: PanelPalette) {
        try {
            val dialog = SmoothDialog(act)
            val sheet = PanelSheet(act, p, "视频类型过滤", "实际读到的类型会显示在这里；移除条目即取消屏蔽")
            sheet.tag = "KEJIYU_FEED_VIDEO_TYPE_EDITOR"
            val body = sheet.content
            val rows = LinearLayout(act).apply { orientation = LinearLayout.VERTICAL }
            body.addView(rows, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
            val pad = Hooks.dp(act, 4f)

            fun header(value: String, top: Int = 14) {
                rows.addView(PanelUi.text(act, value, 14f, p.text, true).apply {
                    setPadding(pad, Hooks.dp(act, top.toFloat()), pad, Hooks.dp(act, 6f))
                })
            }
            fun note(value: String) {
                rows.addView(PanelUi.text(act, value, 12f, p.textSecondary).apply {
                    setPadding(pad, Hooks.dp(act, 6f), pad, Hooks.dp(act, 8f))
                }, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT))
            }
            lateinit var render: () -> Unit
            fun addEntry(key: String, blocked: Boolean, info: FeedVideoTypeRegistry.Count?) {
                val card = LinearLayout(act).apply {
                    orientation = LinearLayout.HORIZONTAL
                    gravity = Gravity.CENTER_VERTICAL
                    setPadding(Hooks.dp(act, 10f), Hooks.dp(act, 6f), Hooks.dp(act, 6f), Hooks.dp(act, 6f))
                    minimumHeight = Hooks.dp(act, 56f)
                    background = PanelUi.ripple(act, p.surfaceAlt, 10f, p)
                }
                val count = info?.count ?: 0L
                val label = FeedVideoTypePolicy.describe(
                    key, info?.rawName ?: FeedVideoTypeRegistry.rawName(key),
                    info?.categoryTypes.orEmpty(), info?.officialLabels.orEmpty(),
                ) + "\n内部类型 ID：$key · 本次已读 $count 次"
                val title = PanelUi.text(act, label, 13f, p.text, false).apply {
                    setPadding(Hooks.dp(act, 4f), Hooks.dp(act, 4f), Hooks.dp(act, 8f), Hooks.dp(act, 4f))
                }
                card.addView(title, LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                val action = PanelUi.text(act, if (blocked) "取消屏蔽" else "屏蔽此类型", 13f, p.accent, true).apply {
                    gravity = Gravity.CENTER
                    isFocusable = true
                    minimumHeight = Hooks.dp(act, 48f)
                    minimumWidth = Hooks.dp(act, 88f)
                    setPadding(Hooks.dp(act, 8f), 0, Hooks.dp(act, 8f), 0)
                    background = PanelUi.ripple(act, p.accentSoft, 10f, p)
                    tag = if (blocked) "KEJIYU_UNBLOCK_TYPE_$key" else "KEJIYU_BLOCK_TYPE_$key"
                    setOnClickListener {
                        val current = Hooks.gBlockedFeedVideoTypes
                        Hooks.saveBlockedFeedVideoTypes(if (blocked) current - key else current + key)
                        LogUtil.info("视频类型屏蔽名单 | types=${Hooks.gBlockedFeedVideoTypes.sorted()} | changed=$key | blocked=${!blocked}")
                        render()
                    }
                }
                card.addView(action, LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT, ViewGroup.LayoutParams.WRAP_CONTENT))
                rows.addView(card, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    bottomMargin = Hooks.dp(act, 6f)
                })
            }
            render = {
                rows.removeAllViews()
                val blocked = Hooks.gBlockedFeedVideoTypes
                val observed = FeedVideoTypeRegistry.snapshot()
                val counts = observed.associateBy { it.key }
                header("当前屏蔽的视频类型（${blocked.size}）", 4)
                if (blocked.isEmpty()) {
                    note(if (Hooks.gBlockMotionComicOn) "名单为空：当前不会按类型移除任何卡片。可从下方读到的类型添加，或关闭上方开关。"
                        else "当前未启用类型屏蔽。可从下方读到的类型添加；启用开关且名单为空时默认加入漫剧和动态漫剧。")
                } else {
                    for (key in blocked.sortedWith(compareBy<String> { it.toIntOrNull() ?: Int.MAX_VALUE }.thenBy { it })) {
                        addEntry(key, true, counts[key])
                    }
                    note("点“取消屏蔽”只会从本名单移除该类型并立即可保存，不改变其他类型；若全部移除，重新关闭再开启类型开关会恢复默认两项。")
                }
                val live = FeedFilterDiagnostics.snapshot()
                val total = observed.sumOf { it.count } + FeedVideoTypeRegistry.unknown.get()
                header("本次运行实际读到的视频类型（$total 次）")
                if (observed.isEmpty()) {
                    note("还没有读到具体类型。请在有过滤开关开启时打开或刷新推荐流，再回来查看。")
                } else {
                    note("按推荐卡片根对象的 contentType 内部 ID 过滤，并记录同一张卡片的 videoCategoryType 与官方不感兴趣选项中的类型名。标题是官方类型名，括号内是宿主类型标识与内部 ID；同一内部类型可能对应多个官方名称，屏蔽时按整个内部类型处理。次数包含名单中尚未屏蔽的类型，方便找到要屏蔽的官方类型。")
                    for (entry in observed) {
                        addEntry(entry.key, entry.key in blocked, entry)
                    }
                }
                val unknown = FeedVideoTypeRegistry.unknown.get()
                if (unknown > 0) note("另有 $unknown 次未读到可识别的视频类型（可能是直播或其他非视频模型）；未知类型不会被类型规则拦截。")
                note("当前过滤统计：检查 ${live.evaluated} 次；个人上传 ${live.blockedPugc}、直播 ${live.blockedLive}、视频类型 ${live.blockedType}、题材标签 ${live.blockedTag}。一次检查里一张卡片只计入最先命中的规则。类型过滤使用卡片本身的根对象内部类型 ID，不按官方类型名、标题或剧情猜测。")
            }
            val reset = PanelUi.text(act, "清空读取统计（不清除屏蔽名单）", 13f, p.accent, true).apply {
                gravity = Gravity.CENTER
                isFocusable = true
                minimumHeight = Hooks.dp(act, 48f)
                background = PanelUi.ripple(act, p.surfaceAlt, 12f, p)
                tag = "KEJIYU_RESET_TYPE_STATS"
                setOnClickListener {
                    FeedVideoTypeRegistry.reset()
                    FeedFilterDiagnostics.reset()
                    render()
                }
            }
            body.addView(reset, LinearLayout.LayoutParams(-1, ViewGroup.LayoutParams.WRAP_CONTENT).apply { topMargin = Hooks.dp(act, 10f) })
            note("这里显示的是实际从宿主卡片读到的内容，不是猜测或导入的名单。移除屏蔽条目后，重新打开或刷新对应频道即可加载；历史已加载的卡片不会自动重排。读取统计每次启动重新开始。")
            render()
            sheet.setAction("关闭") { dialog.dismiss() }
            dialog.setContentView(sheet)
            dialog.setCanceledOnTouchOutside(true)
            dialog.configureWindow(widthFraction = 0.92f, heightFraction = 0.88f, dimAmount = 0.35f)
            dialog.show()
        } catch (error: Throwable) {
            LogUtil.error("视频类型过滤设置", error)
        }
    }
}
