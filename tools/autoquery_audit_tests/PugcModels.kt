package com.dragon.read.component.shortvideo.data.saas.video

open class SaasVideoData
open class SaasVideoDataWrapper(private val data: SaasVideoData?) {
    fun getVideoData(): SaasVideoData? = data
}
