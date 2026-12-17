package xyz.kejiyu.hongguo.hooks

fun main() {
    var tests = 0
    fun verify(value: Boolean) { check(value); tests++ }
    val initial = HomeChannelPolicy.discover(listOf("服务端甲", "新频道乙", "其他丙"), listOf(31, 72, 99))
    verify(initial.map { it?.title } == listOf("服务端甲", "新频道乙", "其他丙"))
    verify(initial.map { it?.key } == listOf("id:31", "id:72", "id:99"))
    val reordered = HomeChannelPolicy.discover(listOf("其他丙", "服务端甲", "改名乙"), listOf(99, 31, 72))
    verify(reordered.last()?.key == initial[1]?.key)
    val noIds = HomeChannelPolicy.discover(listOf("A", "B"), emptyList<Any>())
    verify(noIds.map { it?.key } == listOf("title:A", "title:B"))
    verify(HomeChannelPolicy.discover(listOf(" A ", "B"), listOf(1)).first()?.title == "A")
    verify(HomeChannelPolicy.discover(listOf("A", "B"), listOf(1, 1)).map { it?.key } == listOf("title:A", "title:B"))
    verify(HomeChannelPolicy.discover(listOf("A", "A"), listOf(1, 1)).all { it == null })
    verify(HomeChannelPolicy.discover(listOf("A", "A"), listOf(1, 2)).map { it?.key } == listOf("id:1", "id:2"))
    verify(HomeChannelPolicy.discover(listOf("", "B"), listOf(1, 2)).first() == null)
    verify(HomeChannelPolicy.discover(emptyList(), emptyList<Any>()).isEmpty())
    for (master in listOf(false, true)) for (individual in listOf(false, true)) {
        verify(HomeChannelPolicy.active(master, individual) == (master && individual))
        for (hideBar in listOf(false, true)) for (paused in listOf(false, true))
            for (restorePause in listOf(false, true)) for (blocked in listOf(false, true)) {
                val hiddenItem = HomeChannelPolicy.active(master, individual) && blocked
                val hiddenBar = master && hideBar && !(restorePause && paused)
                verify(hiddenItem == (master && individual && blocked))
                verify((!hiddenItem && !hiddenBar) ==
                    (!master || (!individual || !blocked) && (!hideBar || restorePause && paused)))
            }
    }
    verify(HomeChannelPolicy.migrateShown(initial.filterNotNull(), setOf("id:72")) == setOf("id:31", "id:99"))
    verify(HomeChannelPolicy.migrateShown(initial.filterNotNull(), emptySet()) == setOf("id:31", "id:72", "id:99"))
    verify(HomeChannelPolicy.migrateShown(initial.filterNotNull(), setOf("id:31", "id:72", "id:99")).isEmpty())
    verify(HomeChannelPolicy.migrateShown(emptyList(), setOf("id:72")).isEmpty())
    verify(HomeChannelPolicy.migrateShown(initial.filterNotNull(), setOf("id:72", "id:old")) == setOf("id:31", "id:99"))
    verify("id:new" !in HomeChannelPolicy.migrateShown(initial.filterNotNull(), emptySet()))
    val selected = setOf("id:72", "title:动态\n频道,含分隔", "title: 更多 ", "title:日本語")
    verify(HomeChannelPolicy.decode(HomeChannelPolicy.encode(selected)) == selected)
    verify(HomeChannelPolicy.decode("").isEmpty())
    verify(HomeChannelPolicy.decode("!invalid!").isEmpty())
    verify(HomeChannelPolicy.decode(HomeChannelPolicy.encode(setOf("not-a-channel"))).isEmpty())
    verify(HomeChannelPolicy.encode(selected) == HomeChannelPolicy.encode(selected.reversed().toSet()))
    val titles = listOf("推荐", "漫剧", "找剧", "直播")
    for (mask in 0..15) for (selectedIndex in -1..5) {
        val hidden = titles.indices.filter { mask and (1 shl it) != 0 }.map { "title:${titles[it]}" }.toSet()
        val plan = HomeChannelPolicy.plan(titles, emptyList<Any>(), hidden, true, selectedIndex)
        verify(plan.keepIndices.isNotEmpty())
        verify(plan.selected in plan.keepIndices.indices)
        verify(plan.keepIndices == plan.keepIndices.sorted())
        if (mask == 15) verify(plan.removed.isEmpty() && plan.keepIndices.size == titles.size)
        else verify(plan.removed.map { it.key }.toSet() == hidden)
    }
    val shifted = HomeChannelPolicy.plan(titles, emptyList<Any>(), setOf("title:漫剧"), true, 1)
    verify(shifted.keepIndices == listOf(0, 2, 3) && shifted.selected == 1)
    val disabled = HomeChannelPolicy.plan(titles, emptyList<Any>(), setOf("title:漫剧"), false, 1)
    verify(disabled.keepIndices == listOf(0, 1, 2, 3) && disabled.selected == 1)
    val ambiguous = HomeChannelPolicy.plan(listOf("重复", "重复", "推荐"), emptyList<Any>(),
        setOf("title:重复", "title:推荐"), true, 2)
    verify(ambiguous.keepIndices == listOf(0, 1))
    println("ALL $tests DYNAMIC HOME CHANNEL POLICY TESTS PASSED")
}
