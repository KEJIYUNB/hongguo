package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object SettingsRowDiscovery {
    private val text = String::class.java

    fun install(module: MainHook, loader: ClassLoader) {
        val page = Class.forName("com.dragon.read.kmp.mine.settings.ui.KmpSettingsPageKt", false, loader)
        val method = page.declaredMethods.single { m ->
            val p = m.parameterTypes
            Modifier.isStatic(m.modifiers) && m.returnType == List::class.java && p.size == 2 &&
                !p[0].isInterface && p[1].isInterface &&
                p[1].methods.any { it.parameterCount == 0 && it.returnType == List::class.java } &&
                p[1].methods.any { it.parameterCount == 0 && it.returnType == text }
        }
        LogUtil.info("设置首页自动查询: ${page.name}.${method.name}")
        val owners = Collections.synchronizedMap(WeakHashMap<Any, WeakReference<Activity>>())
        val clickClasses = HashSet<Class<*>>()
        val hooked = HashSet<Class<*>>()
        module.hook(method).setId("settingsOrderedRows").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
            val original = chain.proceed()
            val rows = original as? List<*> ?: return@Hooker original
            val activity = Hooks.gSettingsActivity ?: Hooks.gCurrentActivity
            if (activity == null || !Hooks.isLikelySettingsActivity(activity) || activity.isDestroyed || activity.isFinishing) {
                return@Hooker original
            }
            try {
                if (rows.any { owners[it]?.get() === activity }) {
                    Hooks.markRootEntry(activity, true)
                    return@Hooker original
                }
                if (rows.isEmpty()) {
                    Hooks.markRootEntry(activity, false)
                    return@Hooker original
                }
                val plan = Hooks.findKmpSettingsRowPlan(rows)
                if (plan == null) {
                    Hooks.markRootEntry(activity, false)
                    LogUtil.warn("KMP 设置行结构未识别，保留备用入口 | rows=${rows.size}")
                    return@Hooker original
                }
                val row = Hooks.newKmpModuleRow(plan)
                owners[row] = WeakReference(activity)
                if (clickClasses.add(plan.rowClass)) synchronized(hooked) {
                    if (plan.clickMethod.declaringClass !in hooked) {
                        module.hook(plan.clickMethod).setId("settingsKmpClick").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { click ->
                            val owner = owners[click.thisObject]?.get() ?: return@Hooker click.proceed()
                            Hooks.mainHandler.post { if (!owner.isDestroyed && !owner.isFinishing) Hooks.showPanel(owner) }
                            null
                        })
                        hooked.add(plan.clickMethod.declaringClass)
                    }
                }
                val result = ArrayList<Any?>(rows.size + 1).apply { add(row); addAll(rows) }
                Hooks.markRootEntry(activity, true)
                result
            } catch (e: Exception) {
                Hooks.markRootEntry(activity, false)
                LogUtil.warn("KMP 设置行注入失败，保留备用入口: ${e.javaClass.simpleName}")
                original
            }
        })
    }
}
