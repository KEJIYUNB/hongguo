package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal object PugcHostContract {
    private val refreshParams = listOf(
        "java.util.List",
        "com.dragon.read.component.shortvideo.data.saas.rpcmodel.SaasClientReqType",
        "int",
        "kotlin.jvm.functions.Function0",
    )

    fun refreshMethod(owner: Class<*>): Method {
        val candidates = owner.declaredMethods.filter {
            !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                it.parameterTypes.map { type -> type.name } == refreshParams
        }
        check(candidates.size == 1) {
            "个人视频刷新入口匹配失败 | class=${owner.name} | expected=$refreshParams | candidates=${candidates.map { it.toGenericString() }}"
        }
        return candidates.single().apply { isAccessible = true }
    }

    fun refreshCallback(refresh: Method): Method {
        check(refresh.parameterTypes.map { it.name } == refreshParams) {
            "个人视频刷新入口签名不符 | method=${refresh.toGenericString()}"
        }
        val callbackType = refresh.parameterTypes.last()
        return callbackType.getMethod("invoke").apply {
            check(parameterCount == 0 && returnType != Void.TYPE && !Modifier.isStatic(modifiers)) {
                "个人视频刷新回调签名不符 | method=${toGenericString()}"
            }
            isAccessible = true
        }
    }
}
