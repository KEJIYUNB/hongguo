package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.util.WeakHashMap

internal class RightBindingRecovery {
    private class Binding(val method: Method, val value: Any, var visibility: Int, var revision: Long? = null)
    private class Scope(val view: Any, var visibility: Int)
    private val bindings = WeakHashMap<Any, Binding>()
    private val scope = ThreadLocal<Scope>()

    fun bindingRoot(): Any? = scope.get()?.view

    fun views(): List<Any> = bindings.keys.toList()

    fun visibility(view: Any): Int? = bindings[view]?.visibility

    fun requestedVisibility(view: Any, visibility: Int) {
        scope.get()?.takeIf { it.view === view }?.visibility = visibility
    }

    private fun <T> native(view: Any, visibility: Int, block: () -> T): Pair<T, Int> {
        val previous = scope.get()
        val current = Scope(view, visibility)
        scope.set(current)
        return try {
            block() to current.visibility
        } finally {
            if (previous == null) scope.remove() else scope.set(previous)
        }
    }

    fun <T> bind(view: Any, method: Method, value: Any, visibility: Int, block: () -> T): T {
        val (result, nativeVisibility) = native(view, visibility, block)
        bindings[view] = Binding(method, value, nativeVisibility)
        return result
    }

    fun replay(view: Any, revision: Long, repair: Boolean = false, apply: (Method, Any) -> Unit): Boolean {
        val binding = bindings[view] ?: return false
        if (binding.visibility != 0 || !repair && binding.revision == revision) return false
        binding.revision = revision
        try {
            val (_, visibility) = native(view, binding.visibility) { apply(binding.method, binding.value) }
            binding.visibility = visibility
            return true
        } catch (error: Throwable) {
            binding.revision = null
            throw error
        }
    }

    fun forget(view: Any) {
        bindings.remove(view)
    }
}
