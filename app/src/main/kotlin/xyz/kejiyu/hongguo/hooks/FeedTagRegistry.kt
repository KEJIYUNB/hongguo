package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

object FeedTagRegistry {
    private const val MAX_CATEGORY_ID_CHARS = 24
    private const val MAX_ID_LABELS = 8192
    private const val MAX_LABELS_SHOWN_IN_COUNTS = 512
    private const val MAX_LIST_ITEMS = 64
    private val categoryTypes = setOf("CategoryV2", "Tags", "Genre", "PlotTag")
    private val categoryCodes = setOf(3, 9, 32, 40)
    private val lock = Any()
    private val idLabels = object : LinkedHashMap<String, String>(128, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, String>?): Boolean = size > MAX_ID_LABELS
    }
    private val labelCounts = ConcurrentHashMap<String, AtomicLong>()
    private val fieldCache = ConcurrentHashMap<Pair<Class<*>, String>, Optional<Field>>()
    private val metadataCache = ConcurrentHashMap<Class<*>, Meta>()

    
    val tagsLookedUp = AtomicLong()
    val tagsMatched = AtomicLong()
    val tagsUnknown = AtomicLong()
    val tagBlocks = AtomicLong()
    
    val schemaLabelsRead = AtomicLong()
    val selectionLabelsRead = AtomicLong()

    data class ObservedLabel(val label: String, val count: Long)

    fun reset() {
        synchronized(lock) { idLabels.clear() }
        labelCounts.clear()
        tagsLookedUp.set(0)
        tagsMatched.set(0)
        tagsUnknown.set(0)
        tagBlocks.set(0)
        schemaLabelsRead.set(0)
        selectionLabelsRead.set(0)
    }

    fun observedLabels(): List<ObservedLabel> = labelCounts.map { (label, count) -> ObservedLabel(label, count.get()) }
        .sortedWith(compareByDescending<ObservedLabel> { it.count }.thenBy { it.label })

    
    fun tagsFor(item: Any?): Set<String>? {
        tagsLookedUp.incrementAndGet()
        val result = runCatching { readTags(item) }.getOrNull()?.takeIf { it.isNotEmpty() }
        if (result == null) {
            tagsUnknown.incrementAndGet()
            return null
        }
        tagsMatched.incrementAndGet()
        for (label in result) {
            val counter = labelCounts[label]
            if (counter != null) counter.incrementAndGet()
            else if (labelCounts.size < MAX_LABELS_SHOWN_IN_COUNTS) labelCounts.putIfAbsent(label, AtomicLong(1))?.incrementAndGet()
        }
        return result
    }

    private fun readTags(item: Any?): Set<String>? {
        if (item == null) return null
        val data = unwrapVideoData(item) ?: item
        val found = LinkedHashSet<String>()
        readSchema(data, found)
        readSecondaryTags(data, found)
        val owners = if (data === item) listOf(data) else listOf(data, item)
        for (owner in owners) for (nested in metadata(owner.javaClass).detailModels) {
            val detail = readField(owner, nested) ?: continue
            if (!sameSeries(data, detail)) continue
            readSchema(detail, found)
            readSecondaryTags(detail, found)
            val titles = fieldValue(detail, "seriesSubTitleList") as? Iterable<*>
            titles?.take(MAX_LIST_ITEMS)?.filterIsInstance<String>()?.let { found.addAll(FeedTagPolicy.distinctTags(it)) }
        }
        forEachStructuredSelection(data) { selection, extra ->
            val id = cleanId(extra["category_id"]) ?: return@forEachStructuredSelection
            val explicit = text(selection, "selectionText")
            val label = explicit ?: synchronized(lock) { idLabels[id] }
            if (!label.isNullOrEmpty()) {
                found.add(label)
                selectionLabelsRead.incrementAndGet()
                if (explicit != null) rememberIdLabel(id, explicit)
            }
        }
        return FeedTagPolicy.distinctTags(found)
    }

    private fun readSchema(holder: Any, found: MutableSet<String>) {
        val schema = readField(holder, metadata(holder.javaClass).categorySchema) as? Iterable<*> ?: return
        var count = 0
        for (element in schema) {
            if (++count > MAX_LIST_ITEMS) break
            val row = element ?: continue
            val name = text(row, "name") ?: continue
            val id = cleanId(fieldValue(row, "categoryId"))
            if (found.add(name)) schemaLabelsRead.incrementAndGet()
            if (id != null) rememberIdLabel(id, name)
        }
    }

    private fun sameSeries(data: Any, detail: Any): Boolean {
        val series = (fieldValue(data, "seriesId") as? String)?.takeIf { it.isNotBlank() }
            ?: (fieldValue(data, "episodesId") as? String)?.takeIf { it.isNotBlank() }
        val detailSeries = (fieldValue(detail, "episodesId") as? String)?.takeIf { it.isNotBlank() }
        return series == null || detailSeries == null || series == detailSeries
    }

    private fun readSecondaryTags(holder: Any, found: MutableSet<String>) {
        val meta = metadata(holder.javaClass)
        for (member in meta.secondaryLists) {
            val list = readField(holder, member) as? Iterable<*> ?: continue
            var count = 0
            fun read(items: Iterable<*>, depth: Int) {
                if (depth > 2) return
                for (item in items) {
                    if (++count > MAX_LIST_ITEMS) return
                    val info = item ?: continue
                    if (info.javaClass.name != "seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo") continue
                    val kind = fieldValue(info, "dataType")
                    val category = when (kind) {
                        is Enum<*> -> kind.name in categoryTypes || enumNumber(kind) in categoryCodes
                        is Number -> kind.toInt() in categoryCodes
                        else -> false
                    }
                    if (!category) continue
                    text(info, "content")?.let { found.add(it) }
                    val children = fieldValue(info, "subSecInfos") as? Iterable<*>
                    if (children != null) read(children, depth + 1)
                }
            }
            read(list, 0)
        }
    }

    private fun rememberIdLabel(id: String, label: String) {
        synchronized(lock) {
            if (!idLabels.containsKey(id)) idLabels[id] = label
            else idLabels[id] 
        }
    }

    
    private fun forEachStructuredSelection(data: Any, visit: (Any, Map<*, *>) -> Unit) {
        val action = readField(data, metadata(data.javaClass).longPressAction) ?: return
        var count = 0
        fun accept(list: Iterable<*>) {
            for (entry in list) {
                if (++count > MAX_LIST_ITEMS) break
                val selection = entry ?: continue
                val className = selection.javaClass.name
                if (!className.contains("LongPressAction") || !className.contains("Selection")) continue
                val extra = fieldValue(selection, "selectionDislikeReportExtra") as? Map<*, *> ?: continue
                visit(selection, extra)
            }
        }
        val direct = fieldValue(action, "newLongPressActionCardPlaylet") as? Iterable<*>
        if (direct != null) accept(direct)
        val card = fieldValue(action, "longPressActionCard")
        if (card != null) {
            val legacy = fieldValue(card, "selections") as? Iterable<*>
            if (legacy != null) accept(legacy)
        }
    }

    
    fun videoType(item: Any?): FeedVideoTypePolicy.TypeInfo? {
        if (item == null) return null
        return runCatching {
            val data = unwrapVideoData(item) ?: item
            val field = metadata(data.javaClass).contentType ?: return@runCatching null
            val value = readField(data, field)
            val base = when (value) {
                is Enum<*> -> FeedVideoTypePolicy.info(value.name, enumNumber(value))
                is Number -> FeedVideoTypePolicy.info(null, value.toInt())
                is String -> FeedVideoTypePolicy.info(value, value.toIntOrNull())
                else -> null
            } ?: return@runCatching null
            val slug = slug(fieldValue(data, "videoCategoryType"))
            val official = officialTypeLabel(data, base.key)
            base.copy(categoryType = slug, officialLabel = official)
        }.getOrNull()
    }

    fun hasOfficialType(item: Any?, expectedKey: String?, label: String): Boolean {
        if (item == null || expectedKey == null) return false
        return runCatching {
            val data = unwrapVideoData(item) ?: item
            var matched = false
            forEachStructuredSelection(data) { selection, extra ->
                val code = extra["content_category_type"]?.toString()?.trim()?.substringBefore('_')?.toIntOrNull()?.toString()
                if (code == expectedKey && text(selection, "selectionText") == label) matched = true
            }
            matched
        }.getOrDefault(false)
    }

    private fun officialTypeLabel(data: Any, expectedKey: String): String? {
        var label: String? = null
        forEachStructuredSelection(data) { selection, extra ->
            if (label != null) return@forEachStructuredSelection
            val marker = extra["content_category_type"]?.toString()?.trim().orEmpty()
            val code = marker.substringBefore('_', "")
            if (code.isEmpty() || !code.all(Char::isDigit) || code.toIntOrNull()?.toString() != expectedKey) return@forEachStructuredSelection
            label = text(selection, "selectionText")?.takeIf { it.isNotEmpty() }
        }
        return label
    }

    private fun slug(raw: Any?): String? {
        val value = raw as? String ?: return null
        return value.trim().takeIf { it.isNotEmpty() && it.length <= 48 && it.all { ch -> ch.isLetterOrDigit() || ch == '_' || ch == '-' || ch == '.' } }
    }

    private val enumNumberGetters = ConcurrentHashMap<Class<*>, Optional<Method>>()

    private fun enumNumber(value: Enum<*>): Int? {
        val clazz = value.javaClass
        val getter = enumNumberGetters.getOrPut(clazz) {
            Optional.ofNullable(clazz.methods.firstOrNull {
                it.parameterCount == 0 && it.name in setOf("getValue", "getNumber", "getCode") &&
                    (it.returnType == Integer.TYPE || Number::class.java.isAssignableFrom(it.returnType))
            })
        }.orElse(null)
        val numeric = runCatching { getter?.invoke(value) as? Number }.getOrNull()
            ?: runCatching { fieldValue(value, "value") as? Number }.getOrNull()
        return numeric?.toInt()
    }

    fun isMotionComic(item: Any?): Boolean {
        val info = videoType(item) ?: return false
        return info.key == FeedVideoTypePolicy.MOTION_COMIC || info.key == FeedVideoTypePolicy.UNREAL_MOTION_COMIC
    }

    private data class Meta(
        val contentType: Field? = null,
        val categorySchema: Field? = null,
        val detailModels: List<Field> = emptyList(),
        val secondaryLists: List<Field> = emptyList(),
        val longPressAction: Field? = null,
        val getter: Method? = null,
    )

    private fun metadata(clazz: Class<*>): Meta = metadataCache.getOrPut(clazz) {
        val getter = runCatching {
            clazz.methods.firstOrNull {
                it.name == "getVideoData" && it.parameterCount == 0 && !Modifier.isStatic(it.modifiers) &&
                    it.returnType != Void.TYPE && it.returnType != String::class.java && !it.returnType.isPrimitive
            }
        }.getOrNull()
        Meta(
            contentType = field(clazz, "contentType"),
            categorySchema = field(clazz, "categorySchema"),
            detailModels = listOfNotNull(field(clazz, "videoDetailModel"), field(clazz, "videoDetailData"),
                field(clazz, "mDetailModel")).distinct(),
            secondaryLists = listOfNotNull(field(clazz, "subTitleList"), field(clazz, "secondaryInfoList")),
            longPressAction = field(clazz, "longPressAction"),
            getter = getter,
        )
    }

    private fun field(clazz: Class<*>, name: String): Field? = fieldCache.getOrPut(clazz to name) {
        var cursor: Class<*>? = clazz
        var result: Field? = null
        while (cursor != null && result == null) {
            result = try {
                cursor.getDeclaredField(name).takeIf { !Modifier.isStatic(it.modifiers) }?.also { runCatching { it.isAccessible = true } }
            } catch (_: NoSuchFieldException) { null } catch (_: SecurityException) { null }
            cursor = cursor.superclass
        }
        Optional.ofNullable(result)
    }.orElse(null)

    private fun readField(holder: Any, field: Field?): Any? {
        if (field == null) return null
        return runCatching { field.get(holder) }.getOrNull()
    }

    private fun fieldValue(holder: Any, name: String): Any? = readField(holder, field(holder.javaClass, name))

    
    private fun text(holder: Any, name: String): String? = (fieldValue(holder, name) as? String)?.let(FeedTagPolicy::normalizeTag)?.takeIf { it.isNotEmpty() }

    private fun unwrapVideoData(item: Any): Any? {
        val getter = metadata(item.javaClass).getter ?: return null
        return runCatching { getter.invoke(item) }.getOrNull()?.takeIf { it !== item }
    }

    private fun cleanId(raw: Any?): String? = when (raw) {
        is Number -> runCatching { if (raw.toDouble() % 1.0 == 0.0) raw.toLong().toString() else null }.getOrNull()
        is String -> raw.trim()
        else -> null
    }?.takeIf { it.isNotEmpty() && it.length <= MAX_CATEGORY_ID_CHARS && it.all(Char::isDigit) }
}
