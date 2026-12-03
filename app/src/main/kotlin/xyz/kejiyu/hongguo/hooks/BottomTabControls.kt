package xyz.kejiyu.hongguo.hooks

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object BottomTabControls {
    private const val BAR_CLASS = "com.dragon.read.widget.BottomTabBarLayout"
    private const val TYPE_CLASS = "com.dragon.read.rpc.model.BottomTabBarItemType"
    private class Item(bar: ViewGroup, val tab: BottomTab, var visibility: Int, var alpha: Float) {
        val owner = WeakReference(bar)
    }
    private class Root {
        var signature = ""
        val layout = View.OnLayoutChangeListener { target, _, _, _, _, _, _, _, _ -> schedule(target) }
        val attach = object : View.OnAttachStateChangeListener {
            override fun onViewAttachedToWindow(v: View) { schedule(v) }
            override fun onViewDetachedFromWindow(v: View) { release(v as? ViewGroup ?: return) }
        }
    }
    private data class Snapshot(val views: List<View>, val tabs: List<BottomTab?>)
    private val roots = WeakHashMap<ViewGroup, Root>()
    private val items = WeakHashMap<View, Item>()
    private val pending = WeakHashMap<View, Boolean>()
    private val main = Handler(Looper.getMainLooper())
    private var applying = false
    private var lastTabs: List<BottomTab> = emptyList()

    private fun isBar(view: View): Boolean = generateSequence<Class<*>>(view.javaClass) { it.superclass }
        .any { it.name == BAR_CLASS }

    private fun value(owner: Any, name: String): Any? = runCatching {
        owner.javaClass.getMethod(name).apply { isAccessible = true }.invoke(owner)
    }.getOrNull()

    private fun snapshot(bar: ViewGroup): Snapshot? {
        val buttons = value(bar, "getTabButtonList") as? List<*> ?: return null
        if (buttons.size != bar.childCount) return null
        val contracts = generateSequence<Class<*>>(bar.javaClass) { it.superclass }.flatMap { it.declaredMethods.asSequence() }
            .flatMap { it.parameterTypes.asSequence() }.filter { candidate ->
            candidate.isInterface && candidate.methods.any { it.name == "getView" && it.parameterCount == 0 &&
                View::class.java.isAssignableFrom(it.returnType) }
        }.distinct().toList()
        val views = ArrayList<View>()
        val names = ArrayList<String>()
        val types = ArrayList<String?>()
        for (button in buttons) {
            if (button == null) return null
            val view = value(button, "getView") as? View ?: return null
            if (view.parent !== bar || view in views) return null
            val contract = contracts.singleOrNull { it.isInstance(button) } ?: return null
            val methods = contract.methods.filter { !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 }
            val type = methods.singleOrNull { it.returnType.name == TYPE_CLASS && it.returnType.isEnum }?.let {
                runCatching { it.isAccessible = true; it.invoke(button) as? Enum<*> }.getOrNull()
            }
            val text = methods.singleOrNull { TextView::class.java.isAssignableFrom(it.returnType) }?.let {
                runCatching { it.isAccessible = true; (it.invoke(button) as? TextView)?.text?.toString() }.getOrNull()
            }
            views.add(view)
            names.add(text?.trim().orEmpty())
            types.add(type?.name?.takeUnless { it.contains("Unknown", true) })
        }
        return Snapshot(views, BottomTabPolicy.discover(names, types))
    }

    fun contains(view: View): Boolean = Looper.myLooper() == Looper.getMainLooper() && items.containsKey(view)

    fun blocked(view: View): Boolean {
        val state = items[view] ?: return false
        return BottomTabPolicy.blocked(Hooks.gMasterOn, Hooks.gBottomTabsIndividual, Hooks.gHiddenBottomTabs, state.tab)
    }

    fun visibility(view: View, requested: Int): Int? {
        if (Looper.myLooper() != Looper.getMainLooper()) return null
        val state = items[view] ?: return null
        state.visibility = requested
        schedule(state.owner.get() ?: view)
        return if (blocked(view)) View.GONE else requested
    }

    fun alpha(view: View, requested: Float): Float? {
        if (Looper.myLooper() != Looper.getMainLooper()) return null
        val state = items[view] ?: return null
        state.alpha = requested
        return requested
    }

    private fun restore(view: View) {
        val state = items.remove(view) ?: return
        Hooks.internalViewMutation { view.visibility = state.visibility; view.alpha = state.alpha }
        view.requestLayout()
    }

    private fun update(bar: ViewGroup) {
        if (!Hooks.isMainBottomNavContainer(bar) || !Hooks.isInsideCurrentActivityDecor(bar)) return
        val data = snapshot(bar)
        if (data == null) {
            items.keys.filter { items[it]?.owner?.get() === bar }.forEach(::restore)
            return
        }
        val root = roots.getOrPut(bar) {
            Root().also { bar.addOnLayoutChangeListener(it.layout); bar.addOnAttachStateChangeListener(it.attach) }
        }
        lastTabs = data.tabs.filterNotNull()
        items.keys.filter { items[it]?.owner?.get() === bar && it !in data.views }.forEach(::restore)
        for ((index, child) in data.views.withIndex()) {
            val tab = data.tabs[index]
            if (items[child]?.tab != tab) restore(child)
            if (tab == null) continue
            val state = items.getOrPut(child) { Item(bar, tab, child.visibility, child.alpha) }
            val desired = if (blocked(child)) View.GONE else state.visibility
            if (child.visibility != desired || child.alpha != state.alpha) {
                Hooks.internalViewMutation { child.visibility = desired; child.alpha = state.alpha }
                child.requestLayout()
                bar.requestLayout()
            }
        }
        val signature = data.tabs.joinToString { it?.let { tab -> "${tab.key}=${tab.title}" } ?: "unresolved" }
        if (signature != root.signature) {
            root.signature = signature
            LogUtil.info("底部 Tab 动态发现 | root=${bar.javaClass.name} | tabs=$signature")
        }
    }

    fun apply(view: View) {
        if (applying || Looper.myLooper() != Looper.getMainLooper() || view !is ViewGroup || !isBar(view)) return
        applying = true
        try { update(view) } finally { applying = false }
    }

    private fun release(bar: ViewGroup) {
        pending.remove(bar)
        val root = roots.remove(bar) ?: return
        bar.removeOnLayoutChangeListener(root.layout)
        bar.removeOnAttachStateChangeListener(root.attach)
        items.keys.filter { items[it]?.owner?.get() === bar }.forEach(::restore)
    }

    fun refresh() {
        if (applying || Looper.myLooper() != Looper.getMainLooper()) return
        for (bar in roots.keys.toList()) {
            if (bar.isAttachedToWindow && Hooks.isInsideCurrentActivityDecor(bar)) apply(bar) else release(bar)
        }
    }

    fun choices(): List<BottomTab> {
        refresh()
        val current = roots.keys.filter { it.isAttachedToWindow && Hooks.isInsideCurrentActivityDecor(it) }
        return if (current.isNotEmpty()) current.flatMap { snapshot(it)?.tabs.orEmpty().filterNotNull() }.distinctBy { it.key }
            else lastTabs
    }

    private fun schedule(view: View) {
        if (applying || pending.put(view, true) == true) return
        val owner = WeakReference(view)
        main.post {
            val target = owner.get() ?: return@post
            if (pending.remove(target) == null) return@post
            if (target.isAttachedToWindow && Hooks.isInsideCurrentActivityDecor(target)) apply(target)
        }
    }

    fun install(module: MainHook, loader: ClassLoader) {
        try {
            val type = Class.forName(BAR_CLASS, false, loader)
            val buttonTypes = type.declaredMethods.flatMap { it.parameterTypes.toList() }.filter { candidate ->
                candidate.isInterface && candidate.methods.any { it.name == "getView" && it.parameterCount == 0 &&
                    View::class.java.isAssignableFrom(it.returnType) }
            }.toSet()
            type.declaredMethods.filter { method ->
                !Modifier.isStatic(method.modifiers) && (method.parameterTypes.any { it in buttonTypes } ||
                    method.name in setOf("onMeasure", "onLayout", "setLayoutParams"))
            }.forEachIndexed { index, method ->
                module.hook(method).setId("bottomTabUpdate_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val bar = chain.thisObject as? ViewGroup
                        if (bar != null && method.name == "onMeasure") apply(bar)
                        val result = chain.proceed()
                        if (bar != null && method.name != "onMeasure") apply(bar)
                        result
                    })
            }
            LogUtil.info("底部 Tab 动态列表 Hook 已安装 | class=${type.name}")
        } catch (error: Throwable) {
            LogUtil.warn("底部 Tab 动态列表 Hook 未命中: $error")
        }
    }
}
