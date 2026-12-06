package xyz.kejiyu.hongguo.hooks

import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject

internal data class StatusScreen(val key: String, val title: String)

internal object StatusScreenPolicy {
    const val ENABLED = "status_bar_screen_exceptions"
    const val KEYS = "status_bar_screen_exception_keys_v1"
    private const val SEEN = "status_bar_seen_screens_v1"
    val presets = listOf(StatusScreen("tab:VideoSeriesFeedTab", "首页"), StatusScreen("tab:BookStore", "剧场"),
        StatusScreen("tab:ShopMall", "商城"), StatusScreen("tab:LuckyBenefit", "福利"),
        StatusScreen("tab:MyProfile", "我的"), StatusScreen("page:settings", "设置（含设置子页）"))
    val defaults = setOf("tab:BookStore", "tab:MyProfile", "page:settings")
    var enabled = false
        private set
    var keys: Set<String> = defaults
        private set
    private val presetKeys = presets.map { it.key }.toSet()
    private val seen = LinkedHashMap<String, StatusScreen>()
    private val keyPattern = Regex("[A-Za-z_$][A-Za-z0-9_$]*(\\.[A-Za-z_$][A-Za-z0-9_$]*)+")
    private val tabPattern = Regex("[A-Za-z][A-Za-z0-9_]{0,100}")

    fun valid(key: String): Boolean = key in presetKeys ||
        key.startsWith("tab:") && key.removePrefix("tab:").matches(tabPattern) ||
        (key.startsWith("activity:") || key.startsWith("fragment:")) &&
            key.substringAfter(':').matches(keyPattern)

    fun load(prefs: SharedPreferences) {
        enabled = prefs.getBoolean(ENABLED, false)
        keys = if (!prefs.contains(KEYS)) defaults else runCatching {
            val data = JSONArray(prefs.getString(KEYS, "[]"))
            (0 until data.length().coerceAtMost(200)).mapNotNull { data.optString(it).takeIf(::valid) }.toSet()
        }.getOrDefault(defaults)
        seen.clear()
        runCatching {
            val data = JSONArray(prefs.getString(SEEN, "[]"))
            for (index in 0 until data.length().coerceAtMost(40)) {
                val item = data.optJSONObject(index) ?: continue
                val key = item.optString("key")
                if (valid(key)) seen[key] = StatusScreen(key, item.optString("title").take(100).ifBlank { key.substringAfterLast('.') })
            }
        }
    }

    fun setEnabled(prefs: SharedPreferences?, value: Boolean) {
        enabled = value
        prefs?.edit()?.putBoolean(ENABLED, value)?.apply()
    }

    fun setSelected(prefs: SharedPreferences?, key: String, value: Boolean) {
        if (!valid(key)) return
        keys = if (value) keys + key else keys - key
        prefs?.edit()?.putString(KEYS, JSONArray(keys.sorted()).toString())?.apply()
    }

    fun remember(prefs: SharedPreferences?, screens: List<StatusScreen>) {
        var changed = false
        for (screen in screens) {
            if (!valid(screen.key) || screen.key in presetKeys) continue
            if (seen[screen.key] == screen) continue
            seen.remove(screen.key)
            seen[screen.key] = screen
            changed = true
        }
        while (seen.size > 40) { seen.remove(seen.keys.first()); changed = true }
        if (changed) prefs?.edit()?.putString(SEEN, JSONArray().also { data ->
            for (screen in seen.values) data.put(JSONObject().put("key", screen.key).put("title", screen.title))
        }.toString())?.apply()
    }

    fun choices(): List<StatusScreen> = (presets + seen.values + keys.filter { key ->
        presets.none { it.key == key } && key !in seen
    }.map { StatusScreen(it, it.substringAfterLast('.')) }).distinctBy { it.key }

    fun matches(master: Boolean, hiding: Boolean, current: Set<String>, windowed: Boolean): Boolean =
        master && hiding && enabled && !windowed && current.any { it in keys }
}
