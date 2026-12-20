package xyz.kejiyu.hongguo.hooks

import android.view.View
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import java.util.concurrent.atomic.AtomicInteger
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object CatalogDiagnostics {
    private val last = WeakHashMap<View, String>()
    private val count = AtomicInteger()

    private fun value(owner: Any?, name: String): Any? {
        if (owner == null) return null
        return generateSequence(owner.javaClass as Class<*>?) { it.superclass }.mapNotNull { type ->
            runCatching { type.getDeclaredField(name).apply { isAccessible = true }.get(owner) }.getOrNull()
        }.firstOrNull()
    }

    private fun identity(controller: Any?): String {
        val data = value(controller, "e")
        return "series=${value(data, "seriesId")} | vid=${value(data, "vid")}"
    }

    private fun state(view: View): String {
        val hidden = Hooks.gUiHiddenTargets[view]
        val saved = Hooks.gSavedViewStates[view]?.visibility
        val ancestors = generateSequence(view.parent as? View) { it.parent as? View }.take(4)
            .joinToString(",") { "${Hooks.viewEntryName(it)}:${it.visibility}/${it.height}" }
        return "view=${view.visibility}/${view.height} | saved=$saved | module=$hidden | ancestors=$ancestors"
    }

    private fun nativeState(view: View): String = runCatching {
        view.javaClass.getMethod("getBottomBarLogInfo").invoke(view)?.toString()
    }.getOrNull().orEmpty().replace('\n', ' ').take(240)

    private fun record(view: View, native: String) {
        if (nativeState(view) != native) return
        val value = "$native | ${state(view)} | player=${Hooks.gPlayerOn} | paused=${Hooks.gVideoPaused}"
        if (last.put(view, value) == value || count.get() >= 120) return
        count.incrementAndGet()
        LogUtil.info("全集入口绑定诊断 | $value")
    }

    fun install(module: MainHook, loader: ClassLoader) {
        runCatching {
            val owner = Class.forName("com.dragon.read.component.shortvideo.impl.bottombar.view.BottomRelateSeriesView", false, loader)
            val cn = Hooks.gPkg == "com.phoenix.read"
            val parameter = if (cn) "y15.b" else "aq4.b"
            val bind = owner.declaredMethods.single { it.name == "d" && !Modifier.isStatic(it.modifiers) &&
                it.returnType == Void.TYPE && it.parameterTypes.map { type -> type.name } == listOf(parameter) }
            module.hook(bind).setId("catalogNativeBindDiagnostic")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    val view = chain.thisObject as? View
                    if (view != null && count.get() < 120) {
                        val native = nativeState(view)
                        view.post { runCatching { record(view, native) } }
                    }
                    result
                })
        }.onFailure { LogUtil.warn("全集入口绑定诊断未安装: ${it.javaClass.simpleName}") }
        if (Hooks.gPkg != "com.phoenix.read") return
        runCatching {
            val owner = Class.forName("com.dragon.read.component.shortvideo.impl.inject.view.w0", false, loader)
            val method = owner.getDeclaredMethod("W0", String::class.java).apply {
                require(!Modifier.isStatic(modifiers) && returnType == Void.TYPE)
            }
            module.hook(method).setId("catalogNativeHideDiagnostic")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val reason = chain.getArg(0) as? String
                    if (reason?.startsWith("hide:") == true && count.get() < 120) {
                        count.incrementAndGet()
                        LogUtil.info("全集入口原生未展示 | reason=$reason | ${identity(chain.thisObject)} | player=${Hooks.gPlayerOn} | paused=${Hooks.gVideoPaused}")
                    }
                    chain.proceed()
                })
        }.onFailure { LogUtil.warn("全集入口原因诊断未安装: ${it.javaClass.simpleName}") }
    }
}
