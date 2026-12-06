package xyz.kejiyu.hongguo.hooks

import java.lang.ref.ReferenceQueue
import java.lang.ref.WeakReference

internal class IdentityWeakSet {
    private val queue = ReferenceQueue<Any>()
    private val entries = HashSet<IdentityReference>()

    @Synchronized
    fun add(value: Any): Boolean {
        removeCollected()
        return entries.add(IdentityReference(value, queue))
    }

    @Synchronized
    fun contains(value: Any): Boolean {
        removeCollected()
        return entries.contains(IdentityReference(value, null))
    }

    private fun removeCollected() {
        while (true) {
            val reference = queue.poll() as? IdentityReference ?: return
            entries.remove(reference)
        }
    }

    private class IdentityReference(value: Any, queue: ReferenceQueue<Any>?) : WeakReference<Any>(value, queue) {
        private val identityHash = System.identityHashCode(value)

        override fun hashCode(): Int = identityHash

        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            val value = get() ?: return false
            val otherValue = (other as? IdentityReference)?.get() ?: return false
            return value === otherValue
        }
    }
}

internal object SidebarSettingsPolicy {
    private val functionDataStateOwners = setOf(
        "com.dragon.read.leftslidepage.q1",
        "com.dragon.read.leftslidepage.a1",
    )

    fun isFunctionStateOwner(typeName: String, mutableStateFieldCount: Int): Boolean =
        typeName in functionDataStateOwners && mutableStateFieldCount == 8

    fun identityWeakSet(): IdentityWeakSet = IdentityWeakSet()

    fun isSettingsEntry(item: Any?, itemClasses: List<Class<*>>, injectedRows: IdentityWeakSet): Boolean =
        item != null && itemClasses.any { it.isInstance(item) } && injectedRows.contains(item)

    fun addAfterOfflineRow(rows: MutableList<Any?>, entry: Any, offlineRow: Any?): Boolean {
        if (rows.any { it === entry }) return false
        val offlineIndex = if (offlineRow == null) -1 else rows.indexOfFirst { it === offlineRow }
        rows.add(if (offlineIndex < 0) rows.size else offlineIndex + 1, entry)
        return true
    }
}
