package xyz.kejiyu.hongguo.hooks

internal data class MineCardChoice(val key: String, val title: String)

internal object MineCardsPolicy {
    fun discover(ids: List<String?>, titles: List<String>): List<MineCardChoice?> {
        if (ids.size != titles.size) return emptyList()
        val counts = ids.filterNotNull().groupingBy { it }.eachCount()
        return titles.mapIndexed { index, text ->
            val id = ids[index]
            val title = text.trim().replace(Regex("[\\r\\n]+"), "")
            if (id.isNullOrBlank() || counts[id] != 1 || title.isEmpty()) null else MineCardChoice(id, title)
        }
    }

    fun hideAll(master: Boolean, enabled: Boolean, individual: Boolean): Boolean = master && enabled && !individual
    fun blocked(master: Boolean, enabled: Boolean, individual: Boolean, hidden: Set<String>, item: MineCardChoice?): Boolean =
        master && enabled && (if (individual) item != null && item.key in hidden else true)

    fun encode(keys: Set<String>): String = keys.sorted().joinToString(",") { java.net.URLEncoder.encode(it, "UTF-8") }
    fun decode(raw: String): Set<String> = raw.split(',').mapNotNull {
        runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull()?.takeIf(String::isNotEmpty)
    }.toSet()
}

internal class MineCardsRenderList(val state: Any, val entry: Any, private val visible: List<Any?>) : AbstractList<Any?>() {
    override val size: Int get() = visible.size
    override fun get(index: Int): Any? = visible[index]
}
