package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

internal data class MineSidebarShape(val type: Class<*>, val id: Field, val title: Field, val route: Field)
internal data class MineSidebarTarget(val method: Method, val listIndex: Int, val composerIndex: Int, val flagsIndex: Int,
    val shape: MineSidebarShape)

internal object MineSidebarContract {
    private const val FUNCTION0 = "kotlin.jvm.functions.Function0"
    private const val FUNCTION2 = "kotlin.jvm.functions.Function2"

    fun target(owner: Class<*>): MineSidebarTarget? = runCatching {
        val groups = owner.declaredMethods.filter { method ->
            val parts = method.parameterTypes.map { it.name }
            Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && parts.size in 5..6 &&
                parts.count { it == "java.util.List" } == 1 &&
                parts.count { it == "int" } == 1 && parts.count { it == FUNCTION0 } == 1 &&
                parts.count { it == FUNCTION2 } == 1 &&
                parts.count { it == "androidx.compose.ui.Modifier" } == parts.size - 5 &&
                method.parameterTypes.count { ComposeUiContract.scopeGetter(it) != null } == 1
        }
        val group = groups.singleOrNull() ?: return null
        val composer = group.parameterTypes.single { ComposeUiContract.scopeGetter(it) != null }
        val row = owner.declaredMethods.filter { method ->
            val p = method.parameterTypes.map { it.name }
            Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && p.size == 6 &&
                p[1] == "int" && p[2] == FUNCTION2 && p[3] == FUNCTION0 && method.parameterTypes[4] == composer && p[5] == "int"
        }.singleOrNull() ?: return null
        val shape = shape(row.parameterTypes[0]) ?: return null
        val parts = group.parameterTypes.map { it.name }
        MineSidebarTarget(group.apply { isAccessible = true }, parts.indexOf("java.util.List"),
            group.parameterTypes.indexOf(composer), parts.indexOf("int"), shape)
    }.getOrNull()

    fun shape(model: Class<*>): MineSidebarShape? = runCatching {
        val fields = model.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        if (fields.size != 6 || fields.count { it.type == String::class.java } != 4 ||
            fields.count { it.type == java.lang.Integer::class.java } != 1 ||
            fields.count { it.type == java.lang.Boolean::class.java } != 1) return null
        val loader = model.classLoader
        val descriptorType = Class.forName("kotlinx.serialization.descriptors.SerialDescriptor", false, loader)
        val decoderType = Class.forName("kotlinx.serialization.encoding.Decoder", false, loader)
        val compositeType = Class.forName("kotlinx.serialization.encoding.CompositeDecoder", false, loader)
        val serializerClass = model.declaredClasses.singleOrNull { type -> type.methods.any {
            it.name == "deserialize" && it.parameterTypes.contentEquals(arrayOf(decoderType))
        } } ?: return null
        val serializer = serializerClass.declaredFields.singleOrNull {
            Modifier.isStatic(it.modifiers) && it.type == serializerClass
        }?.apply { isAccessible = true }?.get(null) ?: return null
        val descriptor = serializerClass.getMethod("getDescriptor").invoke(serializer)
        if (descriptorType.getMethod("getSerialName").invoke(descriptor) !=
            "com.dragon.read.kmp.mine.model.SidebarFunctionItemModel") return null
        val count = descriptorType.getMethod("getElementsCount").invoke(descriptor) as Int
        val getName = descriptorType.getMethod("getElementName", Int::class.javaPrimitiveType)
        val names = (0 until count).map { getName.invoke(descriptor, it) as String }
        val expected = setOf("cell_type", "cell_name", "jump_url", "icon", "dark_icon", "red_dot_id")
        if (names.size != expected.size || names.toSet() != expected) return null
        val markers = expected.associateWith { "__kejiyu_sidebar_${it}_probe__" }
        val composite = Proxy.newProxyInstance(loader, arrayOf(compositeType)) { _, method, args ->
            when (method.name) {
                "decodeSequentially" -> true
                "decodeNullableSerializableElement", "decodeSerializableElement", "decodeStringElement" ->
                    when (val key = names[args!![1] as Int]) {
                        "cell_type" -> 197431
                        "red_dot_id" -> false
                        else -> markers[key]
                    }
                "endStructure" -> null
                else -> error("Unsupported sidebar decoder step ${method.name}")
            }
        }
        val decoder = Proxy.newProxyInstance(loader, arrayOf(decoderType)) { _, method, _ ->
            if (method.name == "beginStructure") composite else error("Unsupported sidebar decoder ${method.name}")
        }
        val deserialize = serializerClass.methods.single { it.name == "deserialize" &&
            it.parameterTypes.contentEquals(arrayOf(decoderType)) }
        val sample = deserialize.invoke(serializer, decoder) ?: return null
        if (!model.isInstance(sample)) return null
        fields.forEach { it.isAccessible = true }
        val id = fields.single { it.type == java.lang.Integer::class.java && it.get(sample) == 197431 }
        val title = fields.single { it.type == String::class.java && it.get(sample) == markers["cell_name"] }
        val route = fields.single { it.type == String::class.java && it.get(sample) == markers["jump_url"] }
        MineSidebarShape(model, id, title, route)
    }.getOrNull()
}
