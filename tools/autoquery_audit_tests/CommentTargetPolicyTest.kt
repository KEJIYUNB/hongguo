package xyz.kejiyu.hongguo.hooks

import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData

private class CommentData(val seriesId: String, val vid: String, val postId: String = "") : SaasVideoData()
private open class CommentAgencyBase(private val video: SaasVideoData?)
private class CommentAgency(video: SaasVideoData?) : CommentAgencyBase(video)
private class CommentComponent(private val current: SaasVideoData?)
private class AmbiguousCommentAgency(val first: SaasVideoData, val second: SaasVideoData)
private class UnrelatedVideo(val seriesId: String, val vid: String)

private class MutableCommentData(var seriesId: String, var vid: String, var postId: String = "") : SaasVideoData()
private class MutableCommentOwner(var video: SaasVideoData?)
private class EmptyCommentOwner
private open class HiddenCommentBase(private val vid: String) : SaasVideoData()
private class HiddenCommentData(@JvmField val seriesId: String, @JvmField val vid: String) : HiddenCommentBase("base-video")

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
    val mutable = MutableCommentData("first-series", "first-video")
    val mutableOwner = MutableCommentOwner(mutable)
    verify(CommentTargetPolicy.boundIdentity(mutableOwner) == CommentVideoIdentity("first-series", "first-video", ""))
    mutable.vid = "second-video"
    verify(CommentTargetPolicy.boundIdentity(mutableOwner) == CommentVideoIdentity("first-series", "second-video", ""))
    mutable.seriesId = "other-series"
    mutable.vid = ""
    mutable.postId = " post "
    verify(CommentTargetPolicy.boundIdentity(mutableOwner) == CommentVideoIdentity("other-series", "", "post"))
    mutableOwner.video = previous
    verify(CommentTargetPolicy.boundIdentity(mutableOwner) == CommentTargetPolicy.identity(previous))
    mutableOwner.video = null
    verify(CommentTargetPolicy.boundIdentity(mutableOwner) == null)
    verify(CommentTargetPolicy.boundIdentity(EmptyCommentOwner()) == null)
    verify(CommentTargetPolicy.boundIdentity(AmbiguousCommentAgency(current, previous)) == null)
    verify(CommentTargetPolicy.identity(HiddenCommentData("series", "child-video")) == CommentVideoIdentity("series", "child-video", ""))
    val random = java.util.Random(74767L)
    repeat(1000) {
        val pages = List(random.nextInt(12)) {
            CommentPage("owner-$it", random.nextInt(1600).toLong() - 100L, random.nextInt(1600).toLong() - 100L)
        }
        val eligible = pages.filter { it.totalArea > 0 && it.visibleArea > 0 && it.visibleArea.toDouble() / it.totalArea > 0.5 }
        val maximum = eligible.maxOfOrNull { it.visibleArea }
        val expected = eligible.filter { it.visibleArea == maximum }.singleOrNull()?.owner
        verify(CommentTargetPolicy.currentPage(pages) == expected)
    }
    verify(CommentTargetPolicy.currentPage(listOf(CommentPage("a", Long.MAX_VALUE, Long.MAX_VALUE),
        CommentPage("b", Long.MAX_VALUE - 1, Long.MAX_VALUE))) == "a")
    verify(CommentTargetPolicy.currentPage(listOf(CommentPage("a", 60L, 100L), CommentPage("b", 60L, 100L),
        CommentPage("c", 80L, 100L))) == "c")
    val type = current.javaClass
    val bytes = checkNotNull(type.getResourceAsStream("/" + type.name.replace('.', '/') + ".class")).use { it.readBytes() }
    val loader = object : ClassLoader(type.classLoader) {
        override fun loadClass(name: String, resolve: Boolean): Class<*> {
            if (name != type.name) return super.loadClass(name, resolve)
            synchronized(getClassLoadingLock(name)) {
                val loaded = findLoadedClass(name) ?: defineClass(name, bytes, 0, bytes.size)
                if (resolve) resolveClass(loaded)
                return loaded
            }
        }
    }
    val otherType = loader.loadClass(type.name)
    val other = otherType.getDeclaredConstructor(String::class.java, String::class.java, String::class.java)
        .apply { isAccessible = true }.newInstance("loader-series", "loader-video", "")
    verify(otherType !== type && otherType.name == type.name)
    verify(CommentTargetPolicy.identity(other) == CommentVideoIdentity("loader-series", "loader-video", ""))
    verify(CommentTargetPolicy.identity(current) == key)
    val pool = java.util.concurrent.Executors.newFixedThreadPool(4)
    try {
        val tasks = (0 until 64).map { index -> java.util.concurrent.Callable {
            val data = MutableCommentData("series-$index", "video-$index")
            val owner = MutableCommentOwner(data)
            val before = CommentTargetPolicy.boundIdentity(owner)
            data.vid = "rebound-$index"
            before == CommentVideoIdentity("series-$index", "video-$index", "") &&
                CommentTargetPolicy.boundIdentity(owner) == CommentVideoIdentity("series-$index", "rebound-$index", "")
        } }
        verify(pool.invokeAll(tasks).all { it.get() })
    } finally { pool.shutdownNow() }
    println("ALL $checks COMMENT TARGET IDENTITY/PAGE TESTS PASSED")
}
