package xyz.kejiyu.hongguo.hooks

internal data class HomeMenuItem(val key: String, val title: String)

internal object HomeMenuPolicy {
    const val SECTION_PREFIX = "sec:"
    const val ROW_PREFIX = "row:"
    const val GAME_BOTTOM = "game:bottom"

    fun sectionKey(fieldName: String, title: String): String =
        SECTION_PREFIX + title.trim().ifEmpty { fieldName }

    fun rowKey(title: String): String? = title.trim().takeIf { it.isNotEmpty() }?.let { ROW_PREFIX + it }

    fun blocked(master: Boolean, enabled: Boolean, whole: Boolean, keys: Set<String>, key: String?): Boolean =
        master && enabled && (whole || (key != null && key in keys))

    fun decode(raw: String): Set<String> = raw.split(',').mapNotNull {
        runCatching { java.net.URLDecoder.decode(it, "UTF-8") }.getOrNull()?.takeIf(String::isNotEmpty)
    }.toSet()

    fun encode(keys: Set<String>): String = keys.sorted().joinToString(",") { java.net.URLEncoder.encode(it, "UTF-8") }
}
