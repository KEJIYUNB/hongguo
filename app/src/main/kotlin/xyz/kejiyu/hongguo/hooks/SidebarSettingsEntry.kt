package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.LayoutInflater
import android.view.View
import android.view.ViewGroup
import android.os.Bundle
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Constructor
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.ArrayList
import java.util.Collections
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object SidebarSettingsEntry {
    private const val MANAGER = "com.dragon.read.leftslidepage.SidebarDataManager"
    private const val TITLE = "模块设置"
    private val updatingState = object : ThreadLocal<Boolean>() {
        override fun initialValue(): Boolean = false
    }

    private val main = Handler(Looper.getMainLooper())
    private val hookedSetters = Collections.synchronizedSet(mutableSetOf<Method>())
    private val watchedStates = Collections.synchronizedMap(WeakHashMap<Any, WatchedState>())
    private val injectedRows = SidebarSettingsPolicy.identityWeakSet()
    private data class RowShape(
        val dataType: Class<*>,
        val rowsField: Field,
        val headerField: Field,
        val dataConstructor: Constructor<*>,
        val itemType: Class<*>,
        val itemConstructor: Constructor<*>,
        val offlineType: Any,
        val lightIcon: String,
        val darkIcon: String,
    )

    private data class WatchedState(val shape: RowShape, val setter: Method)

    fun install(module: MainHook, loader: ClassLoader) {
        val clickHooks = discoverClickHooks(loader)
        val itemClasses = clickHooks.map { it.second.parameterTypes[0] }.distinct()
        check(itemClasses.isNotEmpty()) { "首页常用功能原生功能项契约未找到" }
        installClickHooks(module, clickHooks, itemClasses)
        installFragmentHooks(module, loader, itemClasses)
        LogUtil.info("首页左侧三条杠菜单常用功能原生模块设置入口自动查询已安装 | rows=${itemClasses.joinToString { it.name }}")
    }

    private fun discoverClickHooks(loader: ClassLoader): List<Pair<Class<*>, Method>> {
        val callbacks = listOf(
            "com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage.VideoFeedTabLeftSlideKmpFragment\$funDepend\$1",
            "com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage.VideoFeedTabLeftSlideFragment\$d",
        )
        val discovered = callbacks.mapNotNull { name ->
            val type = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: return@mapNotNull null
            val methods = type.declaredMethods.filter { method ->
                !Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && method.parameterTypes.size == 2 &&
                    Map::class.java.isAssignableFrom(method.parameterTypes[1]) && itemShape(method.parameterTypes[0])
            }
            methods.singleOrNull()?.let { type to it }
        }
        check(discovered.isNotEmpty()) { "首页侧栏原生功能点击回调结构未找到" }
        return discovered
    }

    private fun installClickHooks(
        module: MainHook,
        discovered: List<Pair<Class<*>, Method>>,
        itemClasses: List<Class<*>>,
    ) {
        discovered.forEachIndexed { index, (owner, method) ->
            method.isAccessible = true
            module.hook(method).setId("sidebarModuleSettingsClick_$index")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    if (!isSettingsEntry(chain.getArg(0), itemClasses)) return@Hooker chain.proceed()
                    val activity = callbackActivity(chain.thisObject)
                    if (activity != null) main.post {
                        if (!activity.isDestroyed && !activity.isFinishing) Hooks.showPanel(activity)
                    }
                    null
                })
            LogUtil.info("首页侧栏原生设置点击自动查询已安装 | callback=${owner.name}.${method.name}")
        }
    }

    private fun installFragmentHooks(module: MainHook, loader: ClassLoader, itemClasses: List<Class<*>>) {
        val fragmentNames = listOf(
            "com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage.VideoFeedTabLeftSlideKmpFragment",
            "com.dragon.read.component.biz.impl.bookmall.videotab.leftslidepage.VideoFeedTabLeftSlideFragment",
        )
        var count = 0
        fragmentNames.forEachIndexed { index, name ->
            val fragment = runCatching { Class.forName(name, false, loader) }.getOrNull() ?: return@forEachIndexed
            val create = fragment.declaredMethods.singleOrNull { method ->
                method.name == "onCreateContent" && View::class.java.isAssignableFrom(method.returnType) &&
                    method.parameterTypes.contentEquals(arrayOf(LayoutInflater::class.java, ViewGroup::class.java, Bundle::class.java))
            } ?: return@forEachIndexed
            module.hook(create).setId("sidebarModuleSettingsFragment_${index}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    if (result is View) attachWhenReady(module, chain.thisObject, result, itemClasses)
                    result
                })
            count++
        }
        check(count > 0) { "首页侧栏菜单页面原生内容入口未找到" }
    }

    private fun attachWhenReady(module: MainHook, fragment: Any, root: View, itemClasses: List<Class<*>>) {
        val page = WeakReference(fragment)
        val content = WeakReference(root)
        val delays = longArrayOf(120L, 480L, 1200L)
        fun attempt(index: Int) {
            val current = page.get() ?: return
            val view = content.get() ?: return
            if (index > 0 && !view.isAttachedToWindow) return
            runCatching { attachStateHook(module, current, itemClasses) }.onFailure { error ->
                if (index < delays.size) main.postDelayed({ attempt(index + 1) }, delays[index])
                else LogUtil.warn("首页侧栏常用功能未命中 | ${error.javaClass.simpleName}: ${error.message}")
            }
        }
        attempt(0)
    }

    private fun itemShape(type: Class<*>): Boolean {
        val fields = type.declaredFields.filterNot { Modifier.isStatic(it.modifiers) }
        return fields.count { it.type == String::class.java } >= 4 &&
            fields.any { field -> field.type.isEnum && field.type.enumConstants?.any { it.toString() == "OFFLINE_CACHE" } == true } &&
            type.declaredConstructors.any { constructor ->
                constructor.parameterTypes.let { it.size == 5 && it[0].isEnum && it.drop(1).all { part -> part == String::class.java } }
            }
    }

    private fun attachStateHook(module: MainHook, fragment: Any, itemClasses: List<Class<*>>) {
        val owners = ArrayList<Any>()
        for (fragmentField in fragment.javaClass.declaredFields) {
            if (Modifier.isStatic(fragmentField.modifiers) || fragmentField.type.isPrimitive) continue
            fragmentField.isAccessible = true
            val value = fragmentField.get(fragment) ?: continue
            if (fragmentField.type.name == MANAGER) {
                for (ownerField in value.javaClass.declaredFields) {
                    if (Modifier.isStatic(ownerField.modifiers) || ownerField.type.isPrimitive ||
                        !isFunctionStateOwner(ownerField.type)) continue
                    ownerField.isAccessible = true
                    ownerField.get(value)?.let(owners::add)
                }
            } else if (isFunctionStateOwner(fragmentField.type)) {
                owners.add(value)
            }
        }
        check(owners.isNotEmpty()) { "未找到含 8 个可写状态的侧栏数据对象" }
        val context = fragmentActivity(fragment) ?: hostContext(fragment.javaClass.classLoader)
            ?: error("侧栏原生图标资源上下文未就绪")
        val states = owners.distinct().flatMap { owner ->
            owner.javaClass.declaredFields.mapNotNull { field ->
                if (Modifier.isStatic(field.modifiers) || !isMutableStateType(field.type)) return@mapNotNull null
                runCatching {
                    field.isAccessible = true
                    val state = field.get(owner) ?: return@runCatching null
                    val data = readStateValue(state) ?: return@runCatching null
                    val shape = discoverShape(data, itemClasses, context)
                    Triple(state, data, shape)
                }.getOrNull()
            }
        }.distinctBy { it.first }
        val (state, data, shape) = states.singleOrNull() ?: error("首页常用功能列表 State 匹配数=${states.size}")
        val setter = findStateSetter(state.javaClass) ?: error("首页常用功能 State setter 未找到")
        watchedStates[state] = WatchedState(shape, setter)
        check(replaceWithAddedRow(state, data, shape, setter)) { "功能列表尚未就绪" }
        synchronized(hookedSetters) {
            if (setter in hookedSetters) return
            module.hook(setter).setId("sidebarFunctionDataNativeEntry_${setter.declaringClass.name.hashCode()}")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val result = chain.proceed()
                    if (updatingState.get() == true) return@Hooker result
                    val watched = watchedStates[chain.thisObject] ?: return@Hooker result
                    val incoming = chain.getArg(0) ?: return@Hooker result
                    runCatching { replaceWithAddedRow(chain.thisObject, incoming, watched.shape, watched.setter) }
                        .onFailure { LogUtil.warn("首页侧栏模块设置行更新失败: ${it.javaClass.simpleName}") }
                    result
                })
            hookedSetters.add(setter)
        }
        LogUtil.info("首页侧栏常用功能列表自动查询命中 | owner=${state.javaClass.name} | data=${data.javaClass.name} | row=${shape.itemType.name}")
    }

    private fun isMutableStateType(type: Class<*>): Boolean =
        ComposeUiContract.isMutableState(type) || type.interfaces.any(ComposeUiContract::isMutableState)

    internal fun isFunctionStateOwnerClass(type: Class<*>): Boolean {
        val stateCount = type.declaredFields.count { field ->
            !Modifier.isStatic(field.modifiers) && isMutableStateType(field.type)
        }
        return SidebarSettingsPolicy.isFunctionStateOwner(type.name, stateCount)
    }

    private fun isFunctionStateOwner(type: Class<*>): Boolean = isFunctionStateOwnerClass(type)

    private fun discoverShape(data: Any, itemClasses: List<Class<*>>, context: Context): RowShape {
        val dataType = data.javaClass
        val matchingItemTypes = itemClasses.filter { candidate ->
            dataType.declaredFields.any { field ->
                if (Modifier.isStatic(field.modifiers) || !List::class.java.isAssignableFrom(field.type)) return@any false
                val declaredTypeMatches = field.genericType.typeName.contains(candidate.name)
                val instanceTypeMatches = runCatching {
                    field.isAccessible = true
                    (field.get(data) as? List<*>)?.any { it != null && candidate.isInstance(it) } == true
                }.getOrDefault(false)
                declaredTypeMatches || instanceTypeMatches
            }
        }
        val itemType = matchingItemTypes.singleOrNull() ?: error("侧栏功能列表行类型自动查询不唯一")
        val rowsFields = dataType.declaredFields.filter { field ->
            if (Modifier.isStatic(field.modifiers) || !List::class.java.isAssignableFrom(field.type)) return@filter false
            field.genericType.typeName.contains(itemType.name) || runCatching {
                field.isAccessible = true
                (field.get(data) as? List<*>)?.any { it != null && itemType.isInstance(it) } == true
            }.getOrDefault(false)
        }
        val rowsField = rowsFields.singleOrNull() ?: error("常用功能原生功能项列表字段结构不唯一")
        rowsField.isAccessible = true
        val headerField = dataType.declaredFields.singleOrNull {
            !Modifier.isStatic(it.modifiers) && it != rowsField && !it.type.isPrimitive
        } ?: error("常用功能区原生标题数据字段不唯一")
        headerField.isAccessible = true
        val dataConstructor = dataType.declaredConstructors.singleOrNull { constructor ->
            constructor.parameterTypes.contentEquals(arrayOf(headerField.type, List::class.java))
        } ?: error("常用功能区原生数据构造器不唯一")
        dataConstructor.isAccessible = true
        val enumType = itemType.declaredFields.first { it.type.isEnum }.type
        val offline = enumType.enumConstants?.singleOrNull { it.toString() == "OFFLINE_CACHE" }
            ?: error("常用功能原生功能项不包含可用功能类型")
        val itemConstructor = itemType.declaredConstructors.singleOrNull { constructor ->
            constructor.parameterTypes.let { it.size == 5 && it[0] == enumType && it.drop(1).all { part -> part == String::class.java } }
        } ?: error("常用功能原生功能项构造器不唯一")
        itemConstructor.isAccessible = true
        return RowShape(
            dataType,
            rowsField,
            headerField,
            dataConstructor,
            itemType,
            itemConstructor,
            offline,
            resourceUri(context, "icon_mine_icon_setting_new_light"),
            resourceUri(context, "icon_mine_icon_setting_new_dark"),
        )
    }

    private fun replaceWithAddedRow(state: Any, data: Any, shape: RowShape, setter: Method): Boolean {
        if (!shape.dataType.isInstance(data)) return false
        val currentRows = shape.rowsField.get(data) as? List<*> ?: return false
        if (currentRows.any { isSettingsEntry(it, listOf(shape.itemType)) }) return true
        val rows = ArrayList<Any?>(currentRows.size + 1)
        rows.addAll(currentRows)
        val entry = shape.itemConstructor.newInstance(shape.offlineType, TITLE, shape.lightIcon, shape.darkIcon, "")
        val offlineRow = currentRows.firstOrNull { row -> row != null && rowType(row) == shape.offlineType }
        if (!SidebarSettingsPolicy.addAfterOfflineRow(rows, entry, offlineRow)) return false
        injectedRows.add(entry)
        val header = shape.headerField.get(data)
        val replacement = shape.dataConstructor.newInstance(header, rows)
        val previous = updatingState.get() == true
        updatingState.set(true)
        try {
            setter.invoke(state, replacement)
        } finally {
            updatingState.set(previous)
        }
        LogUtil.incr("sidebarModuleSettingsNativeInjected")
        return true
    }

    private fun findStateSetter(stateType: Class<*>): Method? {
        val candidates = stateType.methods.filter { method ->
            method.name == "setValue" && !Modifier.isAbstract(method.modifiers) && method.returnType == Void.TYPE &&
                method.parameterTypes.contentEquals(arrayOf(Any::class.java))
        }
        return candidates.singleOrNull()?.apply { isAccessible = true }
    }

    private fun resourceUri(context: Context, name: String): String {
        val id = context.resources.getIdentifier(name, "drawable", context.packageName)
        check(id != 0) { "侧栏原生图标资源缺失: $name" }
        return "res:///$id"
    }

    private fun hostContext(loader: ClassLoader): Context? = runCatching {
        Class.forName("com.dragon.read.base.util.AppUtils", false, loader)
            .getMethod("context").invoke(null) as? Context
    }.getOrNull()

    private fun readStateValue(state: Any): Any? = runCatching {
        state.javaClass.methods.singleOrNull { it.name == "getValue" && it.parameterCount == 0 }?.invoke(state)
    }.getOrNull()

    private fun rowType(item: Any): Any? = runCatching {
        val field = item.javaClass.declaredFields.singleOrNull { !Modifier.isStatic(it.modifiers) && it.type.isEnum }
            ?: return@runCatching null
        field.isAccessible = true
        field.get(item)
    }.getOrNull()

    private fun isSettingsEntry(item: Any?, itemClasses: List<Class<*>>): Boolean =
        SidebarSettingsPolicy.isSettingsEntry(item, itemClasses, injectedRows)

    private fun callbackActivity(callback: Any): Activity? {
        val fragment = runCatching {
            callback.javaClass.declaredFields.singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.type.name.contains("VideoFeedTabLeftSlide")
            }?.apply { isAccessible = true }?.get(callback)
        }.getOrNull() ?: return Hooks.gCurrentActivity?.takeIf { it.packageName == Hooks.gPkg }
        return fragmentActivity(fragment) ?: Hooks.gCurrentActivity?.takeIf { it.packageName == Hooks.gPkg }
    }

    private fun fragmentActivity(fragment: Any): Activity? {
        val context = runCatching {
            val activity = fragment.javaClass.methods.firstOrNull { it.name == "getActivity" && it.parameterCount == 0 }
                ?.invoke(fragment) as? Activity
            activity ?: fragment.javaClass.methods.firstOrNull { it.name == "getContext" && it.parameterCount == 0 }
                ?.invoke(fragment) as? Context
        }.getOrNull()
        var current = context
        repeat(12) {
            when (current) {
                is Activity -> return current
                is ContextWrapper -> current = current.baseContext
                else -> return null
            }
        }
        return null
    }
}
