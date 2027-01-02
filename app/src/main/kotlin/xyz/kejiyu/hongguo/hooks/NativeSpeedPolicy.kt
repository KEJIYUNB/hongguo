package xyz.kejiyu.hongguo.hooks

import java.util.WeakHashMap

internal object NativeSpeedPolicy {
    private val manual = WeakHashMap<Any, String>()
    private val applying = ThreadLocal<Boolean>()

    @Synchronized fun observe(player: Any, key: String, priority: Boolean) {
        if (priority && applying.get() != true && key.isNotBlank()) manual[player] = key
    }

    @Synchronized fun active(player: Any, key: String): Boolean {
        val saved = manual[player] ?: return false
        if (saved == key && key.isNotBlank()) return true
        manual.remove(player)
        return false
    }

    @Synchronized fun clear(player: Any) { manual.remove(player) }

    @Synchronized fun reset() { manual.clear() }

    fun <T> apply(block: () -> T): T {
        val previous = applying.get()
        applying.set(true)
        return try { block() } finally {
            if (previous == null) applying.remove() else applying.set(previous)
        }
    }
}
