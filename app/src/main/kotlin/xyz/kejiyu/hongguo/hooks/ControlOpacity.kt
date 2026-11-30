package xyz.kejiyu.hongguo.hooks

import android.content.SharedPreferences

internal enum class OpacityControl(val key: String, val label: String) {
    BASIC("basic", "基础控件"),
    AUTHOR("right_author", "头像与关注"),
    LIKE("right_like", "点赞"),
    COMMENT("right_comment", "评论"),
    FAVORITE("right_favorite", "收藏"),
    SHARE("right_share", "分享"),
    RELATED("right_related", "相关作品"),
    HOME_TABS("home_tabs", "首页频道"),
    HOME_MENU("home_menu", "首页左侧菜单"),
    HOME_SEARCH("home_search", "首页搜索"),
    VIDEO_INFO("video_info", "作品介绍"),
    DANMAKU("danmaku", "弹幕按钮"),
    FULLSCREEN_WATCH("fullscreen_watch", "全屏观看入口"),
    PLAYER("player", "选集相关控件"),
    PROGRESS("progress", "视频进度条"),
}

internal object ControlOpacityPolicy {
    fun normalizePercent(value: Int): Int = value.coerceIn(0, 100)
    fun alpha(value: Int): Float = normalizePercent(value) / 100f
    fun transparentVisible(master: Boolean, enabled: Boolean, pausedRestore: Boolean): Boolean =
        master && enabled && !pausedRestore
}

internal object ControlOpacityStore {
    const val DEFAULT_PERCENT = 35
    private const val PREFIX = "opacity_"
    private val enabled = BooleanArray(OpacityControl.entries.size)
    private val percent = IntArray(OpacityControl.entries.size) { DEFAULT_PERCENT }

    @Synchronized fun load(prefs: SharedPreferences) {
        for (control in OpacityControl.entries) {
            enabled[control.ordinal] = prefs.getBoolean("${PREFIX}${control.key}_on", false)
            percent[control.ordinal] = prefs.getInt("${PREFIX}${control.key}_value", DEFAULT_PERCENT).let(ControlOpacityPolicy::normalizePercent)
        }
    }

    @Synchronized fun isEnabled(control: OpacityControl): Boolean = enabled[control.ordinal]

    @Synchronized fun percentage(control: OpacityControl): Int = percent[control.ordinal]

    @Synchronized fun alpha(control: OpacityControl): Float = ControlOpacityPolicy.alpha(percent[control.ordinal])

    @Synchronized fun anyEnabled(): Boolean = enabled.any { it }

    @Synchronized fun setEnabled(prefs: SharedPreferences?, control: OpacityControl, value: Boolean) {
        enabled[control.ordinal] = value
        prefs?.edit()?.putBoolean("${PREFIX}${control.key}_on", value)?.apply()
    }

    @Synchronized fun setPercentage(prefs: SharedPreferences?, control: OpacityControl, value: Int) {
        val normalized = value.let(ControlOpacityPolicy::normalizePercent)
        percent[control.ordinal] = normalized
        prefs?.edit()?.putInt("${PREFIX}${control.key}_value", normalized)?.apply()
    }
}
