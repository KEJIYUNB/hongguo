package xyz.kejiyu.hongguo.hooks

import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDataWrapper
import com.dragon.read.component.shortvideo.data.ugc.SaaSUgcPostDataWrapper
import com.dragon.read.feed.bookmall.subtab.model.VideoLiveModel
import com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleLiveModel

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
    println("ALL $tests LIVE/PERSONAL INDEPENDENT FILTER TESTS PASSED")
}
