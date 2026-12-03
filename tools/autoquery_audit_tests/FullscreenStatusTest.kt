package xyz.kejiyu.hongguo.hooks

fun main() {
    var count = 0
    fun verify(value: Boolean, name: String) {
        check(value) { name }
        count++
    }
    for (master in listOf(false, true)) {
        for (manual in listOf(false, true)) {
            for (windowed in listOf(false, true)) {
                for (playback in listOf(false, true)) {
                    for (landscape in listOf(false, true)) {
                        val expected = !windowed && (playback || master && manual || landscape)
                        verify(FullscreenStatusPolicy.shouldHide(master, manual, windowed, playback, landscape) == expected,
                            "international policy changed: $master/$manual/$windowed/$playback/$landscape")
                        val domesticExpected = !windowed && (master && manual || landscape)
                        verify(FullscreenStatusPolicy.shouldHide(master, manual, windowed, playback, landscape, true) == domesticExpected,
                            "domestic policy mismatch: $master/$manual/$windowed/$playback/$landscape")
                    }
                }
            }
        }
    }
    for (name in listOf(
        "com.dragon.read.component.shortvideo.impl.ShortSeriesActivity",
        "com.dragon.read.component.shortvideo.impl.seriesdetail.ShortSeriesDetailActivity",
        "com.dragon.read.component.shortvideo.impl.albumdetail.VideoAlbumDetailActivity",
    )) {
        verify(FullscreenStatusPolicy.knownPlaybackActivity(name), "known playback activity lost: $name")
        for (manual in listOf(false, true, false, true, false)) {
            verify(FullscreenStatusPolicy.shouldHide(true, manual, false, true, false, true) == manual,
                "domestic portrait switch ignored: $name/$manual")
        }
    }
    for (manual in listOf(false, true)) {
        verify(FullscreenStatusPolicy.shouldHide(true, manual, false, true, true, true),
            "domestic landscape no longer fullscreen: $manual")
        verify(!FullscreenStatusPolicy.shouldHide(true, manual, true, true, true, true),
            "domestic split screen forced fullscreen: $manual")
        verify(FullscreenStatusPolicy.shouldHide(true, manual, false, false, false, true) == manual,
            "domestic home switch ignored: $manual")
    }
    verify(!FullscreenStatusPolicy.shouldHide(true, false, false, true, false, true),
        "domestic portrait remains hidden after leaving landscape")
    verify(!FullscreenStatusPolicy.knownPlaybackActivity("com.dragon.read.pages.main.MainFragmentActivity"),
        "home incorrectly treated as playback activity")
    println("ALL $count STATUS BAR POLICY TESTS PASSED")
}
