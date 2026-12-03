package com.dragon.read.hybrid.bridge.methods.getuserinfo

import xyz.kejiyu.hongguo.hooks.NativeAccountBridgeProtection

class UserInfoResult {
    @JvmField var userId=0L
    @JvmField var vipExpiredDate=0L
    @JvmField var isLogin="0"
    @JvmField var isVip="0"
    @JvmField var vipInfoList:List<String> = emptyList()

    companion object {
        @JvmField var master=true
        @JvmField var enabled=true
        @JvmField var nativeExpiry="1735689600"
        @JvmField var nativeIsVip="0"
        @JvmField var shouldFail=false
        @JvmField var calls=0
        @JvmField var vipGetterOverrides=0

        @JvmStatic fun assemble():UserInfoResult {
            calls++
            if (shouldFail) throw IllegalStateException("native userinfo fixture error")
            val result=UserInfoResult()
            result.userId=42L
            result.isLogin="1"
            val overridden=NativeAccountBridgeProtection.overridesAllowed(master,enabled)
            if(overridden)vipGetterOverrides++
            result.isVip=if(overridden) "1" else nativeIsVip
            val expiry=if(overridden) "2099-12-31 23:59:59" else nativeExpiry
            result.vipExpiredDate=java.lang.Long.parseLong(expiry)
            result.vipInfoList=if(overridden) listOf("overridden") else listOf("original-account-entry")
            return result
        }
    }
}
