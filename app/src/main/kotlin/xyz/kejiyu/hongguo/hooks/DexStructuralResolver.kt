package xyz.kejiyu.hongguo.hooks

import org.luckypray.dexkit.DexKitCacheBridge
import org.luckypray.dexkit.annotations.DexKitExperimentalApi
import org.luckypray.dexkit.query.enums.StringMatchType
import org.luckypray.dexkit.query.matchers.MethodMatcher
import org.luckypray.dexkit.wrap.DexMethod
import xyz.kejiyu.hongguo.LogUtil
import java.lang.reflect.Method

internal data class StructuralSlots(
    val controlsMethod: String? = null,
    val maskMethod: String? = null,
    val stateMethod: String? = null,
    val notes: String = "",
)

@OptIn(DexKitExperimentalApi::class)
internal object DexStructuralResolver {

    private const val PKG = "com.dragon.read"
    private const val MASK_ANCHOR = "changeMaskViewBg"
    private const val VIEW_HOLDER = "com.dragon.read.recyler.AbsRecyclerViewHolder"
    private const val FRAMEWORK_METHOD = "onBind"
    private val BOOLEAN_TYPE: Class<*> = java.lang.Boolean.TYPE
    private val INT_TYPE: Class<*> = java.lang.Integer.TYPE
    private val VOID_TYPE: Class<*> = java.lang.Void.TYPE

    fun resolve(
        bridge: DexKitCacheBridge.RecyclableBridge?,
        classLoader: ClassLoader,
        holderName: String?,
        baseName: String?,
        namespace: String,
    ): StructuralSlots {
        if (holderName.isNullOrBlank()) return StructuralSlots(notes = "holder 名为空")
        val holder = load(classLoader, holderName)
        if (holder == null) return StructuralSlots(notes = "holder 不可加载")
        val notes = ArrayList<String>()

        val controls = pickControls(bridge, classLoader, holder.name, namespace)
        notes += if (controls == null) "controls 未定位" else "controls=$controls"

        val mask = pickMask(bridge, baseName, namespace) ?: pickMask(bridge, holder.name, namespace)
        notes += if (mask == null) "mask 未定位" else "mask=$mask"

        val state = pickState(chainOf(holder, 6))
        notes += if (state == null) "state 未定位" else "state=$state"

        return StructuralSlots(
            controlsMethod = controls,
            maskMethod = mask,
            stateMethod = state,
            notes = notes.joinToString(" | "),
        )
    }

    private fun pickControls(
        bridge: DexKitCacheBridge.RecyclableBridge?,
        classLoader: ClassLoader,
        holderName: String,
        namespace: String,
    ): String? {
        if (bridge == null) return null
        val viewHolder = load(classLoader, VIEW_HOLDER)
        val anchored = runCatching {
            bridge.getMethodsOrEmpty("$namespace:structural:controls:$holderName") {
                searchPackages(PKG)
                matcher {
                    declaredClass(holderName, StringMatchType.Equals, false)
                    returnType(VOID_TYPE)
                    paramTypes(BOOLEAN_TYPE, BOOLEAN_TYPE)
                    addInvoke(MethodMatcher().apply {
                        returnType(BOOLEAN_TYPE)
                        paramCount(3)
                        if (viewHolder != null) addParamType(viewHolder)
                        addParamType(BOOLEAN_TYPE)
                        addParamType(BOOLEAN_TYPE)
                    })
                }
            }
        }.getOrDefault(emptyList())
        uniqueName(anchored, "controls")?.let { return it }

        val plain = runCatching {
            bridge.getMethodsOrEmpty("$namespace:structural:controls:fallback:$holderName") {
                searchPackages(PKG)
                matcher {
                    declaredClass(holderName, StringMatchType.Equals, false)
                    returnType(VOID_TYPE)
                    paramTypes(BOOLEAN_TYPE, BOOLEAN_TYPE)
                }
            }
        }.getOrDefault(emptyList())
        return uniqueName(plain, "controls:fallback")
    }

    private fun pickMask(bridge: DexKitCacheBridge.RecyclableBridge?, ownerName: String?, namespace: String): String? {
        if (bridge == null || ownerName.isNullOrBlank()) return null
        val hits = runCatching {
            bridge.getMethodsOrEmpty("$namespace:structural:mask:$ownerName") {
                searchPackages(PKG)
                matcher {
                    declaredClass(ownerName, StringMatchType.Equals, false)
                    returnType(VOID_TYPE)
                    paramTypes(BOOLEAN_TYPE)
                    usingStrings(listOf(MASK_ANCHOR), StringMatchType.Contains, false)
                }
            }
        }.getOrDefault(emptyList())
        return uniqueName(hits, "mask")
    }

    private fun pickState(chain: List<Class<*>>): String? {
        val holder = chain.firstOrNull() ?: return null
        val candidates = declaredMethods(holder).filter { m ->
            m.returnType == VOID_TYPE &&
                m.parameterCount == 2 &&
                m.parameterTypes[1] == INT_TYPE &&
                !m.parameterTypes[0].isPrimitive &&
                m.name != FRAMEWORK_METHOD
        }
        if (candidates.isEmpty()) return null
        val ranked = candidates.map { m -> m.name to overrideDepth(chain, m) }.filter { it.second > 0 }
        if (ranked.isEmpty()) return null
        val best = ranked.maxOf { it.second }
        val winners = ranked.filter { it.second == best }.map { it.first }.distinct()
        if (winners.size == 1) return winners.first()
        LogUtil.warn("结构解析：state 候选不唯一 $winners")
        return null
    }

    private fun overrideDepth(chain: List<Class<*>>, method: Method): Int {
        var depth = 0
        for (i in 1 until chain.size) {
            val hit = declaredMethods(chain[i]).any {
                it.name == method.name && it.parameterTypes.contentEquals(method.parameterTypes)
            }
            if (hit) depth = i
        }
        return depth
    }

    private fun uniqueName(hits: List<DexMethod>, tag: String): String? {
        val names = hits.map { it.name }.distinct()
        if (names.size == 1) return names.first()
        if (names.size > 1) LogUtil.warn("结构解析：$tag 候选不唯一 $names")
        return null
    }

    private fun chainOf(holder: Class<*>, depth: Int): List<Class<*>> {
        val out = ArrayList<Class<*>>()
        var cur: Class<*>? = holder
        var d = 0
        while (cur != null && d < depth && cur != Any::class.java) {
            out += cur
            cur = runCatching { cur!!.superclass }.getOrNull()
            d++
        }
        return out
    }

    private fun load(classLoader: ClassLoader, name: String?): Class<*>? {
        if (name.isNullOrBlank()) return null
        return runCatching { Class.forName(name, false, classLoader) }.getOrNull()
    }

    private fun declaredMethods(clazz: Class<*>): List<Method> =
        runCatching { clazz.declaredMethods.toList() }.getOrElse {
            LogUtil.warn("结构解析：读取声明方法失败 ${clazz.name}")
            emptyList()
        }
}
