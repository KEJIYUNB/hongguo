package xyz.kejiyu.hongguo.hooks

internal object PauseRestorePolicy {
    private val conditionalClasses = setOf(
        "com.dragon.read.component.shortvideo.impl.rightview.PugcSubscribeView",
        "com.dragon.read.component.shortvideo.impl.rightview.SeriesFollowUpdateView",
        "com.dragon.read.component.shortvideo.impl.infopanel.FollowUpdateLottieView",
        "com.dragon.read.compose.AvatarComposeComponent",
    )

    fun nativeConditional(className: String): Boolean = className in conditionalClasses

    fun targetVisibility(saved: Int?, temporary: Int?, mask: Int?, restoreAction: Boolean): Int? {
        val native = saved ?: temporary ?: mask ?: return null
        return if (restoreAction) 0 else native
    }
}
