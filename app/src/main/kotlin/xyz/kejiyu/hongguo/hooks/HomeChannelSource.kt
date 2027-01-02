package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.View
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Field
import java.lang.reflect.Modifier
import java.util.Collections
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object HomeChannelSource {
    private const val TAB_DATA = "com.dragon.read.model.BookMallDefaultTabData"
    private const val LANDING_DATA = "com.dragon.read.component.shortvideo.model.VideoFeedLandingCacheTabData"
    private val installed = WeakHashMap<MainHook, MutableSet<ClassLoader>>()
    private val channels = LinkedHashMap<String, HomeChannel>()
    private val rendered = WeakHashMap<Activity, String>()
    private val deferred = WeakHashMap<Activity, String>()
    @Volatile private var landingSignature: String? = null
    private val originalModel = ThreadLocal<Any>()
    private class BuildScope(val fragment: Any, val cache: Boolean, var committed: Boolean = false,
        var defaultType: Int? = null, var replacementType: Int? = null)
    private val rendering = ThreadLocal<BuildScope>()
    private val tabOwners = WeakHashMap<Any, WeakReference<Any>>()
    private val pending = Collections.newSetFromMap(WeakHashMap<Activity, Boolean>())
    internal var editing = false
    private val main = Handler(Looper.getMainLooper())
    private val fields = HashMap<Pair<Class<*>, String>, Field?>()

    private fun signature(): String = if (Hooks.gMasterOn && Hooks.gHomeChannelsIndividual) {
        Hooks.gHiddenHomeChannels.sorted().joinToString("\u0000")
    } else ""

    private fun field(type: Class<*>, name: String): Field? = synchronized(fields) {
        fields.getOrPut(type to name) {
            generateSequence(type) { it.superclass }.mapNotNull { owner ->
                runCatching { owner.getDeclaredField(name).apply { isAccessible = true } }.getOrNull()
            }.firstOrNull()
        }
    }

    private fun value(owner: Any, name: String): Any? = field(owner.javaClass, name)?.get(owner)

    private fun plan(titles: List<String>, selected: Int, cache: Boolean = false, startup: Boolean = true): HomeChannelPlan {
        StartupNavigation.settings()
        val found = HomeChannelPolicy.discover(titles, emptyList<Any>()).filterNotNull()
        synchronized(channels) { found.forEach { channels[it.key] = it } }
        Hooks.initializeHomeChannelSelection(found)
        val plan = HomeChannelPolicy.plan(titles, emptyList<Any>(), Hooks.gHiddenHomeChannels,
            Hooks.gMasterOn && Hooks.gHomeChannelsIndividual, selected)
        val original = if (startup) StartupNavigation.channelIndex(titles, selected, plan.keepIndices, cache) else selected
        return if (original == selected) plan else plan.copy(selected = plan.keepIndices.indexOf(original))
    }

    fun choices(): List<HomeChannel> = synchronized(channels) { channels.values.toList() }

    private fun copyModel(model: Any, startup: Boolean): Any {
        val items = value(model, "bookMallTabDataList") as? List<*> ?: return model
        val titles = items.map { item -> (item?.let { value(it, "tabName") } as? String) ?: return model }
        val selected = (value(model, "selectIndex") as? Number)?.toInt() ?: return model
        val plan = plan(titles, selected, startup = startup)
        if (plan.keepIndices.size == items.size && selected == plan.selected) return model
        val copy = model.javaClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        for (type in generateSequence(model.javaClass) { it.superclass }) {
            for (member in type.declaredFields.filter { !Modifier.isStatic(it.modifiers) }) {
                member.isAccessible = true
                member.set(copy, member.get(model))
            }
        }
        field(copy.javaClass, "bookMallTabDataList")!!.set(copy, ArrayList(plan.keepIndices.map { items[it] }))
        field(copy.javaClass, "selectIndex")!!.setInt(copy, plan.selected)
        LogUtil.info("首页在线频道真实移除 | pages=${plan.keepIndices.size}/${items.size} | selected=${plan.selected}/$selected")
        return copy
    }

    private fun copyLanding(data: Any?): Any? {
        if (data == null) return null
        val ids = value(data, "tabIds") as? List<*> ?: return data
        val titles = (value(data, "tabNames") as? List<*>)?.map { it as? String ?: return data } ?: return data
        val models = value(data, "bookMallTabDataList") as? List<*>
        if (ids.size != titles.size || models != null && models.isNotEmpty() && models.size != titles.size) return data
        val selected = (value(data, "selectIndex") as? Number)?.toInt() ?: return data
        val plan = plan(titles, selected, cache = true)
        rendering.get()?.takeIf { it.cache && it.defaultType == null }?.let { scope ->
            scope.defaultType = (ids.getOrNull(selected) as? Number)?.toInt()
            val chosen = plan.keepIndices.getOrNull(plan.selected)?.let { (ids.getOrNull(it) as? Number)?.toInt() }
            scope.replacementType = chosen?.takeIf { it != scope.defaultType }
        }
        landingSignature = signature()
        if (plan.keepIndices.size == titles.size && selected == plan.selected) return data
        val constructor = data.javaClass.getConstructor(List::class.java, List::class.java, Integer.TYPE,
            List::class.java, String::class.java)
        val copy = constructor.newInstance(ArrayList(plan.keepIndices.map { ids[it] }),
            ArrayList(plan.keepIndices.map { titles[it] }), plan.selected,
            models?.let { if (it.isEmpty()) ArrayList<Any>() else ArrayList(plan.keepIndices.map { index -> it[index] }) },
            value(data, "cacheFrom"))
        LogUtil.info("首页缓存频道真实移除 | pages=${plan.keepIndices.size}/${titles.size} | selected=${plan.selected}/$selected")
        return copy
    }

    private fun restoreLanding(data: Any): Any {
        val model = originalModel.get() ?: return data
        val items = value(model, "bookMallTabDataList") as? List<*> ?: return data
        val titles = items.map { item -> (item?.let { value(it, "tabName") } as? String) ?: return data }
        val ids = items.map { item -> (item?.let { value(it, "tabType") } as? Number)?.toInt() ?: return data }
        val selected = (value(model, "selectIndex") as? Number)?.toInt() ?: return data
        return data.javaClass.getConstructor(List::class.java, List::class.java, Integer.TYPE,
            List::class.java, String::class.java).newInstance(ArrayList(ids), ArrayList(titles), selected,
            ArrayList(items), value(data, "cacheFrom"))
    }

    private fun activity(context: Context?): Activity? {
        var current = context
        repeat(12) {
            val context = current
            if (context is Activity) return context
            current = (context as? ContextWrapper)?.baseContext ?: return null
        }
        return null
    }

    private fun mark(fragment: Any) {
        val host = runCatching { fragment.javaClass.getMethod("getActivity").invoke(fragment) as? Activity }.getOrNull() ?: return
        rendered[host] = signature()
    }

    internal fun deferStartupRefresh() {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        val next = signature()
        for (host in rendered.keys) deferred[host] = next
    }

    fun refresh(header: View) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        val host = activity(header.context) ?: return
        if (!rendered.containsKey(host)) landingSignature?.let { rendered[host] = it }
        refresh(host)
    }

    fun refresh(host: Activity) {
        if (editing || Looper.myLooper() != Looper.getMainLooper()) return
        val previous = rendered[host] ?: return
        if (previous == signature() || Hooks.gMasterOn && deferred[host] == signature() || host.isFinishing || host.isDestroyed || !pending.add(host)) return
        val owner = WeakReference(host)
        main.postDelayed({
            val target = owner.get() ?: return@postDelayed
            pending.remove(target)
            if (editing || target.isFinishing || target.isDestroyed || rendered[target] == null ||
                rendered[target] == signature() || Hooks.gMasterOn && deferred[target] == signature()) return@postDelayed
            runCatching { target.recreate() }.onSuccess {
                rendered.remove(target)
                deferred.remove(target)
                landingSignature = null
                LogUtil.info("首页频道设置变更，已重建首页分页")
            }.onFailure { LogUtil.error("首页频道重建失败，下次进入生效", it) }
        }, 500L)
    }

    internal fun touchedChannel(event: android.view.MotionEvent): Boolean = tabOwners.keys.any { owner ->
        val view = owner as? View ?: return@any false
        val fragment = tabOwners[owner]?.get()
        val rect = android.graphics.Rect()
        StartupNavigation.owns(fragment) && view.isShown && view.getGlobalVisibleRect(rect) &&
            rect.contains(event.rawX.toInt(), event.rawY.toInt())
    }

    private fun invoke(owner: Any, name: String): Any? = owner.javaClass.getMethod(name).invoke(owner)

    private fun titles(tab: Any): List<String>? {
        val raw = (invoke(tab, "getTitles") as? List<*>) ?: runCatching {
            tab.javaClass.getDeclaredField("o").apply { isAccessible = true }.get(tab) as? List<*>
        }.getOrNull() ?: return null
        return raw.map { it as? String ?: return null }
    }

    private fun scopeTab(tab: Any): BuildScope? {
        val scope = rendering.get() ?: return null
        if (!StartupNavigation.owns(scope.fragment) || value(scope.fragment, "h") !== tab) return null
        tabOwners[tab] = WeakReference(scope.fragment)
        return scope
    }

    private fun confirm(fragment: Any, cache: Boolean) {
        val tab = value(fragment, "h") ?: return
        val pager = value(fragment, "t") ?: return
        tabOwners[tab] = WeakReference(fragment)
        val names = titles(tab) ?: return
        val selected = invoke(tab, "getCurrentTab") as? Int ?: return
        val page = invoke(pager, "getCurrentItem") as? Int ?: return
        StartupNavigation.confirmChannel(fragment, names, selected, page, cache)
    }

    private fun installDefaultData(module: MainHook, loader: ClassLoader, oversea: Boolean) {
        val base = Class.forName("com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment", false, loader)
        val type = base.getDeclaredMethod(if (oversea) "w" else "B")
        val mark = base.getDeclaredMethod(if (oversea) "th" else "kj", Boolean::class.javaPrimitiveType)
        val factory = Class.forName(if (oversea) "av3.b" else "d44.b", false, loader).declaredMethods.single {
            Modifier.isStatic(it.modifiers) && it.name == "a" && it.parameterCount == 6 && it.returnType == base
        }
        module.hook(factory).setId("homeChannelDefaultDataProvider").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val scope = rendering.get() ?: return@Hooker chain.proceed()
                val tab = chain.args.getOrNull(1) ?: return@Hooker chain.proceed()
                val selectedType = (value(tab, "tabType") as? Number)?.toInt() ?: return@Hooker chain.proceed()
                if (chain.args.firstOrNull() !== scope.fragment || chain.args.getOrNull(3) != true ||
                    scope.defaultType == null || selectedType != scope.replacementType || selectedType == scope.defaultType) return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[3] = false
                args[4] = emptyList<Any>()
                LogUtil.info("首页频道独立请求数据 | channel=$selectedType | default=${scope.defaultType} | cache=${scope.cache}")
                chain.proceed(args)
            })
        module.hook(mark).setId("homeChannelDefaultDataFlag").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val scope = rendering.get() ?: return@Hooker chain.proceed()
                if (chain.args.firstOrNull() != true || scope.defaultType == null) return@Hooker chain.proceed()
                val selectedType = (chain.thisObject?.let { type.invoke(it) } as? Number)?.toInt()
                    ?: return@Hooker chain.proceed()
                if (selectedType != scope.replacementType || selectedType == scope.defaultType) return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[0] = false
                chain.proceed(args)
            })
    }

    private fun installResponseDispatch(module: MainHook, loader: ClassLoader, oversea: Boolean) {
        val receiving = ThreadLocal<Any>()
        val observer = Class.forName(if (oversea) "ed4.q2" else "in4.d3", false, loader)
        val changed = observer.getDeclaredMethod("onChanged", Any::class.java)
        val options = Class.forName("com.dragon.read.base.ssconfig.settings.template.SeriesLaunchOptV709", false, loader)
        val defer = options.getDeclaredMethod("b", String::class.java)
        module.hook(defer).setId("startupChannelResponseGate").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                if (chain.args.firstOrNull() == "onFeedDataReady" && StartupNavigation.selectingChannel(receiving.get())) {
                    LogUtil.info("启动频道在线响应直接构建 | 不等待原生首页首绘")
                    false
                } else chain.proceed()
            })
        module.hook(changed).setId("startupChannelResponseScope").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val fragment = chain.thisObject?.let { value(it, "a") }
                if (!StartupNavigation.selectingChannel(fragment)) return@Hooker chain.proceed()
                val previous = receiving.get()
                receiving.set(fragment)
                try { chain.proceed() } finally {
                    if (previous == null) receiving.remove() else receiving.set(previous)
                }
            })
        runCatching { module.deoptimize(changed) }.onFailure {
            LogUtil.warn("启动频道在线响应调用方去优化未完成")
        }
    }

    private fun installSelection(module: MainHook, loader: ClassLoader, oversea: Boolean) {
        val series = Class.forName("com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment", false, loader)
        val tab = Class.forName("com.dragon.read.widget.tab.SlidingTabLayout", false, loader)
        val callType = Class.forName("com.dragon.read.widget.tab.CallType", false, loader)
        val source = Class.forName("com.dragon.read.component.biz.impl.seriesmall.pagecomponent.action.SeriesMallTopTabCommitSource", false, loader)
        val commit = series.getDeclaredMethod(if (oversea) "bh" else "Ti", source, List::class.java, Integer.TYPE,
            String::class.java, String::class.java, String::class.java, Class.forName(TAB_DATA, false, loader))
        val select = tab.getDeclaredMethod("u", Integer.TYPE, java.lang.Boolean.TYPE, java.lang.Boolean.TYPE, callType)
        module.hook(select).setId("startupChannelNativeSelect").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val target = chain.thisObject ?: return@Hooker chain.proceed()
                val kind = (chain.args.getOrNull(3) as? Enum<*>)?.name
                val fragment = tabOwners[target]?.get() ?: rendering.get()?.fragment
                if (kind in setOf("CLICK_FOR_SET", "CLICK_FOR_SMOOTH", "FLIP") && StartupNavigation.owns(fragment)) {
                    StartupNavigation.cancel("用户切换顶部频道")
                    return@Hooker chain.proceed()
                }
                val scope = scopeTab(target) ?: return@Hooker chain.proceed()
                val names = titles(target) ?: return@Hooker chain.proceed()
                val original = chain.args.firstOrNull() as? Int ?: return@Hooker chain.proceed()
                val chosen = StartupNavigation.channelIndex(names, original, names.indices.toList(), scope.cache)
                if (chosen == original) return@Hooker chain.proceed()
                val args = chain.args.toTypedArray()
                args[0] = chosen
                LogUtil.info("启动频道最终分页修正 | native=$original | chosen=$chosen | cache=${scope.cache}")
                chain.proceed(args)
            })
        module.hook(commit).setId("startupChannelNativeCommit").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val scope = rendering.get() ?: return@Hooker chain.proceed()
                if (chain.thisObject !== scope.fragment || !StartupNavigation.owns(scope.fragment)) return@Hooker chain.proceed()
                val control = value(scope.fragment, "h") ?: return@Hooker chain.proceed()
                val names = titles(control) ?: return@Hooker chain.proceed()
                val ids = chain.args.getOrNull(1) as? List<*> ?: return@Hooker chain.proceed()
                if (ids.size != names.size) return@Hooker chain.proceed()
                val native = chain.args.getOrNull(2) as? Int ?: return@Hooker chain.proceed()
                val chosen = StartupNavigation.channelIndex(names, native, names.indices.toList(), scope.cache)
                val args = chain.args.toTypedArray()
                args[2] = chosen
                val result = if (native == chosen) chain.proceed() else chain.proceed(args)
                scope.committed = true
                result
            })
        val create = series.declaredMethods.single { it.name == "onCreateContent" &&
            it.parameterTypes.map { p -> p.name } == listOf("android.view.LayoutInflater", "android.view.ViewGroup", "android.os.Bundle") }
        module.hook(create).setId("startupChannelCacheScope").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
            .intercept(XposedInterface.Hooker { chain ->
                val fragment = chain.thisObject ?: return@Hooker chain.proceed()
                val previous = rendering.get()
                val scope = BuildScope(fragment, true)
                rendering.set(scope)
                try {
                    val result = chain.proceed()
                    value(fragment, "h")?.let { tabOwners[it] = WeakReference(fragment) }
                    if (scope.committed) runCatching { confirm(fragment, true) }.onFailure {
                        LogUtil.error("启动缓存频道核对失败", it)
                    }
                    result
                } finally {
                    if (previous == null) rendering.remove() else rendering.set(previous)
                }
            })
        val tabCallers = tab.declaredMethods.filter { it.name in setOf("setCurrentTab", "t", "u", "z") }
        val callers = listOf(create, commit, series.getDeclaredMethod(if (oversea) "Mh" else "Ij", Class.forName(TAB_DATA, false, loader))) + tabCallers
        for (caller in callers) {
            runCatching { module.deoptimize(caller) }.onFailure { LogUtil.warn("启动频道调用方去优化未完成 | ${caller.name}") }
        }
    }

    fun install(module: MainHook, loader: ClassLoader) {
        if (!synchronized(installed) { installed.getOrPut(module) { HashSet() }.add(loader) }) return
        val oversea = Hooks.gPkg == TargetNames.OVERSEA_PACKAGE
        runCatching { installDefaultData(module, loader, oversea) }.onFailure {
            LogUtil.error("首页频道默认数据归属监听未安装", it)
        }
        runCatching { installResponseDispatch(module, loader, oversea) }.onFailure {
            LogUtil.error("启动频道在线响应监听未安装", it)
        }
        runCatching { installSelection(module, loader, oversea) }.onFailure {
            LogUtil.error("启动频道最终分页监听未安装", it)
        }
        val builders = listOf(
            "com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment" to if (oversea) "Mh" else "Ij",
            "com.dragon.read.component.biz.impl.NewVideoMallFragment" to if (oversea) "Kh" else "mj",
        )
        for ((index, target) in builders.withIndex()) {
            runCatching {
                val owner = Class.forName(target.first, false, loader)
                val method = owner.declaredMethods.single { it.name == target.second && !Modifier.isStatic(it.modifiers) &&
                    it.returnType == Void.TYPE && it.parameterTypes.map { p -> p.name } == listOf(TAB_DATA) }
                module.hook(method).setId("homeChannelSource_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val model = chain.args.firstOrNull() ?: return@Hooker chain.proceed()
                        val filtered = runCatching { copyModel(model, index == 0 && StartupNavigation.owns(chain.thisObject)) }.getOrElse {
                            LogUtil.error("首页在线频道过滤失败，保留原始数据", it)
                            model
                        }
                        val previous = originalModel.get()
                        val previousScope = rendering.get()
                        chain.thisObject?.let { fragment ->
                            fun selectedType(data: Any): Int? {
                                val entries = value(data, "bookMallTabDataList") as? List<*> ?: return null
                                val position = (value(data, "selectIndex") as? Number)?.toInt() ?: return null
                                return entries.getOrNull(position)?.let { (value(it, "tabType") as? Number)?.toInt() }
                            }
                            val chosen = selectedType(filtered)
                            rendering.set(BuildScope(fragment, false,
                                defaultType = (value(model, "defaultTabType") as? Number)?.toInt(),
                                replacementType = chosen?.takeIf { it != selectedType(model) }))
                        }
                        if (filtered !== model) originalModel.set(model) else originalModel.remove()
                        try {
                            val result = if (filtered === model) chain.proceed() else chain.proceed(arrayOf(filtered))
                            chain.thisObject?.let(::mark)
                            val scope = rendering.get()
                            if (index == 0 && scope?.committed == true) runCatching { confirm(scope.fragment, false) }.onFailure {
                                LogUtil.error("启动在线频道核对失败", it)
                            }
                            result
                        } finally {
                            if (previous == null) originalModel.remove() else originalModel.set(previous)
                            if (previousScope == null) rendering.remove() else rendering.set(previousScope)
                        }
                    })
                LogUtil.info("首页在线频道数据源已安装 | ${owner.name}.${method.name}")
            }.onFailure { LogUtil.error("首页在线频道过滤安装失败 | ${target.first}", it) }
        }
        val helpers = if (oversea) listOf("vu4.k2", "ww4.a", "ww4.b", "ww4.t", "ww4.u") else {
            listOf("VideoFeedLandingCacheHelperV2", "a", "b", "e").map {
                "com.dragon.read.component.shortvideo.impl.landingcache.$it"
            } + listOf("p65.l2", "r85.j")
        }
        for ((index, name) in helpers.withIndex()) {
            runCatching {
                val owner = Class.forName(name, false, loader)
                val method = owner.declaredMethods.single { !Modifier.isStatic(it.modifiers) &&
                    it.parameterCount == 0 && it.returnType.name == LANDING_DATA }
                val setters = owner.declaredMethods.filter { !Modifier.isStatic(it.modifiers) &&
                    it.returnType == Void.TYPE && it.parameterTypes.map { p -> p.name } == listOf(LANDING_DATA) }
                for ((setterIndex, setter) in setters.withIndex()) {
                    module.hook(setter).setId("homeChannelLandingSave_${index}_$setterIndex")
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(XposedInterface.Hooker { chain ->
                            val data = chain.args.firstOrNull() ?: return@Hooker chain.proceed()
                            val restored = runCatching { restoreLanding(data) }.getOrElse {
                                LogUtil.error("首页频道原始缓存还原失败，保留宿主缓存", it)
                                data
                            }
                            if (restored === data) chain.proceed() else chain.proceed(arrayOf(restored))
                        })
                }
                module.hook(method).setId("homeChannelLanding_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val original = chain.proceed()
                        runCatching { copyLanding(original) }.getOrElse {
                            LogUtil.error("首页缓存频道过滤失败，保留原始数据", it)
                            original
                        }
                    })
            }.onFailure { LogUtil.error("首页缓存频道过滤安装失败 | $name", it) }
        }
    }
}
