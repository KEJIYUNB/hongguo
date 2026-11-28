package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
import java.lang.reflect.Constructor
import java.lang.reflect.Modifier
import java.lang.reflect.Proxy
import java.util.Collections
import java.util.WeakHashMap
import java.lang.ref.WeakReference
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object SettingsRowDiscovery {
    private val text = String::class.java
    private val shape = listOf(text, text, text, text, null, null, Int::class.javaPrimitiveType, text, text, Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
    private fun rowCtor(type: Class<*>, provider: Any): Constructor<*>? = type.declaredConstructors.singleOrNull { c ->
        val p = c.parameterTypes
        p.size == shape.size && !p[5].isInterface && p[5] == provider.javaClass && shape.indices.all { shape[it] == null || shape[it] == p[it] }
    }

    fun install(module: MainHook, loader: ClassLoader) {
        val page = Class.forName("com.dragon.read.kmp.mine.settings.ui.KmpSettingsPageKt", false, loader)
        val method = page.declaredMethods.single { m ->
            val p = m.parameterTypes
            Modifier.isStatic(m.modifiers) && m.returnType == List::class.java && p.size == 2 && !p[0].isInterface && p[1].isInterface &&
                p[1].methods.any { it.parameterCount == 0 && it.returnType == List::class.java } &&
                p[1].methods.any { it.parameterCount == 0 && it.returnType == text }
        }
        LogUtil.info("设置首页自动查询: ${page.name}.${method.name}")
        val pageIds = method.parameterTypes[1].methods.filter {
            it.parameterCount == 0 && it.returnType == text && it.name != "getTitle"
        }
        val hooked = HashSet<Class<*>>()
        val owners = Collections.synchronizedMap(WeakHashMap<Any, WeakReference<Activity>>())
        module.hook(method).setId("settingsOrderedRows").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
            val original = chain.proceed()
            val rows = original as? List<*> ?: return@Hooker original
            val provider = chain.getArg(1) ?: return@Hooker original
            val field = provider.javaClass.declaredFields.singleOrNull { it.type.simpleName == "KmpRootSettingsActivity" && Activity::class.java.isAssignableFrom(it.type) } ?: return@Hooker original
            val activity = field.apply { isAccessible = true }.get(provider) as? Activity ?: return@Hooker original
            if (activity.isDestroyed || activity.isFinishing) return@Hooker original
            try {
                val oversea = activity.packageName == TargetNames.OVERSEA_PACKAGE
                if (oversea && pageIds.none { it.invoke(provider) == "settings_root" }) return@Hooker original
                if (rows.any { owners[it]?.get() === activity }) {
                    Hooks.markRootEntry(activity, true)
                    return@Hooker original
                }
                if (rows.isEmpty()) {
                    Hooks.markRootEntry(activity, false)
                    return@Hooker original
                }
                val ctor = rows.filterNotNull().map { it.javaClass }.distinct().mapNotNull { rowCtor(it, provider) }.single()
                val groupType = ctor.parameterTypes[4]
                val groupCtor = groupType.declaredConstructors.single { it.parameterCount == 2 && it.parameterTypes[1] == text }
                val modelType = groupCtor.parameterTypes[0]
                val itemCtor = modelType.declaredConstructors.single {
                    it.parameterCount == 2 && it.parameterTypes[0] == CharSequence::class.java && !it.parameterTypes[1].isPrimitive
                }
                val argument = itemCtor.parameterTypes[1]
                val signature = arrayOf(View::class.java, modelType, Int::class.javaPrimitiveType)
                val callbackField = if (argument.isInterface) null else modelType.declaredFields.single { f ->
                    !Modifier.isStatic(f.modifiers) && !Modifier.isFinal(f.modifiers) && f.type.isInterface &&
                        f.type.isAssignableFrom(argument) && f.type.methods.any { it.returnType == Void.TYPE && it.parameterTypes.contentEquals(signature) }
                }.apply { isAccessible = true }
                val callback = callbackField?.type ?: argument
                val action = callback.methods.single { it.returnType == Void.TYPE && it.parameterTypes.contentEquals(signature) }
                val rowType = ctor.declaringClass
                if (!oversea) synchronized(hooked) {
                    if (rowType !in hooked) {
                        val dispatch = rowType.declaredMethods.single { !it.isBridge && it.returnType == Void.TYPE && it.parameterCount == 1 && it.parameterTypes[0].enclosingClass == page }
                        module.hook(dispatch).setId("settingsDiscoveredClick_${rowType.name}").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { click ->
                            val owner = owners[click.thisObject]?.get() ?: return@Hooker click.proceed()
                            Hooks.mainHandler.post { if (!owner.isDestroyed && !owner.isFinishing) Hooks.showPanel(owner) }
                            null
                        })
                        hooked.add(rowType)
                    }
                }
                val cb = Proxy.newProxyInstance(loader, arrayOf(callback)) { self, m, args ->
                    when {
                        m == action -> { Hooks.mainHandler.post { if (!activity.isDestroyed && !activity.isFinishing) Hooks.showPanel(activity) }; null }
                        m.name == "hashCode" -> System.identityHashCode(self)
                        m.name == "equals" -> self === args?.firstOrNull()
                        m.name == "toString" -> "ModuleSettings"
                        else -> null
                    }
                }
                val group = "root.legacy.cache"
                val title = "模块设置"
                val model = itemCtor.apply { isAccessible = true }.newInstance(title, if (callbackField == null) cb else null)
                callbackField?.set(model, cb)
                val wrapper = groupCtor.apply { isAccessible = true }.newInstance(model, group)
                val row = ctor.apply { isAccessible = true }.newInstance("kejiyu.module.settings", title, title, null, wrapper, provider, 0, group, null, false, true)
                owners[row] = WeakReference(activity)
                val result = ArrayList<Any?>(rows.size + 1).apply { add(row); addAll(rows) }
                Hooks.markRootEntry(activity, true)
                result
            } catch (e: Exception) {
                Hooks.markRootEntry(activity, false)
                LogUtil.warn("设置行结构不匹配，保留原列表与备用入口: ${e.javaClass.simpleName}")
                original
            }
        })
    }
}
