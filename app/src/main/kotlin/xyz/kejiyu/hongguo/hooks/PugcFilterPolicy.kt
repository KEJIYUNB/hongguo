package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap

internal data class PugcFilterResult(val items: List<*>, val removed: Int, private val positions: List<Int>) {
    fun remapPosition(position: Int): Int {
        if (positions.isEmpty()) return 0
        return positions.indexOfFirst { it >= position.coerceAtLeast(0) }.takeIf { it >= 0 } ?: positions.lastIndex
    }
}

internal object PugcFilterPolicy {
    private val modelTypes = setOf(
        "com.dragon.read.component.shortvideo.data.ugc.SaaSUgcPostData",
        "com.dragon.read.component.shortvideo.data.ugc.SaaSUgcPostDataWrapper",
        "com.dragon.read.component.shortvideo.data.ugc.SaaSSeriesUgcPostDataWrapper",
    )
    private val typeCache = ConcurrentHashMap<Class<*>, Boolean>()
    private val dataCache = ConcurrentHashMap<Class<*>, Optional<Method>>()

    private fun isPugcType(clazz: Class<*>): Boolean = typeCache.getOrPut(clazz) {
        generateSequence(clazz) { it.superclass }.any { it.name in modelTypes }
    }

    fun isPugcModel(model: Any?): Boolean {
        if (model == null) return false
        if (isPugcType(model.javaClass)) return true
        val getter = dataCache.getOrPut(model.javaClass) {
            Optional.ofNullable(runCatching {
                model.javaClass.getMethod("getVideoData").takeIf {
                    it.returnType.name == "com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData"
                }
            }.getOrNull())
        }.orElse(null) ?: return false
        val data = runCatching { getter.invoke(model) }.getOrNull() ?: return false
        return isPugcType(data.javaClass)
    }

    fun filter(items: List<*>, blocked: (Any?) -> Boolean = ::isPugcModel): PugcFilterResult {
        val positions = items.indices.filter { !blocked(items[it]) }
        val removed = items.size - positions.size
        return PugcFilterResult(if (removed == 0) items else positions.mapTo(ArrayList()) { items[it] }, removed, positions)
    }
}

internal class PugcRefillBudget(private val limit: Int = 3) {
    var attempts = 0
        private set
    private var generation = 0L
    private var pending = false

    @Synchronized
    fun reserve(): Long? {
        if (pending || attempts >= limit) return null
        attempts++
        pending = true
        return ++generation
    }

    @Synchronized
    fun begin(token: Long): Boolean {
        if (!pending || token != generation) return false
        pending = false
        return true
    }

    @Synchronized
    fun reset() {
        generation++
        pending = false
        attempts = 0
    }
}
