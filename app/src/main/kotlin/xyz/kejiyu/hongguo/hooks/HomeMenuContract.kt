package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Constructor
import java.lang.reflect.Modifier

internal class HomeMenuShape(
    private val ctor: Constructor<*>,
    private val args: Array<Any?>,
    val listIndex: Int,
    val bottomIndex: Int,
    val title: String,
) {
    val hasList: Boolean get() = listIndex >= 0

    fun items(): List<Any?> = if (listIndex < 0) emptyList() else args[listIndex] as? List<Any?> ?: emptyList()

    fun replace(items: List<Any?>?, clearBottom: Boolean): Any {
        val copy = args.copyOf()
        if (items != null && listIndex >= 0) copy[listIndex] = items
        if (clearBottom && bottomIndex >= 0) copy[bottomIndex] = null
        return ctor.newInstance(*copy)
    }
}

internal object HomeMenuContract {
    fun isMutableState(type: Class<*>): Boolean =
        ComposeUiContract.isMutableState(type) || type.interfaces.any(ComposeUiContract::isMutableState)

    fun isTitleParams(type: Class<*>): Boolean {
        val fields = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        return fields.size == 3 && fields.count { it.type == String::class.java } == 2 &&
            fields.any { it.type == Boolean::class.javaPrimitiveType || it.type == java.lang.Boolean::class.java }
    }

    fun titleText(value: Any?): String {
        if (value == null || !isTitleParams(value.javaClass)) return ""
        return value.javaClass.declaredFields
            .filterNot { Modifier.isStatic(it.modifiers) }
            .filter { it.type == String::class.java }
            .mapNotNull { field ->
                runCatching { field.isAccessible = true; (field.get(value) as? String)?.trim() }.getOrNull()
            }
            .firstOrNull { it.isNotEmpty() }.orEmpty()
    }

    fun isUserInfo(value: Any): Boolean {
        val fields = value.javaClass.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        return fields.size == 5 && fields.count { it.type == String::class.java } == 4 &&
            fields.count { it.type == Boolean::class.javaPrimitiveType } == 1
    }

    fun shapeOf(value: Any): HomeMenuShape? {
        try {
            val type = value.javaClass
            val fields = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
            if (fields.isEmpty()) return null
            val types = fields.map { it.type }.toTypedArray()
            val ctor = type.declaredConstructors.firstOrNull { it.parameterTypes.contentEquals(types) } ?: return null
            ctor.isAccessible = true
            val args = Array<Any?>(fields.size) { index -> fields[index].apply { isAccessible = true }.get(value) }
            val titleIndex = fields.indexOfFirst { isTitleParams(it.type) }
            val listIndex = fields.indexOfFirst { List::class.java.isAssignableFrom(it.type) }
            var bottomIndex = -1
            if (fields.size >= 5) {
                for (index in fields.indices) {
                    if (index == titleIndex || index == listIndex) continue
                    val arg = args[index] ?: continue
                    if (fields[index].type.isPrimitive || arg is String || arg is Number || arg is Boolean) continue
                    bottomIndex = index
                    break
                }
            }
            val title = if (titleIndex >= 0) titleText(args[titleIndex]) else ""
            return HomeMenuShape(ctor, args, listIndex, bottomIndex, title)
        } catch (_: Throwable) {
            return null
        }
    }

    fun enumName(item: Any): String? = item.javaClass.declaredFields
        .firstOrNull { !Modifier.isStatic(it.modifiers) && it.type.isEnum }
        ?.let { field -> runCatching { field.isAccessible = true; field.get(item)?.toString() }.getOrNull() }

    fun itemTitle(item: Any): String {
        val texts = item.javaClass.declaredFields
            .filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
            .mapNotNull { field ->
                runCatching { field.isAccessible = true; (field.get(item) as? String)?.trim() }.getOrNull()
            }
            .filter { it.isNotEmpty() }
        return texts.firstOrNull { !it.startsWith("res://") && !it.contains("://") }.orEmpty()
    }
}
