package xyz.kejiyu.hongguo.hooks

import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import org.junit.Assert.*
import org.junit.Test
import seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo
import seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfoDataType

private class MetadataWrapper(private val data: SaasVideoData, @JvmField var mDetailModel: MetadataDetail? = null) {
    fun getVideoData(): SaasVideoData = data
}

private class MetadataDetail(
    @JvmField val episodesId: String,
    @JvmField val subTitleList: List<Any> = emptyList(),
    @JvmField val seriesSubTitleList: List<String> = emptyList(),
)

class FeedTagMetadataTest {
    @Test fun displayedCategoryIsReadWithoutChangingTheCard() {
        val row = SecondaryInfo("现代", SecondaryInfoDataType.CategoryV2)
        val data = SaasVideoData().apply { subTitleList = listOf(row) }
        val original = data.subTitleList
        assertEquals(setOf("现代"), FeedTagRegistry.tagsFor(data))
        assertSame(original, data.subTitleList)
        assertEquals("现代", row.content)
    }

    @Test fun recommendationAndActorTextAreNotGenres() {
        val data = SaasVideoData().apply {
            subTitleList = listOf(
                SecondaryInfo("现代", SecondaryInfoDataType.RecommendReason),
                SecondaryInfo("现代", SecondaryInfoDataType.Actor),
            )
        }
        assertNull(FeedTagRegistry.tagsFor(data))
    }

    @Test fun matchingDetailContributesTagsButReusedForeignDetailDoesNot() {
        val wrapper = MetadataWrapper(SaasVideoData(seriesId = "current"),
            MetadataDetail("current", seriesSubTitleList = listOf("乡村", "现代", "降妖除魔")))
        assertEquals(setOf("乡村", "现代", "降妖除魔"), FeedTagRegistry.tagsFor(wrapper))
        wrapper.mDetailModel = MetadataDetail("previous", seriesSubTitleList = listOf("现代"))
        assertNull(FeedTagRegistry.tagsFor(wrapper))
    }

    @Test fun metadataAddedAfterAnUnknownReadIsReadAgain() {
        val wrapper = MetadataWrapper(SaasVideoData(seriesId = "late"))
        assertNull(FeedTagRegistry.tagsFor(wrapper))
        wrapper.mDetailModel = MetadataDetail("late",
            subTitleList = listOf(SecondaryInfo("现代", SecondaryInfoDataType.Tags)))
        assertEquals(setOf("现代"), FeedTagRegistry.tagsFor(wrapper))
    }
}
