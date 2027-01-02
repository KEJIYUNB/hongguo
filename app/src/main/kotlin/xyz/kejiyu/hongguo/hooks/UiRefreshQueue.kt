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

    @Synchronized
    fun offer(value: T): Boolean {
        var index = pending.lastIndex
        while (index >= 0) {
            val root = pending[index].get()
            if (root == null) pending.removeAt(index)
            else if (root === value || coveredBy(value, root)) return true
            index--
        }
        removeCoveredBy(value)
        if (pending.size >= limit) return false
        pending.add(WeakReference(value))
        return true
    }

    @Synchronized
    fun removeCoveredBy(value: T) {
        var index = pending.lastIndex
        while (index >= 0) {
            val root = pending[index].get()
            if (root == null || root === value || coveredBy(root, value)) pending.removeAt(index)
            index--
        }
    }

    @Synchronized
    fun drain(): List<T> {
        val result = snapshot()
        pending.clear()
        return result
    }

    @Synchronized
    fun isNotEmpty(): Boolean {
        while (pending.isNotEmpty() && pending.last().get() == null) pending.removeAt(pending.lastIndex)
        return pending.isNotEmpty()
    }

    @Synchronized
    fun clear() {
        pending.clear()
    }
}
