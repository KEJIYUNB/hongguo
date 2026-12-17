package xyz.kejiyu.hongguo.hooks

import java.util.Locale

object FeedTagPolicy {
    private const val MAX_TAG_CHARS = 40
    private const val MAX_TAG_COUNT = 80
    private val whitespace = Regex("[\\s\u3000]+")
    private val tagSeparators = Regex("[|｜,，、;；\\r\\n]+")

    fun normalizeTag(raw: String?): String {
        if (raw == null) return ""
        val compact = raw.trim().replace(whitespace, " ")
        if (compact.isEmpty()) return ""
        
        val bound = if (compact.length > MAX_TAG_CHARS && compact[MAX_TAG_CHARS - 1].isHighSurrogate()) MAX_TAG_CHARS - 1 else MAX_TAG_CHARS
        val end = minOf(compact.length, bound)
        return compact.substring(0, end).trim()
    }

    fun distinctTags(raw: Collection<String?>): Set<String> =
        raw.asSequence().map(::normalizeTag).filter { it.isNotEmpty() }.take(MAX_TAG_COUNT).toSet()

    
    fun parseInput(raw: String?): List<String> =
        raw.orEmpty().split(tagSeparators).map(::normalizeTag).filter { it.isNotEmpty() }.distinct()

    
    fun encode(tags: Collection<String?>): String = distinctTags(tags).sorted().joinToString("|")

    fun decode(raw: String?): Set<String> {
        if (raw.isNullOrBlank()) return emptySet()
        return parseInput(raw).take(MAX_TAG_COUNT).toSet()
    }

    
    fun filterByKeyword(tags: Collection<String?>?, query: String?): List<String> {
        val all = distinctTags(tags.orEmpty())
        val needle = query?.trim()?.lowercase(Locale.ROOT).orEmpty()
        if (needle.isEmpty()) return all.toList()
        return all.filter { it.lowercase(Locale.ROOT).contains(needle) }
    }

    
    fun isBlocked(tags: Collection<String?>?, blocked: Set<String>): Boolean {
        if (tags.isNullOrEmpty() || blocked.isEmpty()) return false
        val wanted = blocked.asSequence().map(::fold).filter { it.isNotEmpty() }.toSet()
        if (wanted.isEmpty()) return false
        return tags.asSequence().map(::fold).any { it in wanted }
    }

    private fun fold(raw: String?): String = normalizeTag(raw).lowercase(Locale.ROOT)

    
    fun isMotionComicType(enumName: String?, numericValue: Int?): Boolean =
        FeedVideoTypePolicy.isMotionComic(enumName, numericValue)
}
