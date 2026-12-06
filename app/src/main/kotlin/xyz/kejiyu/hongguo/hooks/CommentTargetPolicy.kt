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

    private class IdentityAccess(val supported: Boolean, val seriesId: Field?, val vid: Field?, val postId: Field?)
    private class OwnerAccess(val field: Field?)
    private val identities = ConcurrentHashMap<Class<*>, IdentityAccess>()
    private val owners = ConcurrentHashMap<Class<*>, OwnerAccess>()

    private fun fields(owner: Class<*>) = generateSequence(owner) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }.filter { !Modifier.isStatic(it.modifiers) }

    private fun dataType(type: Class<*>): Boolean = generateSequence(type) { it.superclass }.any { it.name == DATA_CLASS }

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
        val field = owners.computeIfAbsent(owner.javaClass) { type ->
            OwnerAccess(fields(type).filter { dataType(it.type) }.toList().singleOrNull())
        }.field ?: return null
        return identity(runCatching { field.isAccessible = true; field.get(owner) }.getOrNull())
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
