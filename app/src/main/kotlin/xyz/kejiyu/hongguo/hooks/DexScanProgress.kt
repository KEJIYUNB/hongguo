package xyz.kejiyu.hongguo.hooks

internal enum class DexScanPhase { IDLE, SCANNING, SUCCESS, FAILED, CACHE_HIT, SKIPPED }

internal data class DexScanSnapshot(
    val phase: DexScanPhase = DexScanPhase.IDLE,
    val title: String = "准备查询",
    val detail: String = "",
    val total: Int = 0,
    val completed: Int = 0,
    val skipped: Int = 0,
    val startedAt: Long = 0L,
) {
    val remaining: Int get() = (total - completed - skipped).coerceAtLeast(0)
    val terminal: Boolean get() = phase == DexScanPhase.SUCCESS || phase == DexScanPhase.FAILED || phase == DexScanPhase.CACHE_HIT || phase == DexScanPhase.SKIPPED
    val promptRequired: Boolean get() = phase == DexScanPhase.SCANNING || phase == DexScanPhase.SUCCESS || phase == DexScanPhase.FAILED
}

internal class DexScanProgress(private val observer: (DexScanSnapshot) -> Unit) {
    @Volatile var snapshot = DexScanSnapshot()
        private set

    private fun publish(next: DexScanSnapshot) {
        snapshot = next
        observer(next)
    }

    @Synchronized fun begin(detail: String) {
        when (snapshot.phase) {
            DexScanPhase.IDLE -> publish(DexScanSnapshot(DexScanPhase.SCANNING, "准备查询", detail, startedAt = System.nanoTime()))
            DexScanPhase.SCANNING -> publish(snapshot.copy(title = "准备查询", detail = detail))
            else -> check(false) { "A completed query cannot be restarted" }
        }
    }

    @Synchronized fun plan(total: Int) {
        check(snapshot.phase == DexScanPhase.SCANNING && total > 0 && snapshot.completed == 0)
        publish(snapshot.copy(total = total))
    }

    @Synchronized fun stage(title: String, detail: String = "") {
        if (snapshot.phase == DexScanPhase.SCANNING) publish(snapshot.copy(title = title, detail = detail))
    }

    @Synchronized fun advance() = advanceBy(1)

    @Synchronized fun advanceBy(count: Int) {
        if (snapshot.phase != DexScanPhase.SCANNING || count <= 0) return
        val cap = (snapshot.total - snapshot.skipped).coerceAtLeast(snapshot.completed)
        publish(snapshot.copy(completed = (snapshot.completed + count).coerceAtMost(cap)))
    }

    @Synchronized fun finish() {
        if (snapshot.phase != DexScanPhase.SCANNING) return
        publish(snapshot.copy(completed = snapshot.total - snapshot.skipped))
    }

    @Synchronized fun skip(count: Int, detail: String) {
        check(snapshot.phase == DexScanPhase.SCANNING && count in 0..snapshot.remaining)
        publish(snapshot.copy(skipped = snapshot.skipped + count, detail = detail))
    }

    @Synchronized fun succeed(detail: String, partial: Boolean = false) {
        check(snapshot.phase == DexScanPhase.SCANNING && snapshot.total > 0 && snapshot.remaining == 0)
        publish(snapshot.copy(phase = DexScanPhase.SUCCESS, title = if (partial) "查询完成（部分入口未命中）" else "查询完成", detail = detail))
    }

    @Synchronized fun complete(detail: String) {
        if (snapshot.terminal) return
        val total = snapshot.total.coerceAtLeast(1)
        publish(snapshot.copy(
            phase = DexScanPhase.SUCCESS,
            title = "查询完成",
            detail = detail,
            total = total,
            completed = total - snapshot.skipped,
        ))
    }

    @Synchronized fun finishFromCache(detail: String) {
        if (snapshot.terminal) return
        publish(snapshot.copy(phase = DexScanPhase.CACHE_HIT, title = "已使用已保存的适配表", detail = detail, total = 0, completed = 0, skipped = 0))
    }

    @Synchronized fun skipWithoutPrompt(detail: String) {
        if (snapshot.terminal) return
        publish(snapshot.copy(phase = DexScanPhase.SKIPPED, title = "本进程无需查询", detail = detail, total = 0, completed = 0, skipped = 0))
    }

    @Synchronized fun fail(detail: String) {
        if (!snapshot.terminal) {
            publish(snapshot.copy(phase = DexScanPhase.FAILED, title = "查询未完成", detail = detail))
        }
    }
}
