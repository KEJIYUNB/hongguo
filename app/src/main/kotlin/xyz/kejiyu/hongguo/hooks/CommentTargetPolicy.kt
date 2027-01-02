package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.concurrent.ConcurrentHashMap

internal data class CommentVideoIdentity(val seriesId: String, val vid: String, val postId: String) {
    fun matches(other: CommentVideoIdentity): Boolean {
        if (seriesId != other.seriesId) return false
        if (vid.isNotEmpty() || other.vid.isNotEmpty()) return vid.isNotEmpty() && vid == other.vid &&
            (postId.isEmpty() || other.postId.isEmpty() || postId == other.postId)
        return postId.isNotEmpty() && postId == other.postId
    }
}

internal data class CommentPage<T : Any>(val owner: T, val visibleArea: Long, val totalArea: Long)

internal object CommentTargetPolicy {
    const val DATA_CLASS = "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData"
    const val LEGACY_DATA_CLASS = "com.dragon.read.video.VideoData"
    const val LEGACY_DETAIL_CLASS = "com.dragon.read.video.VideoDetailModel"

    private class IdentityAccess(val supported: Boolean, val seriesId: Field?, val vid: Field?, val postId: Field?)
    private class OwnerAccess(val direct: List<Field>, val detail: Field?)
    private val identities = ConcurrentHashMap<Class<*>, IdentityAccess>()
    private val owners = ConcurrentHashMap<Class<*>, OwnerAccess>()

    private fun fields(owner: Class<*>) = generateSequence(owner) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }.filter { !Modifier.isStatic(it.modifiers) }

    private fun dataType(type: Class<*>): Boolean = generateSequence(type) { it.superclass }
        .any { it.name == DATA_CLASS || it.name == LEGACY_DATA_CLASS }

    private fun value(field: Field?, data: Any): String = field?.let {
        runCatching { it.isAccessible = true; (it.get(data) as? String).orEmpty().trim() }.getOrNull()
    }.orEmpty()

    fun identity(data: Any?): CommentVideoIdentity? {
        if (data == null) return null
        val access = identities.computeIfAbsent(data.javaClass) { type ->
            if (!dataType(type)) IdentityAccess(false, null, null, null)
            else {
                fun field(name: String): Field? = fields(type).firstOrNull {
                    it.name == name && it.type == String::class.java
                }
                IdentityAccess(true, field("seriesId"), field("vid"), field("postId"))
            }
        }
        if (!access.supported) return null
        val identity = CommentVideoIdentity(value(access.seriesId, data), value(access.vid, data), value(access.postId, data))
        return identity.takeIf { it.vid.isNotEmpty() || it.postId.isNotEmpty() }
    }

    fun boundIdentity(owner: Any): CommentVideoIdentity? {
        val access = owners.computeIfAbsent(owner.javaClass) { type ->
            val direct = fields(type).filter { dataType(it.type) }.toList()
            val detail = if (direct.isNotEmpty()) null else fields(type).singleOrNull { field ->
                generateSequence(field.type) { it.superclass }.any { it.name == LEGACY_DETAIL_CLASS }
            }
            OwnerAccess(direct, detail)
        }
        if (access.direct.isNotEmpty()) {
            var found: CommentVideoIdentity? = null
            for (field in access.direct) {
                val next = runCatching { field.isAccessible = true; identity(field.get(owner)) }.getOrNull() ?: continue
                if (found != null && found != next) return null
                found = next
            }
            return found
        }
        val value = access.detail?.let { runCatching { it.isAccessible = true; it.get(owner) }.getOrNull() } ?: return null
        val list = fields(value.javaClass).firstOrNull { it.name == "videoTabModelVideoDataList" }?.let {
            runCatching { it.isAccessible = true; it.get(value) as? List<*> }.getOrNull()
        }
        val index = fields(value.javaClass).firstOrNull { it.name == "postDataIndex" }?.let {
            runCatching { it.isAccessible = true; (it.get(value) as? Number)?.toInt() }.getOrNull()
        } ?: 0
        val item = list?.getOrNull(index) ?: list?.firstOrNull()
        identity(item)?.let { return it }
        val series = fields(value.javaClass).firstOrNull { it.name == "highlightSeriesId" }?.let {
            runCatching { it.isAccessible = true; it.get(value) as? String }.getOrNull()
        }.orEmpty()
        val vid = fields(value.javaClass).firstOrNull { it.name == "highlightVid" }?.let {
            runCatching { it.isAccessible = true; it.get(value) as? String }.getOrNull()
        }.orEmpty()
        return if (series.isNotEmpty() || vid.isNotEmpty()) CommentVideoIdentity(series, vid, "") else null
    }

    fun <T : Any> currentPage(pages: List<CommentPage<T>>): T? {
        var maximum = 0L
        var selected: T? = null
        for (page in pages) {
            if (page.totalArea <= 0L || page.visibleArea <= 0L ||
                page.visibleArea.toDouble() / page.totalArea <= 0.5) continue
            if (page.visibleArea > maximum) {
                maximum = page.visibleArea
                selected = page.owner
            } else if (page.visibleArea == maximum) selected = null
        }
        return selected
    }

    fun validTarget(expected: CommentVideoIdentity, agency: CommentVideoIdentity?, component: CommentVideoIdentity?): Boolean =
        agency != null && component != null && expected.matches(agency) && expected.matches(component)
}
