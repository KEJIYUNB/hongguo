package xyz.kejiyu.hongguo.hooks

import java.lang.ref.WeakReference

internal class UiRefreshQueue<T : Any>(private val limit: Int = 24, private val coveredBy: (T, T) -> Boolean) {
    private val pending = ArrayList<WeakReference<T>>()

    init {
        require(limit > 0)
    }

    private fun snapshot(): List<T> {
        val result = ArrayList<T>(pending.size)
        var index = pending.lastIndex
        while (index >= 0) {
            val value = pending[index].get()
            if (value == null) pending.removeAt(index) else result.add(value)
            index--
        }
        return result
    }

    private fun removeIdentity(value: T) {
        var index = pending.lastIndex
        while (index >= 0) {
            val current = pending[index].get()
            if (current == null || current === value) pending.removeAt(index)
            index--
        }
    }

    @Synchronized
    fun offer(value: T): Boolean {
        val current = snapshot()
        if (current.any { it === value || coveredBy(value, it) }) return true
        for (root in current) if (coveredBy(root, value)) removeIdentity(root)
        if (pending.size >= limit) return false
        pending.add(WeakReference(value))
        return true
    }

    @Synchronized
    fun removeCoveredBy(value: T) {
        for (root in snapshot()) if (root === value || coveredBy(root, value)) removeIdentity(root)
    }

    @Synchronized
    fun drain(): List<T> {
        val result = snapshot()
        pending.clear()
        return result
    }

    @Synchronized
    fun isNotEmpty(): Boolean = snapshot().isNotEmpty()

    @Synchronized
    fun clear() {
        pending.clear()
    }
}
