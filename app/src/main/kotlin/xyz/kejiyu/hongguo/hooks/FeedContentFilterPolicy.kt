package xyz.kejiyu.hongguo.hooks

import java.util.concurrent.ConcurrentHashMap

internal object FeedContentFilterPolicy {
    const val LIVE_MODEL = "com.dragon.read.feed.bookmall.subtab.model.VideoTabSingleLiveModel"
    private val liveTypes = ConcurrentHashMap<Class<*>, Boolean>()

    fun isLiveModel(model: Any?): Boolean {
        if (model == null) return false
        return liveTypes.getOrPut(model.javaClass) {
            generateSequence<Class<*>>(model.javaClass) { it.superclass }.any { it.name == LIVE_MODEL }
        }
    }

    fun filter(items: List<*>, blockPugc: Boolean, blockLive: Boolean): PugcFilterResult =
        PugcFilterPolicy.filter(items) { model ->
            blockLive && isLiveModel(model) || blockPugc && PugcFilterPolicy.isPugcModel(model)
        }
}
