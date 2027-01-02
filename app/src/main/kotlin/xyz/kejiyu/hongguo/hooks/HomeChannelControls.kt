package xyz.kejiyu.hongguo.hooks

import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object HomeChannelControls {
    private const val TAB_CLASS = "com.dragon.read.widget.tab.SlidingTabLayout"
    private class Item(root: ViewGroup, val channel: HomeChannel, var visibility: Int, var alpha: Float) {
        val owner = java.lang.ref.WeakReference(root)
    }
    private class Root(view: ViewGroup, var height: Float? = null, var signature: String = "") {
        val owner = java.lang.ref.WeakReference(view)
        var choices: List<HomeChannel> = emptyList()
        var blocked: Set<String> = emptySet()
        var confirmed = false
        var issue = ""
        val layout = View.OnLayoutChangeListener { target, _, _, _, _, _, _, _, _ -> schedule(target) }
    }
    private val roots = WeakHashMap<ViewGroup, Root>()
    private val items = WeakHashMap<View, Item>()
    private val pending = WeakHashMap<View, Boolean>()
    private val main = Handler(Looper.getMainLooper())
    private var applying = false
    private var lastChannels: List<HomeChannel> = emptyList()

    private fun value(owner: Any, name: String): Any? = runCatching {
        owner.javaClass.getMethod(name).apply { isAccessible = true }.invoke(owner)
    }.getOrNull()

    private fun active(): Boolean = HomeChannelPolicy.active(Hooks.gMasterOn, Hooks.gHomeChannelsIndividual)

    fun hasTabs(view: View): Boolean {
        if (generateSequence<Class<*>>(view.javaClass) { it.superclass }.any { it.name == TAB_CLASS }) return true
        if (view !is ViewGroup) return false
        for (index in 0 until view.childCount) {
            val child = view.getChildAt(index)
            if (generateSequence<Class<*>>(child.javaClass) { it.superclass }.any { it.name == TAB_CLASS }) return true
        }
        return false
    }

    fun contains(view: View): Boolean = Looper.myLooper() == Looper.getMainLooper() && items.containsKey(view)

    fun visibility(view: View, requested: Int): Int? {
        if (Looper.myLooper() != Looper.getMainLooper()) return null
        val state = items[view] ?: return null
        state.visibility = requested
        schedule(state.owner.get() ?: view)
        return if (blocked(state)) View.GONE else requested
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

    private fun indicator(root: Root, hidden: Boolean) {
        val view = root.owner.get() ?: return
        val current = value(view, "getIndicatorHeight") as? Float ?: return
        val density = view.resources.displayMetrics.density.coerceAtLeast(0.1f)
        if (!hidden) {
            root.height?.takeIf { current == 0f }?.let { original ->
                runCatching { view.javaClass.getMethod("setIndicatorHeight", java.lang.Float.TYPE).invoke(view, original / density) }
            }
            root.height = null
            return
        }
        if (root.height == null || current != 0f) root.height = current
        if (current != 0f) runCatching { view.javaClass.getMethod("setIndicatorHeight", java.lang.Float.TYPE).invoke(view, 0f) }
    }

    fun apply(header: View) {
        if (applying || Looper.myLooper() != Looper.getMainLooper()) return
        fun walk(view: View, depth: Int) {
            if (depth > 6) return
            if (generateSequence<Class<*>>(view.javaClass) { it.superclass }.any { it.name == TAB_CLASS }) {
                update(view as? ViewGroup ?: return)
                return
            }
            if (view is ViewGroup) for (index in 0 until view.childCount) walk(view.getChildAt(index), depth + 1)
        }
        applying = true
        try { walk(header, 0) } finally { applying = false }
        HomeChannelSource.refresh(header)
    }

    private fun blocked(state: Item): Boolean = active() && state.channel.key in Hooks.gHiddenHomeChannels &&
        state.owner.get()?.let { roots[it]?.blocked?.contains(state.channel.key) } == true

    private fun titles(view: View): List<String>? {
        val getter = value(view, "getTitles") as? List<*>
        val values = getter ?: runCatching {
            view.javaClass.getDeclaredField("o").apply { isAccessible = true }.get(view) as? List<*>
        }.getOrNull() ?: return null
        return values.map { it as? String ?: return null }
    }

    private fun tags(view: View): List<*> {
        return (value(view, "getTagList") as? List<*>) ?: runCatching {
            view.javaClass.getDeclaredField("p").apply { isAccessible = true }.get(view) as? List<*>
        }.getOrNull().orEmpty()
    }

    private fun applyItem(view: View, state: Item) {
        val hidden = blocked(state)
        if (view.visibility != (if (hidden) View.GONE else state.visibility) || view.alpha != state.alpha) {
            Hooks.internalViewMutation { view.visibility = if (hidden) View.GONE else state.visibility; view.alpha = state.alpha }
            view.requestLayout()
            (view.parent as? View)?.requestLayout()
        }
    }

    private fun update(view: ViewGroup) {
        val container = value(view, "getTabContainer") as? ViewGroup ?: return
        val titles = titles(view) ?: return
        val state = roots.getOrPut(view) { Root(view).also { view.addOnLayoutChangeListener(it.layout) } }
        val issue = when {
            titles.isEmpty() -> "list_empty"
            container.childCount != titles.size -> "list_view_mismatch"
            titles.any { it.isBlank() } -> "title_unbound"
            else -> ""
        }
        if (issue.isNotEmpty()) {
            if (state.issue != issue) {
                state.issue = issue
                LogUtil.info("首页频道列表暂未就绪，保留已发现入口 | reason=$issue | cached=${state.choices.size}")
            }
            for (child in items.keys.filter { items[it]?.owner?.get() === view }) {
                if (child.parent !== container) restore(child) else items[child]?.let { item -> applyItem(child, item) }
            }
            indicator(state, false)
            return
        }
        val ids = tags(view)
        val channels = HomeChannelPolicy.discover(titles, ids)
        Hooks.initializeHomeChannelSelection(channels.filterNotNull())
        val plan = HomeChannelPolicy.plan(titles, ids, Hooks.gHiddenHomeChannels, active(),
            value(view, "getCurrentTab") as? Int ?: 0)
        state.blocked = plan.removed.map { it.key }.toSet()
        state.issue = ""
        state.confirmed = true
        state.choices = channels.filterNotNull()
        lastChannels = state.choices
        val children = (0 until container.childCount).map { container.getChildAt(it) }
        val old = items.keys.filter { items[it]?.owner?.get() === view && it !in children }
        old.forEach(::restore)
        for ((index, child) in children.withIndex()) {
            val channel = channels[index]
            if (items[child]?.channel != channel) restore(child)
            if (channel == null || channel.key !in state.blocked) {
                restore(child)
                continue
            }
            val item = items.getOrPut(child) { Item(view, channel, child.visibility, child.alpha) }
            applyItem(child, item)
        }
        val current = value(view, "getCurrentTab") as? Int ?: -1
        val selected = children.getOrNull(current)
        indicator(state, active() && selected?.visibility != View.VISIBLE &&
            channels.getOrNull(current)?.key?.let { it in state.blocked } == true)
        val signature = channels.mapNotNull { it?.let { c -> "${c.key}=${c.title}" } }.joinToString()
        if (state.signature != signature) {
            state.signature = signature
            LogUtil.info("首页频道动态发现 | root=${view.javaClass.name} | channels=$signature")
        }
    }

    private fun homeRoot(view: View): View? {
        var node: View? = view
        repeat(12) {
            val current = node ?: return null
            if (Hooks.isHomeTopTab(current)) return current
            node = current.parent as? View
        }
        return null
    }

    fun choices(): List<HomeChannel> {
        refresh()
        val current = roots.entries.filter { (view, state) ->
            view.isAttachedToWindow && Hooks.isInsideCurrentActivityDecor(view) && homeRoot(view) != null && state.confirmed
        }
        val source = HomeChannelSource.choices()
        return if (source.isNotEmpty()) source else if (current.isNotEmpty()) current.flatMap { it.value.choices }.distinctBy { it.key } else lastChannels
    }

    fun refresh() {
        if (applying || Looper.myLooper() != Looper.getMainLooper()) return
        for (root in roots.keys.toCollection(ArrayList())) {
            val header = homeRoot(root)
            if (root.isAttachedToWindow && Hooks.isInsideCurrentActivityDecor(root) && header != null) {
                Hooks.syncHomeChannelRoot(header)
            } else {
                items.keys.filter { items[it]?.owner?.get() === root }.forEach(::restore)
                roots.remove(root)?.let { state ->
                    root.removeOnLayoutChangeListener(state.layout)
                    indicator(state, false)
                }
            }
        }
    }

    private fun schedule(view: View) {
        if (Looper.myLooper() != Looper.getMainLooper() || applying || pending.put(view, true) != null) return
        val owner = java.lang.ref.WeakReference(view)
        main.post {
            val view = owner.get() ?: return@post
            pending.remove(view)
            if (!view.isAttachedToWindow || !Hooks.isInsideCurrentActivityDecor(view)) return@post
            homeRoot(view)?.let { Hooks.syncHomeChannelRoot(it) }
        }
    }

    fun install(module: MainHook, loader: ClassLoader) {
        HomeChannelSource.install(module, loader)
        runCatching {
            val type = Class.forName(TAB_CLASS, false, loader)
            type.declaredMethods.filter { !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                (it.parameterCount == 0 && it.name in setOf("n", "H") ||
                    it.parameterTypes.any { type -> type == List::class.java } || it.name.startsWith("setCurrentTab")) }.forEachIndexed { index, method ->
                module.hook(method).setId("homeChannelData_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        (chain.thisObject as? View)?.let(::schedule)
                        result
                    })
            }
        }.onFailure { LogUtil.error("动态首页频道监听安装失败", it) }
    }
}
