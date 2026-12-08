package xyz.kejiyu.hongguo.hooks

internal data class MineSidebarItem(val key: String, val title: String)

internal object MineSidebarPolicy {
    fun discover(types: List<Int?>, titles: List<String>, routes: List<String>): List<MineSidebarItem?> {
        if (types.size != titles.size || routes.size != titles.size) return emptyList()
        val ids = types.map { it?.takeIf { value -> value > 0 } }
        val names = titles.map(String::trim)
        val urls = routes.map(String::trim)
        val typeCounts = ids.filterNotNull().groupingBy { it }.eachCount()
        val routeCounts = urls.filter(String::isNotEmpty).groupingBy { it }.eachCount()
        val titleCounts = names.filter(String::isNotEmpty).groupingBy { it }.eachCount()
        return names.mapIndexed { index, title ->
            val id = ids[index]
            val route = urls[index]
            when {
                title.isEmpty() -> null
                id != null && typeCounts[id] == 1 -> MineSidebarItem("type:$id", title)
                route.isNotEmpty() && routeCounts[route] == 1 -> MineSidebarItem("route:$route", title)
                titleCounts[title] == 1 -> MineSidebarItem("title:$title", title)
                else -> null
            }
        }
    }

    fun blocked(master: Boolean, enabled: Boolean, keys: Set<String>, item: MineSidebarItem?): Boolean =
        master && enabled && item != null && item.key in keys

    fun decode(raw: String): Set<String> = raw.split(',').mapNotNull {
        runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull()?.takeIf(String::isNotEmpty)
    }.toSet()

    fun encode(keys: Set<String>): String = keys.sorted().joinToString(",") { java.net.URLEncoder.encode(it, "UTF-8") }
}

internal class MineSidebarRenderList(val source: List<*>, private val visible: List<Any?>) : AbstractList<Any?>() {
    override val size: Int get() = visible.size
    override fun get(index: Int): Any? = visible[index]
}
