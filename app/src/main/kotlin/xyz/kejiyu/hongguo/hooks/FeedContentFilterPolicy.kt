package xyz.kejiyu.hongguo.hooks

import java.util.concurrent.ConcurrentHashMap

internal object FeedContentFilterPolicy {
    const val LIVE_MODEL = "com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleLiveModel"
    val MINI_GAME_MODELS = setOf(
        "com.dragon.read.feed.bookmall.subtab.model.VideoMiniGameModel",
        "com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleMiniGameModel",
    )
    private val liveTypes = ConcurrentHashMap<Class<*>, Boolean>()
    private val miniGameTypes = ConcurrentHashMap<Class<*>, Boolean>()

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

    fun filter(items: List<*>, blockPugc: Boolean, blockLive: Boolean, blockMiniGame: Boolean = false): PugcFilterResult =
        PugcFilterPolicy.filter(items) { model ->
            blockLive && isLiveModel(model) || blockMiniGame && isMiniGameModel(model) || blockPugc && PugcFilterPolicy.isPugcModel(model)
        }
}
