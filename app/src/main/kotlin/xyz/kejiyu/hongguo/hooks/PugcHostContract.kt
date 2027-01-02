package xyz.kejiyu.hongguo.hooks

import java.lang.reflect.Method
import java.lang.reflect.Modifier

internal data class PugcFeedMethods(
    val moreName: String,
    val completeRefreshName: String,
    val syncRequestName: String,
    val requestInfoNames: List<String>,
    val dataSizeName: String,
)

internal object PugcHostContract {
    private val refreshParams = listOf(
        "java.util.List",
        "com.dragon.read.component.shortvideo.data.saas.rpcmodel.SaasClientReqType",
        "int",
        "kotlin.jvm.functions.Function0",
    )

    private fun hasDeclaredMethod(owner: Class<*>, name: String, returnType: Class<*>, vararg paramTypes: Class<*>): Boolean =
        owner.declaredMethods.any {
            !Modifier.isStatic(it.modifiers) &&
                it.name == name &&
                it.returnType == returnType &&
                it.parameterTypes.contentEquals(paramTypes)
        }

    private fun is75232(fragment: Class<*>, agency: Class<*>): Boolean =
        hasDeclaredMethod(agency, "N4", Void.TYPE, java.lang.Boolean.TYPE) &&
            hasDeclaredMethod(agency, "O4", Void.TYPE) &&
            hasDeclaredMethod(agency, "R3", Integer.TYPE) &&
            hasDeclaredMethod(agency, "W3", String::class.java) &&
            hasDeclaredMethod(agency, "d4", String::class.java) &&
            hasDeclaredMethod(agency, "Z3", String::class.java) &&
            !hasDeclaredMethod(agency, "L4", Void.TYPE, java.lang.Boolean.TYPE) &&
            hasDeclaredMethod(fragment, "Yi", Void.TYPE, List::class.java)

    fun feedMethods(fragment: Class<*>, agency: Class<*>, oversea: Boolean): PugcFeedMethods {
        if (oversea) return PugcFeedMethods("eh", "B3", "D3", listOf("T2", "Z2", "V2"), "Q2")
        if (is75232(fragment, agency)) {
            return PugcFeedMethods("Yi", "N4", "O4", listOf("W3", "d4", "Z3"), "R3")
        }
        val is75164 = hasDeclaredMethod(agency, "L4", Void.TYPE, java.lang.Boolean.TYPE) &&
            hasDeclaredMethod(agency, "N4", Void.TYPE) &&
            hasDeclaredMethod(fragment, "Wi", Void.TYPE, List::class.java)
        return if (is75164) {
            PugcFeedMethods("Wi", "L4", "N4", listOf("V3", "b4", "X3"), "R3")
        } else {
            PugcFeedMethods("Vi", "M4", "O4", listOf("V3", "b4", "X3"), "R3")
        }
    }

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
