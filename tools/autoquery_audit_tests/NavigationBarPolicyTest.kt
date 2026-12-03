package xyz.kejiyu.hongguo.hooks

fun main() {
    var tests = 0
    fun verify(value: Boolean) { check(value); tests++ }
    for (master in listOf(false, true)) for (manual in listOf(false, true))
        for (windowed in listOf(false, true)) for (landscape in listOf(false, true)) {
            val expected = master && (manual || !windowed && landscape)
            verify(NavigationBarPolicy.shouldHide(master, manual, windowed, landscape) == expected)
        }
    verify(NavigationBarPolicy.shouldHide(true, false, false, true))
    verify(!NavigationBarPolicy.shouldHide(true, false, false, false))
    verify(!NavigationBarPolicy.shouldHide(true, false, true, true))
    verify(!NavigationBarPolicy.shouldHide(false, false, false, true))
    verify(NavigationBarPolicy.shouldHide(true, true, false, false))
    verify(NavigationBarPolicy.shouldHide(true, true, false, true))
    println("ALL $tests NAVIGATION BAR MODE POLICY TESTS PASSED")
}
