package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

internal object CommentPromotionContract {
    private const val STATUS = "com.dragon.community.base.sdk.load.KmpCSSLoadStatus"
    private val keys = listOf("header", "title", "schema")

    fun constructor(type: Class<*>): Constructor<*>? = type.declaredConstructors.filter { ctor ->
        val p = ctor.parameterTypes.map { it.name }
        (p.size == 12 || p.size == 14) && p.take(3) == listOf(STATUS, STATUS, "boolean") &&
            !ctor.parameterTypes[3].isPrimitive && !ctor.parameterTypes[4].isPrimitive &&
            (if (p.size == 14) p[5] == "java.util.List" && p[4] == p[6] && p[7] == "long" &&
                p[8] == "boolean" && p[9] == "boolean" && p[11] == "boolean" && p[12] == "boolean"
            else p[5] == "long" && p[6] == "boolean" && p[7] == "boolean" && p[9] == "boolean" && p[10] == "boolean")
    }.singleOrNull()

    fun model(type: Class<*>): Class<*>? = constructor(type)?.parameterTypes?.get(4)

    fun textFields(model: Class<*>): List<Field>? = runCatching {
        val loader = model.classLoader
        val descriptorType = Class.forName("kotlinx.serialization.descriptors.SerialDescriptor", false, loader)
        val decoderType = Class.forName("kotlinx.serialization.encoding.Decoder", false, loader)
        val compositeType = Class.forName("kotlinx.serialization.encoding.CompositeDecoder", false, loader)
        val serializers = model.declaredClasses.filter { type -> type.methods.any {
            it.name == "deserialize" && it.parameterTypes.contentEquals(arrayOf(decoderType))
        } }
        val serializerClass = serializers.singleOrNull() ?: return null
        val serializer = serializerClass.declaredFields.filter {
            Modifier.isStatic(it.modifiers) && it.type == serializerClass
        }.singleOrNull()?.apply { isAccessible = true }?.get(null) ?: return null
        val descriptor = serializerClass.getMethod("getDescriptor").invoke(serializer)
        val serialName = descriptorType.getMethod("getSerialName").invoke(descriptor) as? String ?: return null
        if (!serialName.endsWith(".UgcScrollBarV2")) return null
        val count = descriptorType.getMethod("getElementsCount").invoke(descriptor) as Int
        val getName = descriptorType.getMethod("getElementName", Int::class.javaPrimitiveType)
        val names = (0 until count).map { getName.invoke(descriptor, it) as String }
        if (keys.any { key -> names.count { it == key } != 1 }) return null
        val markers = keys.associateWith { "__kejiyu_comment_promo_${it}_probe__" }
        val composite = Proxy.newProxyInstance(loader, arrayOf(compositeType)) { _, method, args ->
            when (method.name) {
                "decodeSequentially" -> true
                "decodeNullableSerializableElement", "decodeSerializableElement", "decodeStringElement" -> markers[names[args!![1] as Int]]
                "endStructure" -> null
                else -> error("Unsupported promotion decoder step ${method.name}")
            }
        }
        val decoder = Proxy.newProxyInstance(loader, arrayOf(decoderType)) { _, method, _ ->
            if (method.name == "beginStructure") composite else error("Unsupported promotion decoder ${method.name}")
        }
        val deserialize = serializerClass.methods.single { it.name == "deserialize" && it.parameterTypes.contentEquals(arrayOf(decoderType)) }
        val sample = deserialize.invoke(serializer, decoder) ?: return null
        if (!model.isInstance(sample)) return null
        val fields = model.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == String::class.java }
        keys.map { key -> fields.single { it.isAccessible = true; it.get(sample) == markers[key] } }
            .takeIf { it.distinct().size == keys.size }
    }.getOrNull()

    fun isPromotion(header: String?, title: String?): Boolean {
        val label = header?.trim().orEmpty()
        val text = title?.trim().orEmpty()
        return label == "活动" || label == "广告" || label == "福利" || label == "任务" ||
            text.contains("来评论区聊两句") && (text.contains("奖励") || text.contains("解锁")) ||
            text.contains("解锁千元奖励")
    }

    fun filterArguments(ctor: Constructor<*>, fields: List<Field>, args: Array<Any?>, enabled: Boolean): Array<Any?>? {
        if (!enabled || fields.size != keys.size || args.size != ctor.parameterCount) return null
        val indices = if (ctor.parameterCount == 14) listOf(4, 6) else listOf(4)
        var copy: Array<Any?>? = null
        for (index in indices) {
            val value = args[index] ?: continue
            if (!ctor.parameterTypes[index].isInstance(value)) continue
            val blocked = if (ctor.parameterCount == 14 && index == 6) true else runCatching {
                isPromotion(fields[0].get(value) as? String, fields[1].get(value) as? String)
            }.getOrDefault(false)
            if (blocked) {
                if (copy == null) copy = args.copyOf()
                copy[index] = null
            }
        }
        return copy
    }
}
