package xyz.kejiyu.hongguo.hooks

import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDataWrapper
import com.dragon.read.component.shortvideo.data.ugc.SaaSUgcPostDataWrapper
import com.dragon.read.feed.bookmall.subtab.model.VideoLiveModel
import com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleLiveModel

private class Category(@JvmField val categoryId: Long, @JvmField val name: String)
private class Detail(
    @JvmField val categorySchema: List<Any>,
    @JvmField val subTitleList: List<Any> = emptyList(),
    @JvmField val secondaryInfoList: List<Any> = emptyList(),
    @JvmField val episodesId: String? = null,
    @JvmField val seriesSubTitleList: List<String> = emptyList(),
)
private class LongPressActionSelection(@JvmField val selectionText: String,
    @JvmField val selectionDislikeReportExtra: Map<String, String>)
private class LongPressAction(@JvmField val newLongPressActionCardPlaylet: List<Any>)
private class FakeTitle(@JvmField val title: String, @JvmField val subTitle: String)
private enum class ContentType(private val code: Int) {
    MotionComic(1004), Renamed(1007), ShortPlay(7);
    fun getValue(): Int = code
}

private class TaggedVideoData(@JvmField var seriesId: String? = null, @JvmField var vid: String? = null) : SaasVideoData()

private class DerivedLive : VideoTabSingleLiveModel()
private class OrdinaryWithLiveBadge(val live: Boolean = true, val roomId: Long = 123L)

fun main() {
    var tests = 0
    fun verify(value: Boolean) { check(value); tests++ }
    val official = SaasVideoDataWrapper(SaasVideoData())
    val personal = SaaSUgcPostDataWrapper()
    val live = VideoTabSingleLiveModel()
    val completed = VideoTabSingleLiveModel(true)
    val badge = OrdinaryWithLiveBadge()
    val rawCard = VideoLiveModel()
    verify(FeedContentFilterPolicy.isLiveModel(live))
    verify(FeedContentFilterPolicy.isLiveModel(completed))
    verify(FeedContentFilterPolicy.isLiveModel(DerivedLive()))
    verify(!FeedContentFilterPolicy.isLiveModel(official))
    verify(!FeedContentFilterPolicy.isLiveModel(personal))
    verify(!FeedContentFilterPolicy.isLiveModel(badge))
    verify(!FeedContentFilterPolicy.isLiveModel(rawCard))
    verify(!FeedContentFilterPolicy.isLiveModel(null))
    verify(live.getVideoData() == null)
    val items = listOf(official, live, personal, badge, completed, null, rawCard)
    for (blockPersonal in listOf(false, true)) for (blockLive in listOf(false, true)) {
        val filtered = FeedContentFilterPolicy.filter(items, blockPersonal, blockLive)
        val expected = items.filter { !(blockLive && it in listOf(live, completed) || blockPersonal && it === personal) }
        verify(filtered.items == expected)
        verify(filtered.removed == items.size - expected.size)
        if (!blockPersonal && !blockLive) verify(filtered.items === items)
        verify(filtered.items.contains(badge) && filtered.items.contains(rawCard))
    }
    for (size in 1..3) {
        val onlyLive = List(size) { live }
        val filtered = FeedContentFilterPolicy.filter(onlyLive, false, true)
        verify(filtered.removed == size && filtered.items.isEmpty())
        verify(filtered.remapPosition(2) == 0)
        verify(onlyLive.size == size)
    }
    val mixed = FeedContentFilterPolicy.filter(listOf(live, official, live, badge), false, true)
    verify(mixed.items == listOf(official, badge))
    verify(mixed.remapPosition(0) == 0)
    verify(mixed.remapPosition(1) == 0)
    verify(mixed.remapPosition(2) == 1)
    verify(mixed.remapPosition(3) == 1)
    verify(FeedContentFilterPolicy.filter(listOf(live, personal), true, true).items.isEmpty())
    verify(FeedContentFilterPolicy.filter(listOf(personal), false, true).items == listOf(personal))
    verify(FeedContentFilterPolicy.filter(listOf(live), true, false).items == listOf(live))
    val mini = com.dragon.read.feed.bookmall.subtab.model.VideoMiniGameModel()
    val singleMini = com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleMiniGameModel()
    verify(FeedContentFilterPolicy.filter(listOf(official, mini, singleMini), false, false, true).items == listOf(official))
    verify(FeedContentFilterPolicy.filter(listOf(mini), false, false, false).items == listOf(mini))
    val comicData = SaasVideoData().apply {
        contentType = ContentType.MotionComic
        categorySchema = listOf(Category(1, "都市爱情"))
    }
    val comic = SaasVideoDataWrapper(comicData)
    val dynamic = SaasVideoDataWrapper(SaasVideoData().apply { contentType = ContentType.Renamed })
    val drama = SaasVideoDataWrapper(SaasVideoData().apply {
        contentType = ContentType.ShortPlay
        categorySchema = listOf(Category(2, "悬疑"))
    })
    verify(FeedTagRegistry.videoType(dynamic)?.key == "1007")
    verify(FeedTagRegistry.videoType(comic)?.key == "1004")
    verify(FeedTagRegistry.videoType(drama)?.key == "7")
    verify(FeedContentFilterPolicy.filter(listOf(comic, dynamic, drama), false, false,
        blockedVideoTypes = FeedVideoTypePolicy.DEFAULT_BLOCKED).items == listOf(drama))
    verify(FeedContentFilterPolicy.filter(listOf(comic, drama), false, false,
        checkTags = true, blockedTags = setOf("都市爱情")).items == listOf(drama))
    verify(FeedContentFilterPolicy.filter(listOf(comic), false, false,
        checkTags = true, blockedTags = setOf("爱情")).items == listOf(comic))
    verify(FeedContentFilterPolicy.filter(listOf(comic), false, false,
        checkTags = false, blockedTags = setOf("都市爱情")).items == listOf(comic))
    verify(FeedContentFilterPolicy.filter(listOf(comic), false, false,
        checkTags = true, blockedTags = emptySet()).items == listOf(comic))
    verify(FeedTagPolicy.parseInput(" 都市爱情 | 悬疑，都市爱情\n喜剧 ") == listOf("都市爱情", "悬疑", "喜剧"))
    verify(FeedTagPolicy.decode(FeedTagPolicy.encode(listOf(" a  B ", "悬疑"))) == setOf("a B", "悬疑"))
    verify(FeedTagPolicy.isBlocked(setOf(" a  B "), setOf("A B")))
    verify(FeedTagPolicy.filterByKeyword(listOf("都市爱情", "悬疑"), "爱情") == listOf("都市爱情"))
    verify(FeedVideoTypePolicy.decode("MotionComic\n1007\n01004") == setOf("1004", "1007"))
    verify(FeedVideoTypePolicy.decode(FeedVideoTypePolicy.encode(emptySet())).isEmpty())
    verify(FeedTagRegistry.tagsFor(FakeTitle("都市爱情", "悬疑")) == null)
    val structured = SaasVideoData().apply {
        contentType = 7
        longPressAction = LongPressAction(listOf(
            LongPressActionSelection("悬疑", mapOf("category_id" to "2")),
            LongPressActionSelection("不要这个演员", mapOf("actor_id" to "99")),
            LongPressActionSelection("短剧", mapOf("content_category_type" to "7_short_play"))))
    }
    verify(FeedTagRegistry.tagsFor(structured) == setOf("悬疑"))
    verify(FeedTagRegistry.videoType(structured)?.officialLabel == "短剧")
    val nested = SaasVideoData().apply { videoDetailData = Detail(listOf(Category(3, "喜剧"))) }
    verify(FeedTagRegistry.tagsFor(nested) == setOf("喜剧"))
    val mutable = SaasVideoData()
    verify(FeedTagRegistry.tagsFor(mutable) == null)
    mutable.categorySchema = listOf(Category(4, "逆袭"))
    verify(FeedTagRegistry.tagsFor(mutable) == setOf("逆袭"))
    FeedFilterDiagnostics.reset()
    val combinedItems = listOf(live, mini, personal, comic, drama, badge, null)
    val filtered = FeedContentFilterPolicy.filter(combinedItems, true, true, true,
        setOf("1004"), true, setOf("都市爱情", "悬疑"))
    verify(filtered.items == listOf(badge, null))
    val stats = FeedFilterDiagnostics.snapshot()
    verify(stats.evaluated == 7L && stats.blockedLive == 1L && stats.blockedMiniGame == 1L &&
        stats.blockedPugc == 1L && stats.blockedType == 1L && stats.blockedTag == 1L)
    verify(filtered.remapPosition(5) == 0 && filtered.remapPosition(6) == 1)
    val realPerson = SaasVideoDataWrapper(SaasVideoData().apply {
        contentType = 1
        longPressAction = LongPressAction(listOf(LongPressActionSelection("真人剧",
            mapOf("content_category_type" to "1_short_series"))))
    })
    val otherSeries = SaasVideoDataWrapper(SaasVideoData().apply { contentType = 1 })
    val misleading = SaasVideoDataWrapper(SaasVideoData().apply {
        contentType = 1004
        longPressAction = LongPressAction(listOf(LongPressActionSelection("真人剧",
            mapOf("content_category_type" to "1_short_series"))))
    })
    val typeOnlyLabel = "official:真人剧"
    verify(FeedContentFilterPolicy.filter(listOf(realPerson, otherSeries, comic, misleading), false, false,
        blockedVideoTypes = setOf(typeOnlyLabel)).items == listOf(otherSeries, comic, misleading))
    verify(FeedContentFilterPolicy.filter(listOf(realPerson, otherSeries), false, false,
        blockedVideoTypes = setOf("1")).items.isEmpty())
    verify(FeedVideoTypePolicy.decode(FeedVideoTypePolicy.encode(setOf(typeOnlyLabel))) == setOf(typeOnlyLabel))
    FeedFilterDiagnostics.reset()
    verify(FeedFilterDiagnostics.snapshot() == FeedFilterStats())
    val modern = seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo("现代",
        seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfoDataType.CategoryV2)
    val nativeTags = SaasVideoDataWrapper(TaggedVideoData().apply {
        contentType = 1004
        seriesId = "series-1"
        subTitleList = listOf(modern)
    })
    verify(FeedTagRegistry.tagsFor(nativeTags) == setOf("现代"))
    verify(FeedContentFilterPolicy.filter(listOf(nativeTags, comic), false, false,
        checkTags = true, blockedTags = setOf("现代")).items == listOf(comic))
    val titleOnly = SaasVideoData().apply {
        subTitleList = listOf(seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo("现代",
            seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfoDataType.RecommendReason))
    }
    verify(FeedTagRegistry.tagsFor(titleOnly) == null)
    for (type in listOf(3, 9, 32, 40)) {
        val data = SaasVideoData().apply {
            secondaryInfoList = listOf(seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo("现代", type))
        }
        verify(FeedTagRegistry.tagsFor(data) == setOf("现代"))
    }
    for (type in listOf(1, 21, 28, 999)) {
        val data = SaasVideoData().apply {
            secondaryInfoList = listOf(seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo("现代", type))
        }
        verify(FeedTagRegistry.tagsFor(data) == null)
    }
    val grouped = SaasVideoData().apply {
        secondaryInfoList = listOf(seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo(null, 3,
            listOf(seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo("现代", 9))))
    }
    verify(FeedTagRegistry.tagsFor(grouped) == setOf("现代"))
    nativeTags.mDetailModel = Detail(emptyList(), listOf(modern), episodesId = "series-1")
    nativeTags.getVideoData()!!.subTitleList = emptyList()
    verify(FeedTagRegistry.tagsFor(nativeTags) == setOf("现代"))
    nativeTags.mDetailModel = Detail(listOf(Category(8, "修仙")), episodesId = "different-series")
    verify(FeedTagRegistry.tagsFor(nativeTags) == null)
    val late = SaasVideoDataWrapper(TaggedVideoData().apply { seriesId = "late" })
    verify(FeedTagRegistry.tagsFor(late) == null)
    late.mDetailModel = Detail(emptyList(), secondaryInfoList = listOf(modern), episodesId = "late")
    verify(FeedTagRegistry.tagsFor(late) == setOf("现代"))
    verify(FeedContentFilterPolicy.filter(listOf(late), false, false,
        checkTags = true, blockedTags = setOf("现代")).items.isEmpty())
    val unchanged = SaasVideoData().apply { subTitleList = listOf(modern) }
    val listBefore = unchanged.subTitleList
    FeedTagRegistry.tagsFor(unchanged)
    verify(unchanged.subTitleList === listBefore)
    val rawDetail = SaasVideoDataWrapper(TaggedVideoData(seriesId = "raw"),
        Detail(emptyList(), episodesId = "raw", seriesSubTitleList = listOf("乡村", "现代", "降妖除魔")))
    verify(FeedTagRegistry.tagsFor(rawDetail) == setOf("乡村", "现代", "降妖除魔"))
    verify(FeedContentFilterPolicy.filter(listOf(rawDetail, comic), false, false,
        checkTags = true, blockedTags = setOf("现代")).items == listOf(comic))
    rawDetail.mDetailModel = Detail(emptyList(), episodesId = "other", seriesSubTitleList = listOf("现代"))
    verify(FeedTagRegistry.tagsFor(rawDetail) == null)
    println("ALL $tests LIVE/MINIGAME/PUGC/TYPE/TAG FEED FILTER TESTS PASSED")
}
