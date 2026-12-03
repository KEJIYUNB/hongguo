package xyz.kejiyu.hongguo.hooks

import com.dragon.read.hybrid.bridge.methods.getuserinfo.UserInfoResult
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.MainHook

class WrongAccountFields {
    @JvmField var userId=0L
    @JvmField var vipExpiredDate="0"
    @JvmField var isLogin="0"
    @JvmField var isVip="0"
    @JvmField var vipInfoList:List<String> = emptyList()
    companion object { @JvmStatic fun build()=WrongAccountFields() }
}
class AmbiguousAccountBuilder {
    @JvmField var userId=0L
    @JvmField var vipExpiredDate=0L
    @JvmField var isLogin="0"
    @JvmField var isVip="0"
    @JvmField var vipInfoList:List<String> = emptyList()
    companion object {
        @JvmStatic fun first()=AmbiguousAccountBuilder()
        @JvmStatic fun second()=AmbiguousAccountBuilder()
    }
}

fun main() {
    var checks=0
    fun verify(value:Boolean,reason:String) { check(value) {reason};checks++ }
    verify(!NativeAccountBridgeProtection.overridesAllowed(true,true),"before native protection installed overrides fail closed")
    verify(runCatching { java.lang.Long.parseLong("2099-12-31 23:59:59") }.exceptionOrNull() is NumberFormatException,
        "old date string reproduces bridge timestamp parsing failure")
    verify(NativeAccountBridgeProtection.builder(WrongAccountFields::class.java)==null,"changed native expiry type rejected")
    verify(NativeAccountBridgeProtection.builder(AmbiguousAccountBuilder::class.java)==null,"ambiguous account builders rejected")
    val entry=checkNotNull(NativeAccountBridgeProtection.builder(UserInfoResult::class.java))
    verify(entry.name=="assemble","builder discovered by native signature, not obfuscated name")
    val unavailable=MainHook()
    val missingLoader=object:ClassLoader(UserInfoResult::class.java.classLoader) {
        override fun loadClass(name:String,resolve:Boolean):Class<*> {
            if(name=="com.dragon.read.hybrid.bridge.methods.getuserinfo.UserInfoResult")throw ClassNotFoundException(name)
            return super.loadClass(name,resolve)
        }
    }
    NativeAccountBridgeProtection.install(unavailable,missingLoader)
    verify(unavailable.methodHandlers.isEmpty(),"missing bridge never installs guessed endpoint")
    verify(!NativeAccountBridgeProtection.overridesAllowed(true,true),"missing protection keeps account overrides suspended")
    val module=MainHook()
    NativeAccountBridgeProtection.install(module,UserInfoResult::class.java.classLoader)
    verify(module.methodHandlers.size==1,"actual installer protects exact bridge method")
    verify(NativeAccountBridgeProtection.overridesAllowed(true,true),"outside userinfo call existing option still follows switches")
    verify(!NativeAccountBridgeProtection.overridesAllowed(false,true),"master switch off")
    verify(!NativeAccountBridgeProtection.overridesAllowed(true,false),"VIP switch off")
    val handler=module.methodHandlers.getValue(entry)
    var originalCalls=0
    fun chain()=object:XposedInterface.Chain {
        override val args=emptyList<Any?>()
        override fun proceed():Any {
            originalCalls++
            return UserInfoResult.assemble()
        }
        override fun proceed(args:Array<Any?>):Any=error("account bridge arguments cannot be changed")
    }
    for(master in listOf(false,true)) for(enabled in listOf(false,true)) {
        UserInfoResult.master=master;UserInfoResult.enabled=enabled
        UserInfoResult.nativeExpiry="1735689600";UserInfoResult.nativeIsVip="0"
        val result=handler.intercept(chain()) as UserInfoResult
        verify(result.vipExpiredDate==1735689600L,"native timestamp survives both switches")
        verify(result.isVip=="0"&&result.isLogin=="1"&&result.userId==42L,"native identity and membership not replaced")
        verify(result.vipInfoList==listOf("original-account-entry"),"native account list preserved")
    }
    verify(originalCalls==4&&UserInfoResult.calls==4,"one original bridge execution per call")
    verify(UserInfoResult.vipGetterOverrides==0,"all nested VIP getter overrides suppressed")
    UserInfoResult.master=true;UserInfoResult.enabled=true;UserInfoResult.nativeIsVip="1"
    UserInfoResult.nativeExpiry="1893456000000"
    val actualVip=handler.intercept(chain()) as UserInfoResult
    verify(actualVip.isVip=="1"&&actualVip.vipExpiredDate==1893456000000L,"actual native membership and timestamp units unchanged")
    NativeAccountBridgeProtection.nativeCall {
        verify(!NativeAccountBridgeProtection.overridesAllowed(true,true),"outer native scope")
        NativeAccountBridgeProtection.nativeCall {
            verify(!NativeAccountBridgeProtection.overridesAllowed(true,true),"nested native scope")
        }
        verify(!NativeAccountBridgeProtection.overridesAllowed(true,true),"nested exit does not release outer protection")
    }
    verify(NativeAccountBridgeProtection.overridesAllowed(true,true),"scope restores after success")
    UserInfoResult.shouldFail=true
    val exception=runCatching {handler.intercept(chain())}.exceptionOrNull()
    verify(exception is IllegalStateException&&exception.message=="native userinfo fixture error","original exception preserved")
    verify(NativeAccountBridgeProtection.overridesAllowed(true,true),"scope restores after native exception")
    UserInfoResult.shouldFail=false
    NativeAccountBridgeProtection.nativeCall {
        val other=java.util.concurrent.atomic.AtomicBoolean(false)
        val worker=Thread {other.set(NativeAccountBridgeProtection.overridesAllowed(true,true))}
        worker.start();worker.join()
        verify(other.get(),"native pass-through is thread local, not global feature toggle")
        verify(!NativeAccountBridgeProtection.overridesAllowed(true,true),"other thread cannot release native scope")
    }
    val before=module.methodHandlers.size
    NativeAccountBridgeProtection.install(module,UserInfoResult::class.java.classLoader)
    verify(module.methodHandlers.size==before,"repeat install does not duplicate hook")
    println("ALL $checks NATIVE ACCOUNT BRIDGE/VIP ISOLATION TESTS PASSED")
}
