package xyz.kejiyu.hongguo.hooks

import android.view.View

internal inline fun <T> Hooks.internalViewMutation(block: () -> T): T {
    val old = gInternalViewMutation.get() == true
    gInternalViewMutation.set(true)
    return try { block() } finally { gInternalViewMutation.set(old) }
}

internal fun Hooks.rememberViewState(v: View, desiredVisibility: Int? = null) {
    if (isVideoRenderNode(v)) return
    synchronized(gSavedViewStates) {
        val old = gSavedViewStates[v]
        if (old == null) {
            gSavedViewStates[v] = SavedViewState(desiredVisibility ?: v.visibility, v.alpha)
        } else if (desiredVisibility != null) {

            old.visibility = desiredVisibility
        }
    }
}
