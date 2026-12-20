package xyz.kejiyu.hongguo.hooks

import android.content.SharedPreferences

internal enum class StartupDestinationMode { NONE, BOTTOM, CHANNEL }

internal data class StartupDestination(
    val mode: StartupDestinationMode = StartupDestinationMode.NONE,
    val bottomKey: String = "home",
    val bottomTitle: String = "主页",
    val channelKey: String = "",
    val channelTitle: String = "未选择",
)

internal object StartupDestinationStore {
    private const val MODE = "startup_destination_mode"
    private const val BOTTOM_KEY = "startup_destination_bottom_key"
    private const val BOTTOM_TITLE = "startup_destination_bottom_title"
    private const val CHANNEL_KEY = "startup_destination_channel_key"
    private const val CHANNEL_TITLE = "startup_destination_channel_title"
    @Volatile var value = StartupDestination()
        private set

    fun load(prefs: SharedPreferences) {
        value = StartupDestination(
            mode = runCatching { StartupDestinationMode.valueOf(prefs.getString(MODE, "NONE").orEmpty()) }
                .getOrDefault(StartupDestinationMode.NONE),
            bottomKey = prefs.getString(BOTTOM_KEY, "home").orEmpty(),
            bottomTitle = prefs.getString(BOTTOM_TITLE, "主页").orEmpty(),
            channelKey = prefs.getString(CHANNEL_KEY, "").orEmpty(),
            channelTitle = prefs.getString(CHANNEL_TITLE, "未选择").orEmpty(),
        )
    }

    @Synchronized fun enable(prefs: SharedPreferences?, mode: StartupDestinationMode, enabled: Boolean) {
        val next = if (enabled) mode else if (value.mode == mode) StartupDestinationMode.NONE else value.mode
        val editor = prefs?.edit()?.putString(MODE, next.name)
        value = value.copy(mode = next)
        if (enabled) when (mode) {
            StartupDestinationMode.BOTTOM -> revealBottom(editor, value.bottomKey, value.bottomTitle)
            StartupDestinationMode.CHANNEL -> {
                reveal(editor, value.channelKey, value.channelTitle)
                revealBottom(editor, "type:VideoSeriesFeedTab", "首页")
            }
            StartupDestinationMode.NONE -> Unit
        }
        editor?.apply()
    }

    @Synchronized fun choose(prefs: SharedPreferences?, mode: StartupDestinationMode, key: String, title: String) {
        val editor = prefs?.edit()
        value = when (mode) {
            StartupDestinationMode.BOTTOM -> {
                editor?.putString(BOTTOM_KEY, key)?.putString(BOTTOM_TITLE, title)
                revealBottom(editor, key, title)
                value.copy(bottomKey = key, bottomTitle = title)
            }
            StartupDestinationMode.CHANNEL -> {
                editor?.putString(CHANNEL_KEY, key)?.putString(CHANNEL_TITLE, title)
                reveal(editor, key, title)
                revealBottom(editor, "type:VideoSeriesFeedTab", "首页")
                value.copy(channelKey = key, channelTitle = title)
            }
            StartupDestinationMode.NONE -> value
        }
        editor?.apply()
    }

    private fun reveal(editor: SharedPreferences.Editor?, key: String, title: String) {
        if (key.isBlank()) return
        val visible = Hooks.gHiddenHomeChannels - key - "title:${title.trim()}"
        if (visible == Hooks.gHiddenHomeChannels) return
        Hooks.gHiddenHomeChannels = visible
        Hooks.gHomeChannelSelectionReady = true
        editor?.putString(Hooks.HOME_CHANNEL_BLOCKED_PREF, HomeChannelPolicy.encode(visible))
        HomeChannelSource.deferStartupRefresh()
    }

    private fun revealBottom(editor: SharedPreferences.Editor?, key: String, title: String) {
        if (key.isBlank()) return
        val keys = if (key == "home") {
            val choices = BottomTabControls.choices()
            val home = choices.firstOrNull { it.key == "type:VideoSeriesFeedTab" }
                ?: choices.firstOrNull { it.key == "type:BookStore" }
            setOf(home?.key ?: "type:VideoSeriesFeedTab", "title:${home?.title ?: "首页"}")
        } else setOf(key, "title:${title.trim()}")
        val visible = Hooks.gHiddenBottomTabs - keys
        if (visible == Hooks.gHiddenBottomTabs) return
        Hooks.gHiddenBottomTabs = visible
        editor?.putString(Hooks.BOTTOM_TABS_BLOCKED_PREF, BottomTabPolicy.encode(visible))
    }

    @Synchronized internal fun ensureDestinationVisible() {
        val editor = Hooks.gPrefs?.edit()
        when (value.mode) {
            StartupDestinationMode.BOTTOM -> revealBottom(editor, value.bottomKey, value.bottomTitle)
            StartupDestinationMode.CHANNEL -> revealBottom(editor, "type:VideoSeriesFeedTab", "首页")
            StartupDestinationMode.NONE -> Unit
        }
        editor?.apply()
        ensureChannelVisible()
    }

    @Synchronized internal fun ensureChannelVisible() {
        if (value.mode != StartupDestinationMode.CHANNEL) return
        val editor = Hooks.gPrefs?.edit()
        reveal(editor, value.channelKey, value.channelTitle)
        editor?.apply()
    }

    fun summary(mode: StartupDestinationMode): String = "当前：" + when (mode) {
        StartupDestinationMode.BOTTOM -> value.bottomTitle
        StartupDestinationMode.CHANNEL -> value.channelTitle
        StartupDestinationMode.NONE -> "跟随红果"
    } + " · 下次冷启动生效，开启后自动关闭另一项"
}
