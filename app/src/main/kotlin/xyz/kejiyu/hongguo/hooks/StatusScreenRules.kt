package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.Window
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object StatusScreenRules {
    private const val MAIN = "com.dragon.read.pages.main.MainFragmentActivity"
    private const val TAB = "com.dragon.read.rpc.model.BottomTabBarItemType"
    private val main = Handler(Looper.getMainLooper())
    private var cachedOwner = WeakReference<Activity>(null)
    private var cachedTab = ""
    private var cached: List<StatusScreen> = emptyList()
    private var dirty = true
    private var queued = false
    private val watched = WeakHashMap<View, Boolean>()
    private val layout = View.OnLayoutChangeListener { _, l, t, r, b, ol, ot, or, ob ->
        if (l != ol || t != ot || r != or || b != ob) changed()
    }

    private fun watch(view: View) {
        if (watched.put(view, true) == null) view.addOnLayoutChangeListener(layout)
    }

    private fun unwatch(view: View) {
        if (watched.remove(view) != null) view.removeOnLayoutChangeListener(layout)
    }

    fun stopWatching() {
        for (view in watched.keys.toList()) unwatch(view)
        changed()
    }
    private val refresh = Runnable {
        queued = false
        val activity = Hooks.gCurrentActivity ?: return@Runnable
        if (!activity.isFinishing && !activity.isDestroyed) Hooks.applyStatusBarPolicy(activity)
    }

    private fun supported(): Boolean = Hooks.gPkg == "com.phoenix.read" &&
        (Hooks.gTargetVersionCode == CnHost.CODE || Hooks.gTargetVersionCode == 63599L) ||
        Hooks.gPkg == "com.phoenix.read.oversea.gp" && Hooks.gTargetVersionCode == 74332L

    private fun value(target: Any, name: String): Any? = runCatching {
        target.javaClass.getMethod(name).apply { isAccessible = true }.invoke(target)
    }.getOrNull()

    private fun currentTab(activity: Activity): String {
        if (activity.javaClass.name != MAIN || !supported()) return ""
        val field = when {
            Hooks.gPkg != "com.phoenix.read" -> "c"
            Hooks.gTargetVersionCode == 63599L -> "b"
            else -> "d"
        }
        return runCatching {
            val target = activity.javaClass.getDeclaredField(field).apply { isAccessible = true }
            if (target.type.name != TAB) "" else (target.get(activity) as? Enum<*>)?.name.orEmpty()
        }.getOrDefault("")
    }

    private fun prune(activity: Activity) {
        for (view in watched.keys.toList()) if (view.rootView !== activity.window.decorView || !view.isAttachedToWindow) unwatch(view)
    }

    fun changed() {
        dirty = true
        if (!Hooks.gMasterOn || !Hooks.gStatusOn || queued) return
        queued = true
        main.post(refresh)
    }

    private fun visible(fragment: Any, activity: Activity): Boolean {
        if (value(fragment, "isHidden") == true || value(fragment, "getUserVisibleHint") == false ||
            value(fragment, "isAdded") == false || value(fragment, "isPageVisible") == false) return false
        val view = value(fragment, "getView") as? View ?: return false
        if (StatusScreenPolicy.enabled) watch(view)
        if (!view.isShown || !view.isAttachedToWindow || view.rootView !== activity.window.decorView || view.width <= 0 || view.height <= 0) return false
        val rect = Rect()
        return view.getGlobalVisibleRect(rect) && rect.width().toLong() * rect.height() * 2L > view.width.toLong() * view.height
    }

    fun current(activity: Activity): List<StatusScreen> {
        if (!supported() || Looper.myLooper() != Looper.getMainLooper()) return emptyList()
        val tab = currentTab(activity)
        if (!dirty && cachedOwner.get() === activity && cachedTab == tab) return cached
        prune(activity)
        val result = ArrayList<StatusScreen>()
        val name = activity.javaClass.name
        result.add(StatusScreen("activity:$name", if (name == MAIN) "整个主界面（全部底部入口）" else activity.title?.toString()?.takeIf { it.isNotBlank() } ?: name.substringAfterLast('.')))
        if (tab.isNotEmpty()) result.add(StatusScreen("tab:$tab", StatusScreenPolicy.presets.firstOrNull { it.key == "tab:$tab" }?.title ?: tab))
        if (name.startsWith("com.dragon.read.component.biz.impl.mine.settings.")) result.add(StatusScreen("page:settings", "设置（含设置子页）"))
        var count = 0
        fun visit(fragment: Any, depth: Int) {
            if (depth > 6 || ++count > 48 || !visible(fragment, activity)) return
            val type = fragment.javaClass.name
            val label = (value(fragment, "getTitle") as? String)?.takeIf { it.isNotBlank() } ?: type.substringAfterLast('.')
            result.add(StatusScreen("fragment:$type", label.take(100)))
            val manager = value(fragment, "getChildFragmentManager") ?: return
            val children = value(manager, "getFragments") as? List<*> ?: return
            for (child in children.filterNotNull()) visit(child, depth + 1)
        }
        val selected = if (name == MAIN) runCatching {
            activity.javaClass.methods.single { it.name == when {
                Hooks.gPkg != "com.phoenix.read" -> "G1"
                Hooks.gTargetVersionCode == 63599L -> "K"
                else -> "S1"
            } && it.parameterCount == 0 && it.returnType.name == "com.dragon.read.base.AbsFragment" }.invoke(activity)
        }.getOrNull() else null
        if (selected != null) visit(selected, 0) else {
            val manager = value(activity, "getSupportFragmentManager")
            val fragments = manager?.let { value(it, "getFragments") as? List<*> }.orEmpty()
            for (fragment in fragments.filterNotNull()) visit(fragment, 0)
        }
        cached = result.distinctBy { it.key }
        cachedOwner = WeakReference(activity)
        cachedTab = tab
        dirty = false
        if (StatusScreenPolicy.enabled) StatusScreenPolicy.remember(Hooks.gPrefs, cached)
        return cached
    }

    fun keepVisible(activity: Activity?): Boolean {
        if (activity == null || activity !== Hooks.gCurrentActivity || !StatusScreenPolicy.enabled ||
            !Hooks.gMasterOn || !Hooks.gStatusOn || activity.isFinishing || activity.isDestroyed) return false
        return StatusScreenPolicy.matches(Hooks.gMasterOn, Hooks.gStatusOn, current(activity).map { it.key }.toSet(), Hooks.isWindowedMode(activity))
    }

    fun owner(args: List<Any?>): Activity? {
        val activity = Hooks.gCurrentActivity ?: return null
        return if (args.any { it === activity || it is Window && it === activity.window }) activity else null
    }

    fun install(module: MainHook, loader: ClassLoader) {
        if (!supported()) return
        val contracts = listOf("com.dragon.read.base.AbsFragment" to setOf("dispatchVisibilityInternal", "onDestroyView", "onViewCreated", "onVisible", "onInvisible"),
            "androidx.fragment.app.Fragment" to setOf("onResume", "onHiddenChanged", "setUserVisibleHint"))
        for ((name, methods) in contracts) runCatching {
            val type = Class.forName(name, false, loader)
            for (method in type.declaredMethods.filter { it.name in methods && !Modifier.isStatic(it.modifiers) }) {
                module.hook(method).setId("statusScreen_${name}_${method.name}_${method.parameterCount}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val view = value(chain.thisObject, "getView") as? View
                        if (method.name == "onDestroyView" && view != null) unwatch(view)
                        val result = chain.proceed()
                        if (StatusScreenPolicy.enabled && method.name == "onViewCreated")
                            (chain.args.firstOrNull() as? View)?.let(::watch)
                        changed()
                        result
                    })
            }
        }.onFailure { LogUtil.warn("状态栏界面事件未安装 | $name: $it") }
        runCatching {
            val type = Class.forName(MAIN, false, loader)
            val shapes = setOf(
                listOf(TAB, TAB, "java.lang.String"),
                listOf(TAB, "boolean", "boolean", "java.lang.String", "boolean", "boolean"),
            )
            for (method in type.declaredMethods.filter { it.parameterTypes.map { p -> p.name } in shapes }) {
                module.hook(method).setId("statusScreenMain_${method.name}")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain -> val result = chain.proceed(); changed(); result })
            }
        }.onFailure { LogUtil.warn("状态栏底部入口事件未安装: $it") }
    }
}
