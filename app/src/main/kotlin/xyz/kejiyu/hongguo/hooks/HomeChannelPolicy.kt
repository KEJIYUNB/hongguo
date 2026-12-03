package xyz.kejiyu.hongguo.hooks

import java.util.Base64

internal data class HomeChannel(val key: String, val title: String)

internal object HomeChannelPolicy {
    fun discover(titles: List<String>, ids: List<*>): List<HomeChannel?> {
        val names = titles.map { it.trim() }
        val tags = if (ids.size == names.size) ids.map { (it as? Number)?.toLong()?.toString() } else List(names.size) { null }
        return names.mapIndexed { index, title ->
            val tag = tags[index]
            val key = when {
                title.isEmpty() -> null
                tag != null && tags.count { it == tag } == 1 -> "id:$tag"
                names.count { it == title } == 1 -> "title:$title"
                else -> null
            }
            key?.let { HomeChannel(it, title) }
        }
    }

    fun encode(keys: Set<String>): String = keys.sorted().joinToString(",") {
        Base64.getUrlEncoder().withoutPadding().encodeToString(it.toByteArray(Charsets.UTF_8))
    }

    fun decode(value: String): Set<String> = value.split(',').mapNotNull { part ->
        runCatching { String(Base64.getUrlDecoder().decode(part), Charsets.UTF_8) }.getOrNull()
            ?.takeIf { it.startsWith("id:") || it.startsWith("title:") }
    }.toSet()

    fun migrateShown(channels: List<HomeChannel>, shown: Set<String>): Set<String> =
        channels.filter { it.key !in shown }.map { it.key }.toSet()

    fun active(master: Boolean, individual: Boolean): Boolean = master && individual
}
