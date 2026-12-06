package xyz.kejiyu.hongguo.hooks

internal object FullscreenStatusPolicy {
    private val activities = setOf(
        "com.dragon.read.component.shortvideo.impl.ShortSeriesActivity",
        "com.dragon.read.component.shortvideo.impl.seriesdetail.ShortSeriesDetailActivity",
        "com.dragon.read.component.shortvideo.impl.albumdetail.VideoAlbumDetailActivity",
    )

    fun knownPlaybackActivity(name: String): Boolean =
        name in activities || name.contains("ShortSeries", true) || name.contains("VideoAlbum", true)

    fun shouldShowOnPause(
        master: Boolean,
        manualHide: Boolean,
        showOnPause: Boolean,
        paused: Boolean,
        playback: Boolean,
        windowed: Boolean,
    ): Boolean = master && manualHide && showOnPause && paused && playback && !windowed

    fun shouldHide(
        master: Boolean,
        manualHide: Boolean,
        windowed: Boolean,
        playbackActivity: Boolean,
        landscapeVideo: Boolean,
        domestic: Boolean = false,
    ): Boolean = !windowed && (playbackActivity && !domestic || master && manualHide || landscapeVideo)
}
