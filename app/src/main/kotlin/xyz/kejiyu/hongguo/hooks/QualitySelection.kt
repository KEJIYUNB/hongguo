package xyz.kejiyu.hongguo.hooks

import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.Optional
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicBoolean
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object QualitySelection {
    private class Selection(val highest: Any?)
    private val selection = ThreadLocal<Selection>()
    private val getters = ConcurrentHashMap<Class<*>, Optional<Method>>()

    private fun active() = Hooks.gMasterOn && Hooks.gMaxQualityOn

    internal fun rank(resolution: Any?): Int {
        val name = (resolution as? Enum<*>)?.name?.lowercase() ?: return Int.MIN_VALUE
        return when (name) {
            "eightk" -> 8000
            "fourk" -> 4000
            "twok" -> 2000
            "extremelyhighplus" -> 1081
            "extremelyhigh" -> 1080
            "superhigh" -> 720
            "h_high" -> 540
            "high" -> 480
            "standard" -> 360
            "l_standard" -> 240
            else -> Int.MIN_VALUE
        }
    }

    internal fun highest(model: Any?): Any? {
        if (model == null) return null
        val getter = getters.getOrPut(model.javaClass) {
            Optional.ofNullable(model.javaClass.methods.singleOrNull {
                it.name == "getSupportResolutions" && it.parameterCount == 0 && it.returnType.isArray &&
                    it.returnType.componentType.name == "com.ss.ttvideoengine.Resolution"
            })
        }.orElse(null) ?: return null
        val values = getter.invoke(model) ?: return null
        var best: Any? = null
        var bestRank = Int.MIN_VALUE
        for (index in 0 until java.lang.reflect.Array.getLength(values)) {
            val value = java.lang.reflect.Array.get(values, index)
            val rank = rank(value)
            if (rank > bestRank) {
                best = value
                bestRank = rank
            }
        }
        return best
    }

    private fun <T> withModel(model: Any?, block: () -> T): T {
        val previous = selection.get()
        val highest = if (active()) runCatching { highest(model) }.getOrNull() else null
        selection.set(Selection(highest))
        return try {
            block()
        } finally {
            if (previous == null) selection.remove() else selection.set(previous)
        }
    }

    fun install(module: MainHook, loader: ClassLoader, controllerName: String, modelNames: List<String>,
        preferenceClass: String, preferenceMethod: String, preferenceMode: String = "static") {
        if (controllerName.isBlank() || modelNames.isEmpty() || preferenceClass.isBlank() || preferenceMethod.isBlank()) {
            LogUtil.warn("默认最高画质未安装：原生画质选择入口不完整，保留原生播放和预加载")
            return
        }
        val handles = ArrayList<XposedInterface.HookHandle>()
        val ready = AtomicBoolean(false)
        try {
            val controller = Class.forName(controllerName, false, loader)
            val preference = Class.forName(preferenceClass, false, loader)
                .getDeclaredMethod(preferenceMethod, String::class.java).apply {
                    require(AdaptiveUiContracts.preference(this, preferenceMode))
                    isAccessible = true
                }
            val models = modelNames.distinct().map { name ->
                controller.declaredMethods.single {
                    it.name == name && !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                        it.parameterTypes.singleOrNull()?.name == "com.ss.ttvideoengine.model.VideoModel"
                }.apply { isAccessible = true }
            }
            handles += module.hook(preference).setId("maxQualityNativePreference")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val native = chain.proceed()
                    val highest = if (ready.get() && active()) selection.get()?.highest else null
                    if (highest != null && highest != native) {
                        Hooks.gLastQualityNoticeResolution = highest.toString()
                        LogUtil.incr("maxQualityNativeSelection")
                        highest
                    } else native
                })
            for ((index, method) in models.withIndex()) {
                handles += module.hook(method).setId("maxQualityModel_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        if (!ready.get()) chain.proceed()
                        else withModel(chain.getArg(0)) { chain.proceed() }
                    })
            }
            ready.set(true)
            LogUtil.info("默认最高画质已安装 | $controllerName | 原生偏好读取=$preferenceClass.$preferenceMethod | 不主动切换或写入画质偏好")
        } catch (error: Throwable) {
            ready.set(false)
            handles.forEach { runCatching { it.unhook() } }
            LogUtil.warn("默认最高画质安装失败，已回退原生播放 | ${error.javaClass.simpleName}: ${error.message}")
        }
    }
}
