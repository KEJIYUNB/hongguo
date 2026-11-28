package xyz.kejiyu.hongguo.hooks

internal enum class DexScanPhase { IDLE, SCANNING, SUCCESS, FAILED }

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
    val terminal: Boolean get() = phase == DexScanPhase.SUCCESS || phase == DexScanPhase.FAILED
}

internal class DexScanProgress(private val observer: (DexScanSnapshot) -> Unit) {
    @Volatile var snapshot = DexScanSnapshot()
        private set

    private fun publish(next: DexScanSnapshot) {
        snapshot = next
        observer(next)
    }

    @Synchronized fun begin(detail: String) {
        check(snapshot.phase == DexScanPhase.IDLE)
        publish(DexScanSnapshot(DexScanPhase.SCANNING, "准备查询", detail, startedAt = System.nanoTime()))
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

    @Synchronized fun succeed(detail: String) {
        check(snapshot.phase == DexScanPhase.SCANNING && snapshot.total > 0 && snapshot.remaining == 0)
        publish(snapshot.copy(phase = DexScanPhase.SUCCESS, title = "查询完成", detail = detail))
    }

    @Synchronized fun fail(detail: String) {
        if (snapshot.phase == DexScanPhase.SCANNING) {
            publish(snapshot.copy(phase = DexScanPhase.FAILED, title = "查询未完成", detail = detail))
        }
    }
}
