package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.ParameterizedType
import java.lang.reflect.WildcardType

internal data class MineCardsShape(val type: Class<*>, val rows: Field, val copy: Method,
    val itemType: Class<*>, val functionType: Class<*>, val function: Field, val id: Field, val itemCopy: Method,
    val moreType: Class<*>, val moreTitle: Field, val key: Method)
internal data class MineCardsTarget(val method: Method, val composerIndex: Int, val flagsIndex: Int,
    val entryIndex: Int, val emptyEntry: Constructor<*>, val shape: MineCardsShape)

internal object MineCardsContract {
    private const val TONE = "com.dragon.read.kmp.mine.page.model.MineForegroundTone"
    private const val ID = "com.dragon.read.kmp.mine.config.JgZoneItemId"
    private const val MODIFIER = "androidx.compose.ui.Modifier"
    private fun fields(type: Class<*>): List<Field> = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
    private fun copy(type: Class<*>, first: Class<*>, size: IntRange): Method? = type.declaredMethods.singleOrNull { method ->
        val p = method.parameterTypes
        Modifier.isStatic(method.modifiers) && method.returnType == type && p.size in size && p[0] == type &&
            p[1] == first && p.last() == Int::class.javaPrimitiveType
    }?.apply { isAccessible = true }

    fun target(owner: Class<*>): MineCardsTarget? = runCatching {
        val method = owner.declaredMethods.singleOrNull { member ->
            val p = member.parameterTypes.map { it.name }
            Modifier.isStatic(member.modifiers) && member.returnType == Void.TYPE && p.size in setOf(19, 21) &&
                p[1] == TONE && p.count { it == "kotlinx.coroutines.flow.StateFlow" } == 1 &&
                p[p.size - 5] == MODIFIER && p.takeLast(3) == listOf("int", "int", "int") &&
                member.parameterTypes.count(ComposeUiContract::isState) == 2 &&
                ComposeUiContract.scopeGetter(member.parameterTypes[p.size - 4]) != null
        } ?: return null
        val shape = shape(method.parameterTypes[0]) ?: return null
        val entryIndices = method.parameterTypes.indices.filter { index ->
            val p = method.parameterTypes[index]
            val f = fields(p)
            f.size == 2 && f.all { it.type == Boolean::class.javaPrimitiveType } && p.declaredConstructors.any {
                it.parameterTypes.contentEquals(arrayOf(Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType))
            }
        }
        val entry = entryIndices.singleOrNull() ?: return null
        val constructor = method.parameterTypes[entry].getDeclaredConstructor(Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType).apply { isAccessible = true }
        val composer = method.parameterCount - 4
        MineCardsTarget(method.apply { isAccessible = true }, composer, composer + 1, entry, constructor, shape)
    }.getOrNull()

    fun shape(type: Class<*>): MineCardsShape? = runCatching {
        val stateFields = fields(type)
        if (stateFields.size !in setOf(2, 4)) return null
        val rows = stateFields.singleOrNull { it.type == List::class.java } ?: return null
        val generic = (rows.genericType as? ParameterizedType)?.actualTypeArguments?.singleOrNull() ?: return null
        val node = (if (generic is WildcardType) generic.upperBounds.singleOrNull() else generic) as? Class<*> ?: return null
        if (!node.isInterface) return null
        val key = node.methods.singleOrNull { it.parameterCount == 0 && it.returnType == String::class.java } ?: return null
        val variants = node.declaredClasses.filter { node.isAssignableFrom(it) }
        val functionType = variants.singleOrNull { variant -> fields(variant).any { field ->
            fields(field.type).any { it.type.isEnum && it.type.name == ID }
        } } ?: return null
        val function = fields(functionType).singleOrNull { field -> fields(field.type).any {
            it.type.isEnum && it.type.name == ID
        } } ?: return null
        val itemType = function.type
        val id = fields(itemType).singleOrNull { it.type.isEnum && it.type.name == ID } ?: return null
        val itemCopy = copy(itemType, String::class.java, 6..6) ?: return null
        if (itemCopy.parameterTypes[2] != String::class.java || itemCopy.parameterTypes[3] != Boolean::class.javaPrimitiveType ||
            itemCopy.parameterTypes[4].isPrimitive) return null
        val stateCopy = copy(type, List::class.java, 4..6) ?: return null
        val interior = stateCopy.parameterTypes.drop(2).dropLast(1)
        if (interior.size != stateFields.size - 1 || interior.any { part -> stateFields.none { it.type == part } }) return null
        val more = variants.singleOrNull { variant ->
            val f = fields(variant)
            f.size == 2 && f.all { it.type == String::class.java } && variant.declaredConstructors.any { it.parameterCount == 0 }
        } ?: return null
        val sample = more.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        key.isAccessible = true
        val sampleKey = key.invoke(sample) as? String ?: return null
        if (sampleKey.isBlank()) return null
        val title = fields(more).onEach { it.isAccessible = true }.singleOrNull { it.get(sample) != sampleKey } ?: return null
        listOf(rows, function, id).forEach { it.isAccessible = true }
        MineCardsShape(type, rows, stateCopy, itemType, functionType, function, id, itemCopy, more, title, key)
    }.getOrNull()

    fun titleField(shape: MineCardsShape, item: Any): Field? = runCatching {
        val title = "__kejiyu_mine_card_title__"
        val subtitle = "__kejiyu_mine_card_subtitle__"
        val sample = shape.itemCopy.invoke(null, item, title, subtitle, false, null, -7) ?: return null
        if (!shape.itemType.isInstance(sample) || shape.id.get(sample) != shape.id.get(item)) return null
        fields(shape.itemType).onEach { it.isAccessible = true }.singleOrNull {
            it.type == String::class.java && it.get(sample) == title
        }
    }.getOrNull()

    fun withRows(shape: MineCardsShape, source: Any, rows: List<*>): Any {
        val args = arrayOfNulls<Any?>(shape.copy.parameterCount)
        args[0] = source
        args[1] = rows
        for (index in 2 until args.lastIndex) {
            args[index] = if (shape.copy.parameterTypes[index] == Boolean::class.javaPrimitiveType) false else null
        }
        args[args.lastIndex] = -2
        val result = shape.copy.invoke(null, *args) ?: error("功能区状态复制失败")
        check(shape.rows.get(result) === rows)
        check(fields(shape.type).filter { it != shape.rows }.all { field ->
            field.isAccessible = true
            if (field.type.isPrimitive) field.get(source) == field.get(result) else field.get(source) === field.get(result)
        }) { "功能区状态复制未保留原生字段" }
        return result
    }
}
