package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object NativeAccountBridgeProtection {
    private val nativeDepth = object : ThreadLocal<Int>() {
        override fun initialValue(): Int = 0
    }
    @Volatile private var installed = false

    fun overridesAllowed(master: Boolean, enabled: Boolean): Boolean =
        master && enabled && installed && (nativeDepth.get() ?: 0) == 0

    internal fun <T> nativeCall(block: () -> T): T {
        val previous = nativeDepth.get() ?: 0
        nativeDepth.set(previous + 1)
        return try { block() } finally {
            if (previous == 0) nativeDepth.remove() else nativeDepth.set(previous)
        }
    }

    internal fun builder(type: Class<*>): Method? {
        val fields = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }.associate { it.name to it.type }
        if (fields["vipExpiredDate"] != java.lang.Long.TYPE || fields["userId"] != java.lang.Long.TYPE ||
            fields["isLogin"] != String::class.java || fields["isVip"] != String::class.java ||
            fields["vipInfoList"] != List::class.java) return null
        return type.declaredMethods.filter {
            Modifier.isStatic(it.modifiers) && !Modifier.isAbstract(it.modifiers) &&
                it.parameterCount == 0 && it.returnType == type
        }.singleOrNull()
    }

    fun install(module: MainHook, loader: ClassLoader) {
        if (installed) return
        runCatching {
            val type = Class.forName("com.dragon.read.hybrid.bridge.methods.getuserinfo.UserInfoResult", false, loader)
            val entry = builder(type) ?: error("用户信息桥接构造入口结构不唯一或字段契约变化")
            module.hook(entry).setId("nativeHybridAccountInfo")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    nativeCall {
                        LogUtil.incr("nativeHybridAccountInfoPassed")
                        chain.proceed()
                    }
                })
            installed = true
            LogUtil.info("用户信息桥接原生隔离已安装 | entry=${type.name}.${entry.name} | 不替换账号及会员数据")
        }.onFailure {
            installed = false
            LogUtil.error("用户信息桥接原生隔离安装失败，暂停会员状态覆盖以保护账号页加载", it)
        }
    }
}
