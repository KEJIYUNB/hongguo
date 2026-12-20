package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.InvocationHandler
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy

internal object DownloadLimitSchema {
    val keys = listOf("one_day_max_episode_limit", "one_day_max_series_limit", "total_max_series_limit")

    val optionalKeys = listOf("vip_one_day_max_episode_limit", "vip_one_day_max_series_limit")

    fun resolve(type: Class<*>, serializer: Any): List<String>? = runCatching {
        val loader = type.classLoader
        val descriptor = serializer.javaClass.getMethod("getDescriptor").invoke(serializer)
        val descriptorType = Class.forName("kotlinx.serialization.descriptors.SerialDescriptor", false, loader)
        val count = descriptorType.getMethod("getElementsCount").invoke(descriptor) as Int
        if (count != keys.size && count != keys.size + optionalKeys.size) return null
        val getName = descriptorType.getMethod("getElementName", Int::class.javaPrimitiveType)
        val names = (0 until count).map { getName.invoke(descriptor, it) as String }
        if (names.toSet() != (if (count == keys.size) keys else keys + optionalKeys).toSet()) return null
        val compositeType = Class.forName("kotlinx.serialization.encoding.CompositeDecoder", false, loader)
        val decoderType = Class.forName("kotlinx.serialization.encoding.Decoder", false, loader)
        val marks = IntArray(count) { 81_123 + it * 1_108 }
        val composite = Proxy.newProxyInstance(loader, arrayOf(compositeType), InvocationHandler { _, method, args ->
            when (method.name) {
                "decodeSequentially" -> true
                "decodeIntElement" -> marks[args!![1] as Int]
                "decodeNullableSerializableElement" -> null
                "endStructure" -> null
                "toString" -> "DownloadLimitSchemaDecoder"
                else -> error("未支持的序列化步骤 ${method.name}")
            }
        })
        val decoder = Proxy.newProxyInstance(loader, arrayOf(decoderType), InvocationHandler { _, method, _ ->
            when (method.name) {
                "beginStructure" -> composite
                "toString" -> "DownloadLimitSchemaInput"
                else -> error("未支持的反序列化步骤 ${method.name}")
            }
        })
        val deserialize = serializer.javaClass.methods.single { it.name == "deserialize" && it.parameterTypes.contentEquals(arrayOf(decoderType)) }
        val sample = deserialize.invoke(serializer, decoder) ?: return null
        if (!type.isInstance(sample)) return null
        val fields = type.declaredFields.filter { !Modifier.isStatic(it.modifiers) && it.type == Int::class.javaPrimitiveType }
        if (fields.size != keys.size) return null
        keys.map { key ->
            val value = marks[names.indexOf(key)]
            fields.single { it.isAccessible = true; it.getInt(sample) == value }.name
        }.takeIf { it.distinct().size == keys.size }
    }.onFailure { xyz.kejiyu.hongguo.LogUtil.warn("下载字段序列化校验失败 | ${it.javaClass.simpleName}: ${it.message}") }.getOrNull()
}
