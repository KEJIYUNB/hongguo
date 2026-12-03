package kotlinx.serialization.descriptors
interface SerialDescriptor { fun getSerialName(): String = "test"; fun getElementsCount(): Int; fun getElementName(index: Int): String }
