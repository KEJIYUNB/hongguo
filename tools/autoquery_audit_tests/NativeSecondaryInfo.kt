package seriessdk.com.dragon.read.saas.rpc.model

enum class SecondaryInfoDataType(private val value: Int) {
    CategoryV2(3), Tags(9), Genre(32), PlotTag(40), RecommendReason(1), Actor(21), Topic(28);
    fun getValue(): Int = value
}

class SecondaryInfo(
    @JvmField val content: String?,
    @JvmField val dataType: Any?,
    @JvmField val subSecInfos: List<Any> = emptyList(),
)
