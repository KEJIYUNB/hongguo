package com.dragon.read.component.shortvideo.data.saas.video

open class SaasVideoData {
    @JvmField var contentType: Any? = null
    @JvmField var categorySchema: List<Any> = emptyList()
    @JvmField var subTitleList: List<Any> = emptyList()
    @JvmField var secondaryInfoList: List<Any> = emptyList()
    @JvmField var longPressAction: Any? = null
    @JvmField var videoCategoryType: String? = null
    @JvmField var videoDetailData: Any? = null
}
open class SaasVideoDataWrapper(private val data: SaasVideoData?, @JvmField var mDetailModel: Any? = null) {
    fun getVideoData(): SaasVideoData? = data
}
