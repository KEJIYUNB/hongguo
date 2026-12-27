package xyz.kejiyu.hongguo.hooks

/**
 * 观看时长倍率只改「要上报的那一份」。
 *
 * 宿主把 `ReadHistoryData` / `at6.a` 这类记录既用于上报、也可能留着给统计/倍速界面读，
 * 直接改原对象会让别处读到放大值。所以这里复制一份记录、只改副本，宿主的原始对象一个字都不动。
 *
 * 不同宿主版本的记录模型不一样：
 * - 7.3.9.32 使用 `ReadHistoryData.playerAccumulateTotalTime: Long`；
 * - 7.5.1.64 使用 `at6.a.q: String`（播放时长），`n`/`o` 为进度/总时长（String）。
 *
 * 两个模型都支持，且只对确实找到的字段做放大。
 */
object WatchStatBoost {

    /** 观看时长倍率偏好：宿主上报的播放时长按它放大。 */
    const val FACTOR_PREF = "guoplus_watch_factor"
    const val MIN_FACTOR = 1f
    const val MAX_FACTOR = 5f

    /** 非法值（NaN/Inf）按 1 处理，超出范围夹到 1..5。 */
    fun clampFactor(factor: Float): Float =
        if (!factor.isFinite()) MIN_FACTOR else factor.coerceIn(MIN_FACTOR, MAX_FACTOR)

    /** 把宿主算出来的播放时长按倍率放大。 */
    fun scaledPlayTime(millis: Long, factor: Float = MIN_FACTOR): Long {
        val f = clampFactor(factor)
        if (f <= MIN_FACTOR || millis <= 0L) return millis
        return Math.round(millis.toDouble() * f.toDouble())
    }

    /** 旧版宿主记录里承载播放时长的字段名（毫秒）。 */
    const val FIELD = "playerAccumulateTotalTime"

    /** 7.5.1.64 起 RPC 记录里承载播放时长的字段名（字符串毫秒）。 */
    private const val RAW_TIME_FIELD = "q"

    /** 与播放时长一起成比例放大的旧版字段（毫秒 / 进度）。 */
    private val RATIO_FIELDS = listOf("duration", "currentPlayPosition", "videoDuration")

    /** 与播放时长一起成比例放大的 RPC 字符串字段（进度 / 总时长）。 */
    private val RAW_RATIO_FIELDS = listOf("n", "o")

    /**
     * 复制 [item] 并把副本的播放时长按 [factor] 放大；不需要放大（倍率 1、时长非正、
     * 对象不是宿主记录、没有无参构造）时返回 null，调用方直接透传原始数据。
     */
    fun scaleCopy(item: Any?, factor: Float): Any? {
        if (item == null) return null
        val type = item.javaClass
        val longField = findLongField(type, FIELD)
        if (longField != null) return scaleLongCopy(item, longField, factor)
        return scaleRawCopy(item, type, factor)
    }

    /**
     * 逐条复制放大，返回新的列表；一条都没放大时返回 null（调用方保留宿主原列表）。
     * 列表本身也是新对象，替换元素不会影响宿主手里的引用。
     */
    fun scaleAll(items: List<Any?>, factor: Float): List<Any?>? {
        var changed = false
        val out = ArrayList<Any?>(items.size)
        for (item in items) {
            val copy = scaleCopy(item, factor)
            if (copy != null) changed = true
            out.add(copy ?: item)
        }
        return if (changed) out else null
    }

    private fun scaleLongCopy(item: Any, field: java.lang.reflect.Field, factor: Float): Any? {
        val millis = try {
            field.isAccessible = true
            field.getLong(item)
        } catch (_: Throwable) {
            return null
        }
        val scaled = scaledPlayTime(millis, factor)
        if (scaled == millis) return null
        val copy = newInstance(item.javaClass) ?: return null
        if (!copyFields(item, copy, field)) return null
        return try {
            field.setLong(copy, scaled)
            scaleRatioFields(item, copy, factor)
            copy
        } catch (_: Throwable) {
            null
        }
    }

    private fun scaleRawCopy(item: Any, type: Class<*>, factor: Float): Any? {
        val timeField = findStringField(type, RAW_TIME_FIELD) ?: return null
        if (RAW_RATIO_FIELDS.any { findStringField(type, it) == null }) return null
        val millis = readStringLong(timeField, item) ?: return null
        val scaled = scaledPlayTime(millis, factor)
        if (scaled == millis) return null
        val copy = newInstance(type) ?: return null
        if (!copyFields(item, copy, null)) return null
        return try {
            timeField.isAccessible = true
            timeField.set(copy, scaled.toString())
            for (name in RAW_RATIO_FIELDS) {
                val field = findStringField(type, name) ?: continue
                val value = readStringLong(field, item) ?: continue
                field.isAccessible = true
                field.set(copy, scaledPlayTime(value, factor).toString())
            }
            copy
        } catch (_: Throwable) {
            null
        }
    }

    private fun readStringLong(field: java.lang.reflect.Field, item: Any): Long? = try {
        field.isAccessible = true
        (field.get(item) as? String)?.trim()?.toLongOrNull()
    } catch (_: Throwable) {
        null
    }

    /** 把旧版比值相关的字段在副本里同步放大，避免宿主/服务端算出「倍速被改过」。 */
    private fun scaleRatioFields(from: Any, to: Any, factor: Float) {
        for (name in RATIO_FIELDS) {
            var current: Class<*>? = from.javaClass
            while (current != null && current != Any::class.java) {
                val field = current.declaredFields.firstOrNull {
                    it.name == name && (it.type == java.lang.Long.TYPE || it.type == Integer.TYPE)
                }
                if (field != null) {
                    try {
                        field.isAccessible = true
                        if (field.type == java.lang.Long.TYPE) {
                            field.setLong(to, scaledPlayTime(field.getLong(from), factor))
                        } else {
                            val value = field.getInt(from)
                            field.setInt(to, Math.round(value * factor))
                        }
                    } catch (_: Throwable) {
                        // 单项失败就保持副本原值，不影响主字段放大。
                    }
                    break
                }
                current = current.superclass
            }
        }
    }

    private fun findLongField(type: Class<*>, name: String): java.lang.reflect.Field? {
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            current.declaredFields.firstOrNull { it.name == name && it.type == java.lang.Long.TYPE }?.let { return it }
            current = current.superclass
        }
        return null
    }

    private fun findStringField(type: Class<*>, name: String): java.lang.reflect.Field? {
        var current: Class<*>? = type
        while (current != null && current != Any::class.java) {
            current.declaredFields.firstOrNull { it.name == name && it.type == java.lang.String::class.java }?.let { return it }
            current = current.superclass
        }
        return null
    }

    /** 宿主模型都是 RPC 模型，走无参构造最稳；没有就放弃，绝不动原对象。 */
    private fun newInstance(type: Class<*>): Any? = try {
        type.getDeclaredConstructor().also { it.isAccessible = true }.newInstance()
    } catch (_: Throwable) {
        null
    }

    private fun copyFields(from: Any, to: Any, skip: java.lang.reflect.Field?): Boolean {
        var current: Class<*>? = from.javaClass
        while (current != null && current != Any::class.java) {
            for (field in current.declaredFields) {
                if (skip != null && field.name == skip.name && field.declaringClass == skip.declaringClass) continue
                if (java.lang.reflect.Modifier.isStatic(field.modifiers)) continue
                try {
                    field.isAccessible = true
                    field.set(to, field.get(from))
                } catch (_: Throwable) {
                    return false
                }
            }
            current = current.superclass
        }
        return true
    }
}
