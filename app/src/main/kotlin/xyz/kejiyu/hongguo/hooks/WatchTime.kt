package xyz.kejiyu.hongguo.hooks

/**
 * 宿主的官方观看时长在横屏（全屏剧场）播放时被冻结，横屏看剧不计入统计。这里记下这段
 * 真实流逝的时间，在宿主读取「本次播放留存时长」时补回去。
 *
 * 只做加法，不改宿主自己的计数逻辑，因此不会与其清零/回写冲突。
 */
object WatchTime {
    /** 单次采样允许计入的最大跨度；超过视为息屏/进程挂起，不补。 */
    private const val MAX_STEP_MILLIS = 120_000L

    private var accumulated = 0L
    private var landscapeMillis = 0L
    private var lastSample = 0L

    /** 已经通过 [augment] 补出去的累计值，避免同一段横屏时长被补到多条记录上。 */
    private var augmented = 0L

    fun reset() {
        accumulated = 0L
        landscapeMillis = 0L
        lastSample = 0L
        augmented = 0L
    }

    /**
     * 采样一次当前时刻。只累计横屏段：竖屏由宿主自己计时，再补一遍会双计。
     *
     * @param now 单调时钟（建议 SystemClock.elapsedRealtime）
     * @param landscape 当前是否横屏
     * @return 累计横屏播放毫秒数
     */
    @Synchronized
    fun sample(now: Long, landscape: Boolean): Long {
        val last = lastSample
        lastSample = now
        if (last == 0L || !landscape) return accumulated
        val delta = now - last
        if (delta in 1..MAX_STEP_MILLIS) {
            accumulated += delta
            landscapeMillis += delta
        }
        return accumulated
    }

    @Synchronized
    fun accumulated(): Long = accumulated

    @Synchronized
    fun landscapeMillis(): Long = landscapeMillis

    /**
     * 把宿主返回的留存时长加上本地尚未补过的横屏段。
     *
     * `retain == null` 表示这条记录本来就没有宿主留存值（不是当前播放的视频），
     * 此时返回 null，绝不把全局累计值硬塞给无关记录。
     */
    @Synchronized
    fun augment(retain: Long?): Long? {
        if (retain == null) return null
        val delta = accumulated - augmented
        if (delta <= 0L) return retain
        augmented = accumulated
        return retain + delta
    }

    /** 是否还有尚未补出去的横屏时长。 */
    @Synchronized
    fun shouldAugment(): Boolean = accumulated > augmented
}
