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
    println("ALL $tests DYNAMIC HOME CHANNEL POLICY TESTS PASSED")
}
