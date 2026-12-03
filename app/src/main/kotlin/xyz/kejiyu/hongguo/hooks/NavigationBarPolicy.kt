package xyz.kejiyu.hongguo.hooks

internal object NavigationBarPolicy {
    fun shouldHide(master: Boolean, manualHide: Boolean, windowed: Boolean, landscapePlayback: Boolean): Boolean =
        master && (manualHide || !windowed && landscapePlayback)
}
