package xyz.kejiyu.hongguo.hooks

internal data class BottomTab(val key: String, val title: String)

internal object BottomTabPolicy {
    fun discover(titles: List<String>, types: List<String?>): List<BottomTab?> {
        val names = titles.map(String::trim)
        val ids = types.map { it?.trim()?.takeIf(String::isNotEmpty) }
        val counts = ids.filterNotNull().groupingBy { it }.eachCount()
        val labels = names.groupingBy { it }.eachCount()
        return names.mapIndexed { index, title ->
            val id = ids.getOrNull(index)
            when {
                title.isEmpty() -> null
                id != null && counts[id] == 1 -> BottomTab("type:$id", title)
                labels[title] == 1 -> BottomTab("title:$title", title)
                else -> null
            }
        }
    }

    fun decode(raw: String): Set<String> = raw.split(',').mapNotNull {
        runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull()?.takeIf(String::isNotEmpty)
    }.toSet()

    fun encode(keys: Set<String>): String = keys.sorted().joinToString(",") { java.net.URLEncoder.encode(it, "UTF-8") }

    fun blocked(master: Boolean, individual: Boolean, keys: Set<String>, tab: BottomTab): Boolean =
        master && individual && tab.key in keys

    fun hideWhole(master: Boolean, whole: Boolean, restoreOnPause: Boolean, paused: Boolean): Boolean =
        master && whole && !(restoreOnPause && paused)
}
