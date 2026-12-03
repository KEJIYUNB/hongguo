package xyz.kejiyu.hongguo.hooks

fun main() {
    var checks = 0
    fun verify(value: Boolean) { check(value); checks++ }
    val classes = listOf(
        "com.dragon.read.component.shortvideo.impl.rightview.PugcSubscribeView",
        "com.dragon.read.component.shortvideo.impl.rightview.SeriesFollowUpdateView",
        "com.dragon.read.component.shortvideo.impl.infopanel.FollowUpdateLottieView",
        "com.dragon.read.compose.AvatarComposeComponent",
    )
    for (name in classes) verify(PauseRestorePolicy.nativeConditional(name))
    verify(!PauseRestorePolicy.nativeConditional("android.widget.TextView"))
    verify(!PauseRestorePolicy.nativeConditional("com.dragon.read.component.shortvideo.ssbiz.like.ui.a"))
    verify(!PauseRestorePolicy.nativeConditional("com.dragon.read.component.shortvideo.ssbiz.collect.ui.b"))
    for (visibility in listOf(0, 4, 8)) {
        verify(PauseRestorePolicy.targetVisibility(visibility, null, null, false) == visibility)
        verify(PauseRestorePolicy.targetVisibility(null, visibility, null, false) == visibility)
        verify(PauseRestorePolicy.targetVisibility(null, null, visibility, false) == visibility)
    }
    verify(PauseRestorePolicy.targetVisibility(null, null, null, false) == null)
    verify(PauseRestorePolicy.targetVisibility(null, null, null, true) == null)
    verify(PauseRestorePolicy.targetVisibility(8, 0, 0, false) == 8)
    verify(PauseRestorePolicy.targetVisibility(4, 0, 0, false) == 4)
    verify(PauseRestorePolicy.targetVisibility(0, 8, 8, false) == 0)
    verify(PauseRestorePolicy.targetVisibility(8, 8, 8, true) == 0)
    println("ALL $checks NATIVE PAUSE VISIBILITY POLICY TESTS PASSED")
}
