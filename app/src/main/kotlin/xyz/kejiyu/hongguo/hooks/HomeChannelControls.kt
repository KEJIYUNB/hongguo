package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Handler
import android.os.Looper
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Field
import java.lang.reflect.Method
import java.lang.reflect.Modifier
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object HomeChannelControls {
    private const val TAB_CLASS = "com.dragon.read.widget.tab.SlidingTabLayout"
    private const val HOME_FRAGMENT_CLASS = "com.dragon.read.component.biz.impl.NewVideoMallFragment"
    private const val SERIES_HOME_CLASS = "com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment"
    private const val TAB_DATA_CLASS = "com.dragon.read.model.BookMallDefaultTabData"
    private const val LANDING_DATA_CLASS = "com.dragon.read.component.shortvideo.model.VideoFeedLandingCacheTabData"
    private val LANDING_HELPER_CLASSES = listOf(
        "com.dragon.read.component.shortvideo.impl.landingcache.VideoFeedLandingCacheHelperV2",
        "com.dragon.read.component.shortvideo.impl.landingcache.e",
        "com.dragon.read.component.shortvideo.impl.landingcache.a",
        "com.dragon.read.component.shortvideo.impl.landingcache.b",
        "g65.j", "d45.l2",
    )
    private class Item(root: ViewGroup, val channel: HomeChannel, var visibility: Int, var alpha: Float) {
        val owner = java.lang.ref.WeakReference(root)
    }
    private class Root(view: ViewGroup, var height: Float? = null, var signature: String = "") {
        val owner = java.lang.ref.WeakReference(view)
        var choices: List<HomeChannel> = emptyList()
        var confirmed = false
        var issue = ""
        val layout = View.OnLayoutChangeListener { target, _, _, _, _, _, _, _, _ -> schedule(target) }
    }
    private val roots = WeakHashMap<ViewGroup, Root>()
    private val items = WeakHashMap<View, Item>()
    private val pending = WeakHashMap<View, Boolean>()
    private val knownChannels = LinkedHashMap<String, HomeChannel>()
    private val main = Handler(Looper.getMainLooper())
    private var applying = false
    private var lastChannels: List<HomeChannel> = emptyList()
    private var reloadScheduled = false
    private var reloading = false
    // The real 7.4.7.32 home is SeriesMallFragment. Its cached model has final fields,
    // so keep the original intact and return a filtered copy to the host instead.
    private var renderedSeriesSignature: String? = null
    private var recreateRequestedSignature: String? = null
    private var recreateScheduled = false
    @Volatile private var landingIssueLogged = false
    @Volatile private var landingRemovalLogged: String? = null

    private class Loaded(
        fragment: Any, model: Any, val builder: Method,
        val originalItems: List<Any?>, val originalSelected: Int,
        val titles: List<String>, val reloadable: Boolean,
    ) {
        val fragment = java.lang.ref.WeakReference(fragment)
        val model = java.lang.ref.WeakReference(model)
        var lastFiltered: List<Any?>? = null
        var pendingSignature = ""
        var appliedSignature: String? = null
        var failedSignature: String? = null
    }
    private val loaded = ArrayList<Loaded>()

    private fun value(owner: Any, name: String): Any? = runCatching {
        owner.javaClass.getMethod(name).apply { isAccessible = true }.invoke(owner)
    }.getOrNull()

    private fun field(owner: Any, name: String): Field? {
        var type: Class<*>? = owner.javaClass
        while (type != null) {
            try { return type.getDeclaredField(name).apply { isAccessible = true } } catch (_: NoSuchFieldException) {
                type = type.superclass
            }
        }
        return null
    }

    private fun fieldValue(owner: Any, name: String): Any? = runCatching { field(owner, name)?.get(owner) }.getOrNull()

    private fun signature(): String = if (active()) Hooks.gHiddenHomeChannels.sorted().joinToString("\u0000") else ""

    private fun remember(channels: List<HomeChannel>) {
        for (channel in channels) knownChannels[channel.key] = channel
    }

    private fun active(): Boolean = HomeChannelPolicy.active(Hooks.gMasterOn, Hooks.gHomeChannelsIndividual)

    private fun pruneLoaded() {
        loaded.removeAll { it.fragment.get() == null || it.model.get() == null }
    }

    /** Called before the host builds its adapter, page titles, and fragments from the server model. */
    private fun prepareHomeData(fragment: Any, model: Any, builder: Method, reloadable: Boolean = true): Loaded? {
        var changed: Loaded? = null
        try {
            pruneLoaded()
            val listField = field(model, "bookMallTabDataList") ?: return null
            val raw = listField.get(model) as? List<*> ?: return null
            val existing = if (reloadable) loaded.firstOrNull { it.fragment.get() === fragment && it.model.get() === model } else null
            val sourceItems: List<Any?>
            val titles: List<String>
            val originalSelected: Int
            if (existing != null) {
                sourceItems = existing.originalItems
                titles = existing.titles
                originalSelected = existing.originalSelected
            } else {
                if (raw.isEmpty()) return null
                sourceItems = raw.toList()
                val parsedTitles = ArrayList<String>(sourceItems.size)
                for (item in sourceItems) {
                    val owner = item ?: return null
                    val title = fieldValue(owner, "tabName") as? String ?: return null
                    parsedTitles.add(title)
                }
                titles = parsedTitles
                originalSelected = (fieldValue(model, "selectIndex") as? Number)?.toInt() ?: 0
            }
            // This widget leaves getTagList() empty on the home host; its saved keys are therefore title-based.
            // Do not switch to tabType here or existing blocklist entries would silently stop matching.
            val channels = HomeChannelPolicy.discover(titles, emptyList<Any>()).filterNotNull()
            Hooks.initializeHomeChannelSelection(channels)
            remember(channels)
            val plan = HomeChannelPolicy.plan(titles, emptyList<Any>(), Hooks.gHiddenHomeChannels, active(), originalSelected)
            val filtered = plan.keepIndices.map { sourceItems[it] }
            val state = existing ?: Loaded(
                fragment, model, builder, sourceItems, originalSelected, titles, reloadable,
            ).also {
                loaded.removeAll { old -> old.fragment.get() === fragment }
                if (reloadable) loaded.add(it)
            }
            changed = state
            listField.set(model, ArrayList(filtered))
            field(model, "selectIndex")?.setInt(model, plan.selected)
            state.lastFiltered = filtered
            state.pendingSignature = signature()
            state.failedSignature = null
            return state
        } catch (t: Throwable) {
            changed?.let { state ->
                restoreLoaded(state)
                if (reloadable) loaded.remove(state)
            }
            LogUtil.error("首页频道数据源过滤失败，保留宿主原始频道", t)
            return null
        }
    }

    private fun restoreLoaded(state: Loaded) {
        val model = state.model.get() ?: return
        runCatching { field(model, "bookMallTabDataList")?.set(model, ArrayList(state.originalItems)) }
        runCatching { field(model, "selectIndex")?.setInt(model, state.originalSelected) }
    }

    private fun completeHomeData(state: Loaded) {
        val previous = state.appliedSignature
        state.appliedSignature = state.pendingSignature
        state.failedSignature = null
        if (state.fragment.get()?.javaClass?.name == SERIES_HOME_CLASS) {
            renderedSeriesSignature = state.appliedSignature
        }
        if (previous != state.appliedSignature) {
            LogUtil.info("首页频道真实移除 | pages=" + (state.lastFiltered?.size ?: 0) + "/" + state.originalItems.size +
                " | active=" + active() + " | configured=" + Hooks.gHiddenHomeChannels.size)
        }
    }

    private fun abortHomeData(state: Loaded) {
        restoreLoaded(state)
        loaded.remove(state)
    }

    private fun unwrapActivity(context: Context?): Activity? {
        var current = context
        repeat(12) {
            if (current is Activity) return current
            current = (current as? ContextWrapper)?.baseContext ?: return null
        }
        return null
    }

    /** Return a filtered copy of the landing cache consumed before the first network callback. */
    private fun filterLandingData(data: Any?): Any? {
        if (data == null) return null
        val desired = signature()
        try {
            val ids = fieldValue(data, "tabIds") as? List<*> ?: return data
            val titles = (fieldValue(data, "tabNames") as? List<*>)?.map { (it as? String).orEmpty() } ?: return data
            val models = fieldValue(data, "bookMallTabDataList") as? List<*> ?: return data
            if (titles.isEmpty()) {
                if (desired.isEmpty()) renderedSeriesSignature = desired
                return data
            }
            if (ids.size != titles.size || models.size != titles.size) {
                if (!landingIssueLogged) {
                    landingIssueLogged = true
                    LogUtil.warn("首页缓存频道列表结构不一致，保留原始缓存 | ids=" + ids.size + " | titles=" + titles.size + " | models=" + models.size)
                }
                return data
            }
            val selected = (fieldValue(data, "selectIndex") as? Number)?.toInt() ?: 0
            if (desired.isEmpty()) {
                renderedSeriesSignature = desired
                return data
            }
            // Keep title-based keys so the existing home-channel blocklist remains valid.
            // getTagList is not populated by this host; numeric tabIds are only for slot alignment.
            val channels = HomeChannelPolicy.discover(titles, emptyList<Any>()).filterNotNull()
            Hooks.initializeHomeChannelSelection(channels)
            remember(channels)
            val hidden = Hooks.gHiddenHomeChannels
            val hadBlocked = active() && channels.any { it.key in hidden }
            val plan = HomeChannelPolicy.plan(titles, emptyList<Any>(), hidden, active(), selected)
            if (hadBlocked && plan.removed.isEmpty()) {
                LogUtil.warn("首页缓存频道不能全部隐藏，保留宿主可用频道")
                return data
            }
            if (plan.keepIndices.size == titles.size && plan.selected == selected) {
                renderedSeriesSignature = desired
                return data
            }
            val keptIds = ArrayList<Any?>(plan.keepIndices.size)
            val keptTitles = ArrayList<String>(plan.keepIndices.size)
            val keptModels = ArrayList<Any?>(plan.keepIndices.size)
            for (index in plan.keepIndices) {
                keptIds.add(ids[index])
                keptTitles.add(titles[index])
                keptModels.add(models[index])
            }
            val cacheFrom = fieldValue(data, "cacheFrom") as? String
            val constructor = data.javaClass.getConstructor(
                List::class.java, List::class.java, Integer.TYPE, List::class.java, String::class.java,
            )
            val filtered = constructor.newInstance(keptIds, keptTitles, plan.selected, keptModels, cacheFrom)
            renderedSeriesSignature = desired
            if (landingRemovalLogged != desired) {
                landingRemovalLogged = desired
                LogUtil.info("首页缓存频道真实移除 | pages=" + keptTitles.size + "/" + titles.size + " | selected=" + plan.selected + "/" + selected)
            }
            return filtered
        } catch (t: Throwable) {
            LogUtil.error("首页缓存频道过滤失败，保留宿主原始缓存", t)
            return data
        }
    }

    /** Rebuilds from unfiltered data only when the effective channel configuration changed. */
    private fun scheduleReloadIfNeeded(header: View) {
        if (reloading || reloadScheduled || recreateScheduled || Looper.myLooper() != Looper.getMainLooper()) return
        pruneLoaded()
        val desired = signature()
        val seriesStale = renderedSeriesSignature != null && renderedSeriesSignature != desired &&
            recreateRequestedSignature != desired
        val oldStale = loaded.any { it.appliedSignature != null && it.appliedSignature != desired && it.failedSignature != desired }
        if (seriesStale) {
            val activity = unwrapActivity(header.context)
            if (activity == null || activity.isFinishing || activity.isDestroyed) return
            recreateScheduled = true
            main.postDelayed({
                recreateScheduled = false
                if (renderedSeriesSignature == desired || recreateRequestedSignature == desired) return@postDelayed
                if (activity.isFinishing || activity.isDestroyed) return@postDelayed
                recreateRequestedSignature = desired
                // The next launch filters both its cached and online payloads again. Do not
                // reflectively re-enter SeriesMallFragment.jj: it owns fragments and adapter state.
                renderedSeriesSignature = desired
                runCatching { activity.recreate() }.onFailure { t ->
                    recreateRequestedSignature = null
                    LogUtil.error("首页频道设置变更后重建宿主失败，下次进入首页时生效", t)
                }
                if (recreateRequestedSignature == desired) {
                    LogUtil.info("首页频道设置已变更，重建宿主以重新生成频道与分页 | active=" + active() + " | configured=" + Hooks.gHiddenHomeChannels.size)
                }
            }, 120L)
        } else if (oldStale) {
            reloadScheduled = true
            main.post {
                reloadScheduled = false
                reloadStale()
            }
        }
    }

    private fun reloadStale() {
        if (reloading || Looper.myLooper() != Looper.getMainLooper()) return
        val desired = signature()
        val stale = loaded.toList().filter { it.appliedSignature != null && it.appliedSignature != desired && it.failedSignature != desired }
        if (stale.isEmpty()) return
        reloading = true
        try {
            for (state in stale) {
                val fragment = state.fragment.get() ?: continue
                val model = state.model.get() ?: continue
                if (state.appliedSignature == signature()) continue
                val added = runCatching { fragment.javaClass.getMethod("isAdded").invoke(fragment) as? Boolean }.getOrNull()
                if (added != true) {
                    state.failedSignature = signature()
                    continue
                }
                restoreLoaded(state)
                // prepareHomeData filters before the builder runs. Calling the saved builder
                // through reflection may bypass an Xposed hook; do not rely on hook re-entry.
                val prepared = prepareHomeData(fragment, model, state.builder)
                if (prepared == null) {
                    state.failedSignature = signature()
                    continue
                }
                val result = runCatching { state.builder.invoke(fragment, model) }
                if (result.isFailure) {
                    val error = result.exceptionOrNull()
                    val cause = (error as? java.lang.reflect.InvocationTargetException)?.targetException ?: error
                    LogUtil.error("首页频道设置变更后重建失败，下次首页刷新时重试", cause)
                    restoreLoaded(state)
                    state.failedSignature = signature()
                } else {
                    // Also succeeds when reflection did not re-enter the hook; when it did,
                    // this observes the same signature and does not log or rebuild twice.
                    completeHomeData(state)
                }
            }
        } finally {
            reloading = false
        }
    }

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
        return if (active() && state.channel.key in Hooks.gHiddenHomeChannels) View.GONE else requested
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
        scheduleReloadIfNeeded(header)
    }

    private fun applyItem(view: View, state: Item) {
        val hidden = active() && state.channel.key in Hooks.gHiddenHomeChannels
        if (view.visibility != (if (hidden) View.GONE else state.visibility) || view.alpha != state.alpha) {
            Hooks.internalViewMutation { view.visibility = if (hidden) View.GONE else state.visibility; view.alpha = state.alpha }
            view.requestLayout()
            (view.parent as? View)?.requestLayout()
        }
    }

    private fun update(view: ViewGroup) {
        val container = value(view, "getTabContainer") as? ViewGroup ?: return
        val titles = (value(view, "getTitles") as? List<*>)?.map { it as? String ?: "" } ?: return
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
        val ids = value(view, "getTagList") as? List<*> ?: emptyList<Any>()
        val channels = HomeChannelPolicy.discover(titles, ids)
        state.issue = ""
        state.confirmed = true
        state.choices = channels.filterNotNull()
        remember(state.choices)
        lastChannels = state.choices
        Hooks.initializeHomeChannelSelection(lastChannels)
        val children = (0 until container.childCount).map { container.getChildAt(it) }
        val old = items.keys.filter { items[it]?.owner?.get() === view && it !in children }
        old.forEach(::restore)
        for ((index, child) in children.withIndex()) {
            val channel = channels[index]
            if (items[child]?.channel != channel) restore(child)
            if (channel == null || !active() || channel.key !in Hooks.gHiddenHomeChannels) {
                restore(child)
                continue
            }
            val item = items.getOrPut(child) { Item(view, channel, child.visibility, child.alpha) }
            applyItem(child, item)
        }
        val current = value(view, "getCurrentTab") as? Int ?: -1
        val selected = children.getOrNull(current)
        indicator(state, active() && selected?.visibility != View.VISIBLE &&
            channels.getOrNull(current)?.key?.let { it in Hooks.gHiddenHomeChannels } == true)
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
        if (current.isNotEmpty()) remember(current.flatMap { it.value.choices })
        return when {
            knownChannels.isNotEmpty() -> knownChannels.values.toList()
            current.isNotEmpty() -> current.flatMap { it.value.choices }.distinctBy { it.key }
            else -> lastChannels
        }
    }

    fun refresh() {
        if (applying || Looper.myLooper() != Looper.getMainLooper()) return
        for (root in roots.keys.toList()) {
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
        runCatching {
            val type = Class.forName(TAB_CLASS, false, loader)
            type.declaredMethods.filter { !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE &&
                (it.parameterCount == 0 && it.name in setOf("n", "H") ||
                    it.parameterTypes.any { parameter -> parameter == List::class.java } || it.name.startsWith("setCurrentTab")) }.forEachIndexed { index, method ->
                module.hook(method).setId("homeChannelData_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        (chain.thisObject as? View)?.let(::schedule)
                        result
                    })
            }
        }.onFailure { LogUtil.error("动态首页频道监听安装失败", it) }
        runCatching {
            val fragment = Class.forName(SERIES_HOME_CLASS, false, loader)
            val builder = fragment.declaredMethods.firstOrNull { method ->
                !Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && method.parameterCount == 1 &&
                    method.parameterTypes[0].name == TAB_DATA_CLASS && method.name == "jj"
            }
            if (builder == null) {
                LogUtil.warn("首页在线频道目标方法未找到 | fragment=" + fragment.name)
            } else {
                module.hook(builder).setId("homeSeriesSource")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val fragmentInstance = chain.thisObject
                        val model = chain.args.firstOrNull()
                        if (fragmentInstance == null || model == null) return@Hooker chain.proceed()
                        val state = prepareHomeData(fragmentInstance, model, builder, reloadable = false) ?: return@Hooker chain.proceed()
                        try {
                            val result = chain.proceed()
                            completeHomeData(state)
                            result
                        } catch (t: Throwable) {
                            abortHomeData(state)
                            throw t
                        }
                    })
                LogUtil.info("首页在线频道过滤已安装 | " + fragment.name + "." + builder.name)
            }
        }.onFailure { LogUtil.error("首页在线频道过滤安装失败，保留视觉隐藏兜底", it) }
        runCatching {
            // Compatibility with the other video-mall host present in some versions.
            val fragment = Class.forName(HOME_FRAGMENT_CLASS, false, loader)
            val builder = fragment.declaredMethods.firstOrNull { method ->
                !Modifier.isStatic(method.modifiers) && method.returnType == Void.TYPE && method.parameterCount == 1 &&
                    method.parameterTypes[0].name == TAB_DATA_CLASS && method.name == "hj"
            } ?: return@runCatching
            module.hook(builder).setId("homeChannelSource")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                .intercept(XposedInterface.Hooker { chain ->
                    val fragmentInstance = chain.thisObject
                    val model = chain.args.firstOrNull()
                    if (fragmentInstance == null || model == null) return@Hooker chain.proceed()
                    val state = prepareHomeData(fragmentInstance, model, builder) ?: return@Hooker chain.proceed()
                    try {
                        val result = chain.proceed()
                        completeHomeData(state)
                        result
                    } catch (t: Throwable) {
                        abortHomeData(state)
                        throw t
                    }
                })
        }.onFailure { LogUtil.error("兼容首页频道源安装失败", it) }
        var landingHooks = 0
        for ((classIndex, className) in LANDING_HELPER_CLASSES.withIndex()) {
            runCatching {
                val helper = Class.forName(className, false, loader)
                val getters = helper.declaredMethods.filter { method ->
                    !Modifier.isStatic(method.modifiers) && method.name == "u" && method.parameterCount == 0 &&
                        method.returnType.name == LANDING_DATA_CLASS
                }
                for ((methodIndex, method) in getters.withIndex()) {
                    module.hook(method).setId("homeLandingCache_" + classIndex + "_" + methodIndex)
                        .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                        .intercept(XposedInterface.Hooker { chain ->
                            val original = chain.proceed()
                            if (chain.thisObject == null) original else filterLandingData(original)
                        })
                    landingHooks++
                }
            }.onFailure { LogUtil.error("首页缓存频道过滤安装失败 | " + className, it) }
        }
        if (landingHooks > 0) {
            LogUtil.info("首页缓存频道过滤已安装 | getters=" + landingHooks)
        } else {
            LogUtil.warn("首页缓存频道过滤未安装：未找到缓存读取方法，冷启动仍可能保留隐藏页")
        }
    }
}
