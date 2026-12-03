package xyz.kejiyu.hongguo.hooks

internal class NativeContentLoadScope {
    private class Frame(val owner: Any, var visibility: Int)
    private val current = ThreadLocal<Frame>()

    fun root(): Any? = current.get()?.owner

    fun requested(owner: Any, visibility: Int) {
        current.get()?.takeIf { it.owner === owner }?.visibility = visibility
    }

    fun <T> run(owner: Any, visibility: Int, action: () -> T, finish: (Int) -> Unit): T {
        val before = current.get()
        val frame = Frame(owner, visibility)
        current.set(frame)
        return try {
            action()
        } finally {
            if (before == null) current.remove() else current.set(before)
            finish(frame.visibility)
        }
    }
}

internal object CatalogVisibilityPolicy {
    fun hideEntry(master: Boolean, enabled: Boolean, pauseRestore: Boolean): Boolean = master && enabled && !pauseRestore
}
