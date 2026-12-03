package xyz.kejiyu.hongguo.hooks

import java.lang.ref.WeakReference
import java.util.WeakHashMap

internal data class SpeedUiState(val visibility: Int, val alpha: Float)

internal class SpeedUiRecovery<T : Any> {
    private var owner: WeakReference<Any>? = null
    private var content: Any? = null
    private val states = WeakHashMap<T, SpeedUiState>()
    var generation = 0L
        private set

    fun owns(target: Any): Boolean = owner?.get() === target

    fun matches(target: Any, key: Any): Boolean = owns(target) && content == key

    fun begin(target: Any, key: Any): Boolean {
        if (matches(target, key)) return false
        clear()
        owner = WeakReference(target)
        content = key
        return true
    }

    fun remember(view: T, visibility: Int, alpha: Float) {
        if (owner?.get() == null || states.containsKey(view)) return
        states[view] = SpeedUiState(visibility, alpha)
    }

    fun snapshot(target: Any, key: Any): List<Pair<T, SpeedUiState>> =
        if (matches(target, key)) states.entries.map { it.key to it.value } else emptyList()

    fun clear() {
        generation++
        owner = null
        content = null
        states.clear()
    }
}
