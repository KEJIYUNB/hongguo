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
    for (mask in 0 until 64) {
        val master = mask and 1 != 0
        val manual = mask and 2 != 0
        val showOnPause = mask and 4 != 0
        val paused = mask and 8 != 0
        val playback = mask and 16 != 0
        val windowed = mask and 32 != 0
        val expected = master && manual && showOnPause && paused && playback && !windowed
        verify(FullscreenStatusPolicy.shouldShowOnPause(master, manual, showOnPause, paused, playback, windowed) == expected,
            "pause status bar policy mismatch: $mask")
    }
    for (domestic in listOf(false, true)) {
        for (landscape in listOf(false, true)) {
            for (paused in listOf(false, true, false, true, false)) {
                val show = FullscreenStatusPolicy.shouldShowOnPause(true, true, true, paused, true, false)
                val hide = !show && FullscreenStatusPolicy.shouldHide(true, true, false, true, landscape, domestic)
                verify(show == paused && hide != paused, "pause/resume priority mismatch: $domestic/$landscape/$paused")
            }
        }
    }
    println("ALL $count STATUS BAR POLICY TESTS PASSED")
}
