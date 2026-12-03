package xyz.kejiyu.hongguo.hooks

import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData

private class CommentData(val seriesId: String, val vid: String, val postId: String = "") : SaasVideoData()
private open class CommentAgencyBase(private val video: SaasVideoData?)
private class CommentAgency(video: SaasVideoData?) : CommentAgencyBase(video)
private class CommentComponent(private val current: SaasVideoData?)
private class AmbiguousCommentAgency(val first: SaasVideoData, val second: SaasVideoData)
private class UnrelatedVideo(val seriesId: String, val vid: String)

fun main() {
    var checks = 0
    fun verify(value: Boolean) { check(value); checks++ }
    val current = CommentData("series", "video-3")
    val previous = CommentData("series", "video-2")
    val older = CommentData("series", "video-1")
    val key = checkNotNull(CommentTargetPolicy.identity(current))
    verify(key.matches(checkNotNull(CommentTargetPolicy.identity(CommentData("series", "video-3")))))
    verify(!key.matches(checkNotNull(CommentTargetPolicy.identity(previous))))
    verify(!key.matches(checkNotNull(CommentTargetPolicy.identity(older))))
    verify(!key.matches(CommentVideoIdentity("other-series", "video-3", "")))
    verify(CommentTargetPolicy.identity(UnrelatedVideo("series", "video-3")) == null)
    verify(CommentTargetPolicy.identity(null) == null)
    verify(CommentTargetPolicy.identity(CommentData("series", "")) == null)
    verify(CommentTargetPolicy.identity(CommentData("  series ", " video-3  ")) == key)
    val post = checkNotNull(CommentTargetPolicy.identity(CommentData("", "", "post")))
    verify(post.matches(CommentVideoIdentity("", "", "post")))
    verify(!post.matches(CommentVideoIdentity("", "", "other")))
    verify(!post.matches(CommentVideoIdentity("", "video-3", "post")))
    verify(!CommentVideoIdentity("series", "video-3", "p1").matches(CommentVideoIdentity("series", "video-3", "p2")))
    val agency = CommentAgency(current)
    val component = CommentComponent(current)
    verify(CommentTargetPolicy.boundIdentity(agency) == key)
    verify(CommentTargetPolicy.boundIdentity(component) == key)
    verify(CommentTargetPolicy.boundIdentity(CommentAgency(null)) == null)
    verify(CommentTargetPolicy.boundIdentity(AmbiguousCommentAgency(current, previous)) == null)
    verify(CommentTargetPolicy.validTarget(key, CommentTargetPolicy.boundIdentity(agency), CommentTargetPolicy.boundIdentity(component)))
    verify(!CommentTargetPolicy.validTarget(key, CommentTargetPolicy.boundIdentity(CommentAgency(previous)), CommentTargetPolicy.boundIdentity(component)))
    verify(!CommentTargetPolicy.validTarget(key, CommentTargetPolicy.boundIdentity(agency), CommentTargetPolicy.boundIdentity(CommentComponent(older))))
    verify(!CommentTargetPolicy.validTarget(key, null, key))
    verify(!CommentTargetPolicy.validTarget(key, key, null))
    val currentHolder = Any()
    val previousHolder = Any()
    val olderHolder = Any()
    verify(CommentTargetPolicy.currentPage(listOf(
        CommentPage(previousHolder, 25, 100), CommentPage(olderHolder, 0, 100), CommentPage(currentHolder, 100, 100),
    )) === currentHolder)
    verify(CommentTargetPolicy.currentPage(listOf(CommentPage(previousHolder, 50, 100), CommentPage(currentHolder, 50, 100))) == null)
    verify(CommentTargetPolicy.currentPage(listOf(CommentPage(previousHolder, 75, 100), CommentPage(currentHolder, 75, 100))) == null)
    verify(CommentTargetPolicy.currentPage(listOf(CommentPage(previousHolder, 55, 100), CommentPage(currentHolder, 95, 100))) === currentHolder)
    verify(CommentTargetPolicy.currentPage(listOf(CommentPage(previousHolder, 80, 0))) == null)
    verify(CommentTargetPolicy.currentPage(emptyList<CommentPage<Any>>()) == null)
    println("ALL $checks COMMENT TARGET IDENTITY/PAGE TESTS PASSED")
}
