package xyz.kejiyu.hongguo.hooks

import java.util.Base64

internal data class HomeChannel(val key: String, val title: String)

internal data class HomeChannelPlan(
    val channels: List<HomeChannel?>,
    val keepIndices: List<Int>,
    val selected: Int,
    val removed: List<HomeChannel>,
)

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

    /** Plans channel removal at the host's data-source boundary, before fragments and page metadata are built. */
    fun plan(
        titles: List<String>,
        ids: List<*>,
        hiddenKeys: Set<String>,
        enabled: Boolean,
        selected: Int,
    ): HomeChannelPlan {
        val channels = discover(titles, ids)
        val all = channels.indices.toList()
        if (channels.isEmpty()) return HomeChannelPlan(emptyList(), emptyList(), 0, emptyList())
        val original = selected.coerceIn(0, channels.lastIndex)
        if (!enabled || hiddenKeys.isEmpty()) {
            return HomeChannelPlan(channels, all, original, emptyList())
        }
        // An unnamed/duplicate channel always stays visible: without a stable key it is not safe to hide it.
        val allowed = all.filter { index -> channels[index]?.key.let { it == null || it !in hiddenKeys } }
        // The host throws for an empty title list. Never leave its home tab container with zero pages.
        if (allowed.isEmpty() || allowed.size == all.size) {
            return HomeChannelPlan(channels, all, original, emptyList())
        }
        val chosenOriginal = if (original in allowed) original else {
            allowed.minWithOrNull(compareBy<Int> { kotlin.math.abs(it - original) }.thenByDescending { it })!!
        }
        return HomeChannelPlan(
            channels = channels,
            keepIndices = allowed,
            selected = allowed.indexOf(chosenOriginal),
            removed = all.filter { it !in allowed }.mapNotNull { channels[it] },
        )
    }
}
