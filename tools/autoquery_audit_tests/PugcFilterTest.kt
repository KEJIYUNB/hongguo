package xyz.kejiyu.hongguo.hooks

import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoDataWrapper
import com.dragon.read.component.shortvideo.data.ugc.SaaSPostUserInfo
import com.dragon.read.component.shortvideo.data.ugc.SaaSSeriesUgcPostData
import com.dragon.read.component.shortvideo.data.ugc.SaaSSeriesUgcPostDataWrapper
import com.dragon.read.component.shortvideo.data.ugc.SaaSUgcPostData
import com.dragon.read.component.shortvideo.data.ugc.SaaSUgcPostDataWrapper

private class OfficialWithUserInfo(val userInfo: SaaSPostUserInfo = SaaSPostUserInfo())
private class CustomUgcWrapper : SaaSUgcPostDataWrapper()

fun main() {
    val official = SaasVideoDataWrapper(SaasVideoData())
    val personal = SaaSUgcPostDataWrapper()
    val series = SaaSSeriesUgcPostDataWrapper()
    check(PugcFilterPolicy.isPugcModel(personal))
    check(PugcFilterPolicy.isPugcModel(series))
    check(PugcFilterPolicy.isPugcModel(SaaSUgcPostData()))
    check(PugcFilterPolicy.isPugcModel(SaaSSeriesUgcPostData()))
    check(PugcFilterPolicy.isPugcModel(CustomUgcWrapper()))
    check(PugcFilterPolicy.isPugcModel(SaasVideoDataWrapper(SaaSUgcPostData())))
    check(!PugcFilterPolicy.isPugcModel(official))
    check(!PugcFilterPolicy.isPugcModel(OfficialWithUserInfo()))
    check(!PugcFilterPolicy.isPugcModel(null))
    check(!PugcFilterPolicy.isPugcModel(SaasVideoDataWrapper(null)))
    for (size in 1..3) {
        val allPersonal = List(size) { personal }
        val filtered = PugcFilterPolicy.filter(allPersonal)
        check(filtered.removed == size && filtered.items.isEmpty())
        check(filtered.remapPosition(2) == 0)
    }
    val mixed = listOf(personal, official, series)
    val result = PugcFilterPolicy.filter(mixed)
    check(result.items == listOf(official))
    check(result.removed == 2)
    check(result.remapPosition(0) == 0)
    check(result.remapPosition(2) == 0)
    check(mixed.size == 3 && mixed.first() === personal)
    val ordered = listOf(personal, official, series, "card", official, personal)
    val output = PugcFilterPolicy.filter(ordered)
    check(output.items == listOf(official, "card", official))
    check(output.remapPosition(0) == 0)
    check(output.remapPosition(1) == 0)
    check(output.remapPosition(2) == 1)
    check(output.remapPosition(3) == 1)
    check(output.remapPosition(4) == 2)
    check(output.remapPosition(5) == 2)
    check(output.remapPosition(-1) == 0)
    check(output.remapPosition(99) == 2)
    val unchanged = listOf(official, null, "unknown", OfficialWithUserInfo())
    check(PugcFilterPolicy.filter(unchanged).items === unchanged)
    check(PugcFilterPolicy.filter(emptyList<Any>()).removed == 0)
    val adapter = ArrayList<Any?>()
    val pages = ArrayList<List<*>>()
    val first = PugcFilterPolicy.filter(mixed)
    pages.add(first.items)
    adapter.addAll(first.items)
    val next = PugcFilterPolicy.filter(listOf(series, "card", official))
    val start = adapter.size
    pages.add(next.items)
    adapter.addAll(next.items)
    check(start == pages.first().size)
    check(adapter.size == pages.sumOf { it.size })
    check(adapter.none { PugcFilterPolicy.isPugcModel(it) })
    val budget = PugcRefillBudget()
    val stale = checkNotNull(budget.reserve())
    check(budget.reserve() == null)
    budget.reset()
    check(!budget.begin(stale))
    repeat(3) {
        val token = checkNotNull(budget.reserve())
        check(budget.begin(token))
        check(!budget.begin(token))
    }
    check(budget.attempts == 3 && budget.reserve() == null)
    budget.reset()
    check(budget.attempts == 0 && budget.reserve() != null)
    println("PUGC filter regression passed: model identity, 1/2/3-item batches, all-blocked batches, wrapped data, position mapping, page consistency, bounded refill")
}
