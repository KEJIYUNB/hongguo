package kotlinx.serialization.encoding
import kotlinx.serialization.descriptors.SerialDescriptor
interface Decoder { fun beginStructure(descriptor: SerialDescriptor): CompositeDecoder }
interface CompositeDecoder { fun decodeSequentially(): Boolean; fun decodeIntElement(descriptor: SerialDescriptor, index: Int): Int; fun endStructure(descriptor: SerialDescriptor); fun decodeNullableSerializableElement(descriptor: SerialDescriptor, index: Int, serializer: Any?, previous: Any?): Any? = null }
