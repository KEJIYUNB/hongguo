package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object NetDiag {
    fun install(module: MainHook, loader: ClassLoader) {
        runCatching {
            val clazz = Class.forName("com.dragon.read.util.NetReqUtil", false, loader)
            val method = clazz.declaredMethods.firstOrNull {
                it.name == "doAfterDeserialization" && it.parameterTypes.size == 5
            } ?: return@runCatching
            val analyse = clazz.declaredMethods.firstOrNull {
                it.name == "analyseCode" && it.parameterTypes.size == 3
            }
            analyse?.isAccessible = true
            LogUtil.info("NetDiag 安装 | analyse=" + (analyse != null))
            module.hook(method).setId("netDiagCode")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    try {
                        val code = if (analyse != null) {
                            analyse.invoke(null, chain.getArg(1), chain.getArg(2), chain.getArg(3)) as? Int ?: -1
                        } else -1
                        if (code != 0 && code != -0x7d2) {
                            val url = chain.getArg(0)?.toString().orEmpty().take(300)
                            val data = chain.getArg(3)?.let { value -> value.toString().take(300) }.orEmpty()
                            LogUtil.info("NetDiag code=$code | url=$url | data=$data")
                        }
                    } catch (_: Throwable) {
                    }
                    result
                })
        }.onFailure { LogUtil.warn("NetDiag 失败: " + it.javaClass.simpleName) }
        runCatching {
            val dep = Class.forName("com.dragon.read.base.depend.NsBaseNetworkDependImpl", false, loader)
            val aim = dep.declaredMethods.firstOrNull { it.name == "assertIllegalAccess" && it.parameterTypes.isEmpty() }
                ?: return@runCatching
            module.hook(aim).setId("netDiagIllegal")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    try {
                        val st = Throwable().stackTrace.take(16).joinToString(" <- ") { it.className.substringAfterLast('.') + "." + it.methodName }
                        LogUtil.info("NetDiag assertIllegalAccess | $st")
                    } catch (_: Throwable) {
                    }
                    chain.proceed()
                })
            LogUtil.info("NetDiag assertIllegalAccess 已挂钩")
        }.onFailure { LogUtil.warn("NetDiag assertIllegalAccess 挂钩失败: " + it.javaClass.simpleName) }
    }
}
