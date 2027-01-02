package xyz.kejiyu.hongguo.hooks

import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

object FeedVideoTypePolicy {
    const val REAL_PERSON = "official:真人剧"
    const val MOTION_COMIC = "1004"
    const val UNREAL_MOTION_COMIC = "1007"
    val DEFAULT_BLOCKED: Set<String> = setOf(MOTION_COMIC, UNREAL_MOTION_COMIC)

    data class TypeInfo(
        val key: String,
        val label: String,
        val rawName: String?,
        val categoryType: String? = null,
        val officialLabel: String? = null,
    )

    private val enumCodes = mapOf(
        "SHORTSERIESPLAY" to 1, "SCENEPLAY" to 2, "EXPERTRECOMMENDBOOK" to 3, "PPTRECOMMENDBOOK" to 4,
        "MOVIE" to 5, "TELEPLAY" to 6, "SHORTPLAY" to 7, "DROPMATERIAL" to 1000,
        "PUGC" to 1001, "UNREALSHORTPLAY" to 1002, "ALBUM" to 1003, "MOTIONCOMIC" to 1004,
        "FAMOUSSCENEVIDEO" to 1005, "UGCPOSTVIDEO" to 1006, "UNREALMOTIONCOMIC" to 1007,
        "COMMERCEVIDEOSLICE" to 1008, "AIRewriteDRAFT".uppercase(Locale.ROOT) to 1009,
        "VIDEO1COLPUSHBOOKVIDEO" to 1010, "FAMOUSSCENETTV" to 1011, "ADREPLACEPLAY" to 1012,
        "NEWYEARVIDEO" to 1013, "PAIDMOVIE" to 1014,
    )
    private val enumNames = mapOf(
        "1" to "ShortSeriesPlay", "2" to "ScenePlay", "3" to "ExpertRecommendBook",
        "4" to "PPTRecommendBook", "5" to "Movie", "6" to "TelePlay", "7" to "ShortPlay",
        "1000" to "DropMaterial", "1001" to "PUGC", "1002" to "UnrealShortPlay",
        "1003" to "Album", "1004" to "MotionComic", "1005" to "FamousSceneVideo",
        "1006" to "UgcPostVideo", "1007" to "UnrealMotionComic", "1008" to "CommerceVideoSlice",
        "1009" to "AIRewriteDraft", "1010" to "Video1ColPushBookVideo", "1011" to "FamousSceneTtv",
        "1012" to "AdReplacePlay", "1013" to "NewYearVideo", "1014" to "PaidMovie",
    )
    private val friendly = mapOf(
        "1" to "短剧连播", "2" to "场景片段", "3" to "达人荐书", "4" to "图文荐书",
        "5" to "电影", "6" to "电视剧", "7" to "短剧", "1000" to "投放素材",
        "1001" to "个人上传视频", "1002" to "动态短剧", "1003" to "合集", "1004" to "漫剧",
        "1005" to "名场面视频", "1006" to "UGC 视频", "1007" to "动态漫剧",
        "1008" to "带货切片", "1009" to "AI 改编草稿", "1010" to "单列推书视频",
        "1011" to "名场面切片", "1012" to "广告替换视频", "1013" to "新年视频", "1014" to "付费电影",
    )

    
    fun info(enumName: String?, numericValue: Int?): TypeInfo? {
        val raw = enumName?.trim()?.takeIf { it.isNotEmpty() }
        val rawTail = raw?.substringAfterLast('.' )?.takeIf { it.isNotEmpty() }
        val mapped = rawTail?.let { enumCodes[it.uppercase(Locale.ROOT)] ?: it.toIntOrNull() }
        val code = numericValue ?: mapped
        val key = code?.toString() ?: rawTail ?: raw ?: return null
        return TypeInfo(key, describe(key, rawTail), rawTail)
    }

    fun knownKeys(): Set<String> = setOf(REAL_PERSON) + friendly.keys

    fun displayLabel(key: String, officialLabels: Collection<String> = emptyList()): String =
        if (key == REAL_PERSON) "真人剧" else friendly[key]
            ?: officialLabels.firstOrNull { it.isNotBlank() }?.trim()?.take(24) ?: "其他类型"

    fun describe(
        key: String,
        rawName: String? = null,
        categoryTypes: Collection<String> = emptyList(),
        officialLabels: Collection<String> = emptyList(),
    ): String {
        val name = friendly[key]
        val raw = rawName?.takeIf { it.isNotEmpty() } ?: enumNames[key]
        val official = officialLabels.firstOrNull { it.isNotBlank() }
        val slug = categoryTypes.firstOrNull { it.isNotBlank() }
        val host = when {
            name != null && raw != null -> "$name（$raw）"
            name != null -> name
            raw != null -> raw
            else -> "视频类型 $key"
        }
        if (official == null && slug == null) return host
        val head = official ?: slug ?: host
        val details = ArrayList<String>(4)
        if (official != null && slug != null) details.add(slug)
        if (name != null && name != head) details.add(name)
        if (raw != null && raw != official && raw != slug) details.add("宿主 $raw")
        details.add("ID $key")
        return "$head（${details.joinToString(" · ")}）"
    }

    private fun canonical(raw: String?): String? {
        val token = raw?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        if (token == REAL_PERSON) return token
        if (token.all(Char::isDigit)) return token.toIntOrNull()?.toString()
        return info(token, null)?.key
    }

    fun normalizeBlocked(values: Collection<String?>): Set<String> =
        values.asSequence().map(::canonical).filterNotNull().distinct().take(64).toCollection(LinkedHashSet())

    fun encode(values: Collection<String?>): String = normalizeBlocked(values).sorted().joinToString("\n")

    fun decode(raw: String?): Set<String> = if (raw.isNullOrBlank()) emptySet() else normalizeBlocked(raw.lines())

    fun isBlocked(key: String?, blocked: Set<String>): Boolean = key != null && key in blocked

    
    fun isMotionComic(enumName: String?, numericValue: Int?): Boolean {
        val key = info(enumName, numericValue)?.key ?: return false
        return key == MOTION_COMIC || key == UNREAL_MOTION_COMIC
    }
}

object FeedVideoTypeRegistry {
    private const val MAX_TYPES = 64
    private const val MAX_LABELS_PER_TYPE = 16
    data class Count(
        val key: String,
        val rawName: String?,
        val count: Long,
        val categoryTypes: List<String> = emptyList(),
        val officialLabels: List<String> = emptyList(),
    )

    private val counts = ConcurrentHashMap<String, AtomicLong>()
    private val names = ConcurrentHashMap<String, String>()
    private val categoryTypes = ConcurrentHashMap<String, MutableSet<String>>()
    private val officialLabels = ConcurrentHashMap<String, MutableSet<String>>()
    val unknown = AtomicLong()

    fun rawName(key: String): String? = names[key]

    fun observe(item: Any?): String? {
        val info = runCatching { FeedTagRegistry.videoType(item) }.getOrNull()
        if (info == null) {
            unknown.incrementAndGet()
            return null
        }
        val counter = counts[info.key] ?: synchronized(counts) {
            counts[info.key] ?: if (counts.size < MAX_TYPES) AtomicLong().also { counts[info.key] = it } else null
        } ?: return info.key
        info.rawName?.let { names.putIfAbsent(info.key, it) }
        info.categoryType?.let { label ->
            val labels = categoryTypes.computeIfAbsent(info.key) { ConcurrentHashMap.newKeySet() }
            synchronized(labels) { if (labels.size < MAX_LABELS_PER_TYPE) labels.add(label) }
        }
        info.officialLabel?.let { label ->
            val labels = officialLabels.computeIfAbsent(info.key) { ConcurrentHashMap.newKeySet() }
            synchronized(labels) { if (labels.size < MAX_LABELS_PER_TYPE) labels.add(label) }
        }
        counter.incrementAndGet()
        return info.key
    }

    fun snapshot(): List<Count> = counts.map { (key, count) ->
        Count(
            key, names[key], count.get(),
            categoryTypes[key]?.sorted().orEmpty(),
            officialLabels[key]?.sorted().orEmpty(),
        )
    }.sortedWith(compareByDescending<Count> { it.count }.thenBy { it.key })

    fun reset() {
        counts.clear()
        names.clear()
        categoryTypes.clear()
        officialLabels.clear()
        unknown.set(0)
    }
}
