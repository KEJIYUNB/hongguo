package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Modifier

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

    private fun fields(owner: Class<*>) = generateSequence(owner) { it.superclass }
        .flatMap { it.declaredFields.asSequence() }.filter { !Modifier.isStatic(it.modifiers) }

    fun identity(data: Any?): CommentVideoIdentity? {
        if (data == null || generateSequence(data.javaClass) { it.superclass }.none { it.name == DATA_CLASS }) return null
        fun value(name: String): String = fields(data.javaClass).firstOrNull { it.name == name && it.type == String::class.java }
            ?.let { runCatching { it.isAccessible = true; (it.get(data) as? String).orEmpty().trim() }.getOrNull() }.orEmpty()
        val identity = CommentVideoIdentity(value("seriesId"), value("vid"), value("postId"))
        return identity.takeIf { it.vid.isNotEmpty() || it.postId.isNotEmpty() }
    }

    fun boundIdentity(owner: Any): CommentVideoIdentity? {
        val dataFields = fields(owner.javaClass).filter { field ->
            generateSequence(field.type) { it.superclass }.any { it.name == DATA_CLASS }
        }.toList()
        if (dataFields.size != 1) return null
        val field = dataFields.single()
        return identity(runCatching { field.isAccessible = true; field.get(owner) }.getOrNull())
    }

    fun <T : Any> currentPage(pages: List<CommentPage<T>>): T? {
        val eligible = pages.filter { it.totalArea > 0 && it.visibleArea > 0 &&
            it.visibleArea.toDouble() / it.totalArea > 0.5 }
        val maximum = eligible.maxOfOrNull { it.visibleArea } ?: return null
        return eligible.filter { it.visibleArea == maximum }.singleOrNull()?.owner
    }

    fun validTarget(expected: CommentVideoIdentity, agency: CommentVideoIdentity?, component: CommentVideoIdentity?): Boolean =
        agency != null && component != null && expected.matches(agency) && expected.matches(component)
}
