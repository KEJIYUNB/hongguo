package xyz.kejiyu.hongguo.hooks

import java.util.concurrent.ConcurrentHashMap

internal object FeedContentFilterPolicy {
    const val LIVE_MODEL = "com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleLiveModel"
    val MINI_GAME_MODELS = setOf(
        "com.dragon.read.feed.bookmall.subtab.model.VideoMiniGameModel",
        "com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleMiniGameModel",
    )
    private val miniGameTypes = ConcurrentHashMap<Class<*>, Boolean>()
    private val liveTypes = ConcurrentHashMap<Class<*>, Boolean>()

    fun isLiveModel(model: Any?): Boolean {
        if (model == null) return false
        return liveTypes.getOrPut(model.javaClass) {
            generateSequence<Class<*>>(model.javaClass) { it.superclass }.any { it.name == LIVE_MODEL }
        }
    }

    fun isMiniGameModel(model: Any?): Boolean {
        if (model == null) return false
        return miniGameTypes.getOrPut(model.javaClass) {
            generateSequence<Class<*>>(model.javaClass) { it.superclass }.any { it.name in MINI_GAME_MODELS }
        }
    }

    fun filter(
        items: List<*>,
        blockPugc: Boolean,
        blockLive: Boolean,
        blockMiniGame: Boolean = false,
        blockedVideoTypes: Set<String> = emptySet(),
        checkTags: Boolean = false,
        blockedTags: Set<String> = emptySet(),
    ): PugcFilterResult {
        val checkLabel = checkTags && blockedTags.isNotEmpty()
        if (!blockPugc && !blockLive && !blockMiniGame && blockedVideoTypes.isEmpty() && !checkLabel) return PugcFilterPolicy.filter(items) { false }
        val diagnostics = FeedFilterDiagnostics
        diagnostics.evaluated.addAndGet(items.size.toLong())
        return PugcFilterPolicy.filter(items) { model ->
            val videoType = FeedVideoTypeRegistry.observe(model)
            val reason = when {
                blockLive && isLiveModel(model) -> FeedFilterDiagnostics.LIVE
                blockMiniGame && isMiniGameModel(model) -> FeedFilterDiagnostics.MINI_GAME
                blockPugc && PugcFilterPolicy.isPugcModel(model) -> FeedFilterDiagnostics.PUGC
                FeedVideoTypePolicy.isBlocked(videoType, blockedVideoTypes) -> FeedFilterDiagnostics.TYPE
                FeedVideoTypePolicy.REAL_PERSON in blockedVideoTypes &&
                    FeedTagRegistry.hasOfficialType(model, videoType, "真人剧") -> FeedFilterDiagnostics.TYPE
                checkTags && FeedTagPolicy.isBlocked(FeedTagRegistry.tagsFor(model), blockedTags) -> FeedFilterDiagnostics.TAG
                else -> null
            }
            if (reason != null) diagnostics.count(reason)
            reason != null
        }
    }
}

data class FeedFilterStats(
    val evaluated: Long = 0,
    val blockedLive: Long = 0,
    val blockedPugc: Long = 0,
    val blockedType: Long = 0,
    val blockedTag: Long = 0,
    val blockedMiniGame: Long = 0,
)

object FeedFilterDiagnostics {
    const val LIVE = 0
    const val PUGC = 1
    const val TYPE = 2
    const val TAG = 3
    const val MINI_GAME = 4
    val evaluated = java.util.concurrent.atomic.AtomicLong()
    private val live = java.util.concurrent.atomic.AtomicLong()
    private val pugc = java.util.concurrent.atomic.AtomicLong()
    private val type = java.util.concurrent.atomic.AtomicLong()
    private val tag = java.util.concurrent.atomic.AtomicLong()
    private val miniGame = java.util.concurrent.atomic.AtomicLong()

    fun count(reason: Int) {
        when (reason) {
            LIVE -> live.incrementAndGet()
            PUGC -> pugc.incrementAndGet()
            MINI_GAME -> miniGame.incrementAndGet()
            TYPE -> type.incrementAndGet()
            TAG -> { tag.incrementAndGet(); FeedTagRegistry.tagBlocks.incrementAndGet() }
        }
    }

    fun snapshot() = FeedFilterStats(evaluated.get(), live.get(), pugc.get(), type.get(), tag.get(), miniGame.get())

    fun reset() {
        evaluated.set(0); live.set(0); pugc.set(0); type.set(0); tag.set(0); miniGame.set(0)
    }
}
