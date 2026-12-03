package xyz.kejiyu.hongguo.hooks

private class RightState(val visible: Boolean, val count: Int)

private class FakeRightView(private val recovery: RightBindingRecovery) {
    var visibility = 0
    var text = ""
    var nativeRuns = 0
    var childAlpha = 1f
    var nativeAlphaAllowed = false
    var nested: FakeRightView? = null
    var scopeRestored = false

    fun bind(state: RightState) {
        nativeRuns++
        if (recovery.bindingRoot() === this) {
            visibility = if (state.visible) 0 else 8
            recovery.requestedVisibility(this, visibility)
            nativeAlphaAllowed = true
        } else visibility = 8
        if (visibility != 0) return
        childAlpha = if (nativeAlphaAllowed) 1f else 0f
        text = state.count.toString()
        nested?.let { child ->
            val method = child.javaClass.getDeclaredMethod("bind", RightState::class.java).apply { isAccessible = true }
            recovery.bind(child, method, RightState(true, 9), 0) { method.invoke(child, RightState(true, 9)) }
            scopeRestored = recovery.bindingRoot() === this
        }
    }
}

fun main() {
    var cases = 0
    fun verify(condition: Boolean) { check(condition); cases++ }
    val recovery = RightBindingRecovery()
    val view = FakeRightView(recovery)
    val method = view.javaClass.getDeclaredMethod("bind", RightState::class.java).apply { isAccessible = true }
    val value = RightState(true, 123)
    recovery.bind(view, method, value, 0) { method.invoke(view, value) }
    verify(view.text == "123")
    verify(recovery.views().single() === view)
    verify(recovery.visibility(view) == 0)
    verify(recovery.bindingRoot() == null)
    view.visibility = 8
    view.text = ""
    view.childAlpha = 0f
    var callbacks = 0
    verify(recovery.replay(view, 10) { target, data ->
        callbacks++
        verify(data === value)
        target.invoke(view, data)
    })
    verify(view.visibility == 0 && view.text == "123" && view.childAlpha == 1f)
    verify(callbacks == 1 && view.nativeRuns == 2)
    verify(!recovery.replay(view, 10) { _, _ -> error("same pause must not bind again") })
    view.text = ""
    view.childAlpha = 0f
    verify(recovery.replay(view, 10, repair = true) { target, data -> target.invoke(view, data) })
    verify(view.text == "123" && view.childAlpha == 1f)
    verify(recovery.replay(view, 11) { target, data -> target.invoke(view, data) })
    val hidden = RightState(false, 4)
    recovery.bind(view, method, hidden, 0) { method.invoke(view, hidden) }
    verify(view.visibility == 8 && recovery.visibility(view) == 8)
    verify(!recovery.replay(view, 12) { _, _ -> error("native-hidden item must remain hidden") })
    verify(!recovery.replay(view, 12, repair = true) { _, _ -> error("repair must respect native hidden") })
    val update = RightState(true, 456)
    recovery.bind(view, method, update, 8) { method.invoke(view, update) }
    verify(recovery.visibility(view) == 0 && view.text == "456")
    verify(recovery.replay(view, 12) { target, data -> verify(data === update); target.invoke(view, data) })
    verify(recovery.bindingRoot() == null)
    recovery.forget(view)
    verify(recovery.visibility(view) == null)
    verify(recovery.views().isEmpty())
    verify(!recovery.replay(view, 13) { _, _ -> error("released view must not bind") })
    recovery.bind(view, method, value, 0) { method.invoke(view, value) }
    verify(runCatching { recovery.replay(view, 14) { _, _ -> error("failed replay") } }.isFailure)
    verify(recovery.bindingRoot() == null)
    verify(recovery.replay(view, 14) { target, data -> target.invoke(view, data) })
    view.nested = FakeRightView(recovery)
    recovery.bind(view, method, value, 0) { method.invoke(view, value) }
    verify(view.scopeRestored && recovery.bindingRoot() == null)
    verify(recovery.visibility(view.nested!!) == 0)
    verify(recovery.replay(view, 14) { target, data -> target.invoke(view, data) })
    verify(view.scopeRestored && recovery.bindingRoot() == null)
    recovery.bind(view, method, value, 0) { recovery.requestedVisibility(view.nested!!, 8) }
    verify(recovery.visibility(view) == 0)
    verify(runCatching { recovery.bind(view, method, hidden, 0) { error("failed bind") } }.isFailure)
    verify(recovery.visibility(view) == 0 && recovery.bindingRoot() == null)
    val pause = PlaybackRecoveryState()
    pause.start()
    pause.markApplied(true)
    val revision = pause.revision
    verify(pause.isCurrent(revision, true))
    verify(PlaybackRecoveryState.retryDelay(0) == 360L)
    verify(PlaybackRecoveryState.retryDelay(1) == 440L)
    verify(PlaybackRecoveryState.retryDelay(2) == null)
    verify(PlaybackRecoveryState.retryDelay(-1) == null)
    pause.markApplied(false)
    verify(!pause.isCurrent(revision, true))
    pause.markApplied(true)
    val beforeBackground = pause.revision
    pause.stop()
    verify(!pause.isCurrent(beforeBackground, true))
    pause.start()
    verify(pause.needsApply(true))
    pause.markApplied(true)
    val beforeToggle = pause.revision
    pause.invalidate()
    verify(!pause.isCurrent(beforeToggle, true))
    println("ALL $cases RIGHT BINDING/PAUSE RECOVERY TESTS PASSED")
}
