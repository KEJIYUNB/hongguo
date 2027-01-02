package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.os.Handler
import android.os.Looper
import android.view.View
import io.github.libxposed.api.XposedInterface
import io.github.libxposed.api.XposedInterface.Hooker
import java.lang.ref.WeakReference
import java.lang.reflect.Method
import java.util.WeakHashMap
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object PugcFilter {
    private class State {
        val refill = PugcRefillBudget()
        var waitingForFirst = false
    }

    private class Installation {
        val hooks = HashSet<Method>()
        val states = WeakHashMap<Any, State>()
    }
    private val installations = WeakHashMap<MainHook, MutableMap<Class<*>, Installation>>()

    private const val FEED_FRAGMENT = "com.dragon.read.component.shortvideo.impl.feedtab.VideoFeedTabFragmentImpl"
    private const val FEED_AGENCY = "com.dragon.read.component.shortvideo.impl.feedtab.FeedTabDataStrategyAgency"

    @Synchronized
    fun install(
        module: MainHook,
        loader: ClassLoader,
        pkg: String,
        fragmentName: String = FEED_FRAGMENT,
        agencyName: String = FEED_AGENCY,
    ) {
        try {
            val oversea = pkg == TargetNames.OVERSEA_PACKAGE
            val fragment = Class.forName(fragmentName, false, loader)
            val agency = Class.forName(agencyName, false, loader)
            val installation = installations.getOrPut(module) { HashMap() }.getOrPut(fragment) { Installation() }
            fun method(owner: Class<*>, name: String? = null, vararg types: Class<*>): Method = owner.declaredMethods.singleOrNull {
                (name == null || it.name == name) && it.returnType == Void.TYPE && it.parameterTypes.contentEquals(types)
            }?.apply { isAccessible = true } ?: error("信息流方法缺失或不唯一: ${owner.simpleName}.${name ?: "*"}(${types.joinToString { it.simpleName }})")
            val list = List::class.java
            val names = PugcHostContract.feedMethods(fragment, agency, oversea)
            val first = method(fragment, null, Integer::class.java, list)
            val more = method(fragment, names.moreName, list)
            val refresh = PugcHostContract.refreshMethod(agency)
            val refreshCallback = PugcHostContract.refreshCallback(refresh)
            val completeRefresh = method(agency, names.completeRefreshName, java.lang.Boolean.TYPE)
            val loadMore = method(fragment, null, String::class.java, String::class.java, String::class.java)
            val syncRequest = method(agency, names.syncRequestName)
            val requestInfo = names.requestInfoNames.map { name ->
                agency.getDeclaredMethod(name).apply { check(returnType == String::class.java); isAccessible = true }
            }
            val dataSize = agency.getDeclaredMethod(names.dataSizeName).apply {
                check(returnType == Integer.TYPE)
                isAccessible = true
            }
            val agencyField = fragment.declaredFields.single { it.type == agency }.apply { isAccessible = true }
            val fragmentField = agency.getDeclaredField("b").apply {
                check(type.isAssignableFrom(fragment))
                isAccessible = true
            }
            val states = installation.states
            val handler = Handler(Looper.getMainLooper())
            fun state(host: Any): State = synchronized(states) { states.getOrPut(host) { State() } }
            fun blockedTypes(): Set<String> = if (Hooks.gBlockMotionComicOn) Hooks.gBlockedFeedVideoTypes else emptySet()
            val getContext = fragment.getMethod("getContext")
            fun enabled(host: Any): Boolean {
                if (Hooks.gPrefs == null) {
                    val context = getContext.invoke(host) as? Context ?: return false
                    if (context.packageName != pkg) return false
                    Hooks.initPrefs(context.applicationContext ?: context)
                }
                return Hooks.gMasterOn && (Hooks.gBlockPugcOn || Hooks.gBlockLiveOn || Hooks.gBlockMiniGameOn ||
                    blockedTypes().isNotEmpty() || Hooks.gBlockFeedTagsOn && Hooks.gBlockedFeedTags.isNotEmpty())
            }
            fun filter(items: List<*>): PugcFilterResult = FeedContentFilterPolicy.filter(items,
                Hooks.gBlockPugcOn, Hooks.gBlockLiveOn, Hooks.gBlockMiniGameOn, blockedTypes(),
                Hooks.gBlockFeedTagsOn, Hooks.gBlockedFeedTags)
            val liveAvailable = runCatching { Class.forName(FeedContentFilterPolicy.LIVE_MODEL, false, loader) }.isSuccess
            val miniAvailable = FeedContentFilterPolicy.MINI_GAME_MODELS.count { name -> runCatching { Class.forName(name, false, loader) }.isSuccess }
            LogUtil.info("直播推荐过滤类型核对 | model=${FeedContentFilterPolicy.LIVE_MODEL} | available=$liveAvailable | enabled=${Hooks.gBlockLiveOn}")
            LogUtil.info("小游戏卡片过滤类型核对 | models=${FeedContentFilterPolicy.MINI_GAME_MODELS.size} | available=$miniAvailable | enabled=${Hooks.gBlockMiniGameOn}")
            fun report(entry: String, original: List<*>, result: PugcFilterResult) {
                if (result.removed == 0) return
                val stats = FeedFilterDiagnostics.snapshot()
                LogUtil.incr("feedContentFiltered")
                LogUtil.info("信息流内容已过滤 | entry=$entry | total=${original.size} | removed=${result.removed} | kept=${result.items.size} | cumulative=$stats")
            }
            fun refill(host: Any, state: State) {
                val token = state.refill.reserve()
                if (token == null) {
                    LogUtil.info("信息流过滤补载已合并或达到上限 | attempts=${state.refill.attempts}")
                    return
                }
                val weak = WeakReference(host)
                handler.postDelayed({
                    if (!state.refill.begin(token)) return@postDelayed
                    val current = weak.get() ?: return@postDelayed
                    if (!enabled(current)) return@postDelayed
                    try {
                        val view = fragment.getMethod("getView").invoke(current) as? View
                        if (view?.isShown != true) return@postDelayed
                        val source = agencyField.get(current) ?: return@postDelayed
                        syncRequest.invoke(source)
                        val args = requestInfo.map { it.invoke(source) }.toTypedArray()
                        loadMore.invoke(current, *args)
                        LogUtil.info("信息流整批被过滤，已请求原生补载 | attempt=${state.refill.attempts}")
                    } catch (error: Throwable) {
                        LogUtil.warn("信息流过滤补载失败: $error")
                    }
                }, 350L)
            }
            fun hook(target: Method, id: String, block: (XposedInterface.Chain) -> Any?) {
                if (target in installation.hooks) return
                module.hook(target).setId(id).setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(Hooker { chain -> block(chain) })
                installation.hooks.add(target)
                LogUtil.info("  ✓ 信息流内容上游过滤 | ${target.declaringClass.name}.${target.name}")
            }
            hook(first, "pugcFirstData") { chain ->
                val host = chain.thisObject ?: return@hook chain.proceed()
                val current = state(host)
                if (!enabled(host)) {
                    current.refill.reset()
                    current.waitingForFirst = false
                    return@hook chain.proceed()
                }
                val input = chain.getArg(1) as? List<*> ?: return@hook chain.proceed()
                val result = filter(input)
                report("first", input, result)
                current.waitingForFirst = result.items.isEmpty()
                if (result.items.isNotEmpty()) current.refill.reset()
                val args = chain.args.toTypedArray()
                args[1] = result.items
                (chain.getArg(0) as? Int)?.let { args[0] = result.remapPosition(it) }
                val returned = chain.proceed(args)
                if (result.removed > 0 && result.items.isEmpty()) refill(host, current)
                returned
            }
            hook(more, "pugcMoreData") { chain ->
                val host = chain.thisObject ?: return@hook chain.proceed()
                if (!enabled(host)) return@hook chain.proceed()
                val input = chain.getArg(0) as? List<*> ?: return@hook chain.proceed()
                val result = filter(input)
                val current = state(host)
                report("more", input, result)
                if (result.items.isNotEmpty()) {
                    current.refill.reset()
                    val source = agencyField.get(host)
                    if (current.waitingForFirst && source != null && dataSize.invoke(source) == 0) {
                        first.invoke(host, 0, result.items)
                        return@hook null
                    }
                    current.waitingForFirst = false
                }
                val args = chain.args.toTypedArray()
                args[0] = result.items
                val returned = chain.proceed(args)
                if (result.removed > 0 && result.items.isEmpty()) refill(host, current)
                returned
            }
            hook(refresh, "pugcRefreshData") { chain ->
                val source = chain.thisObject ?: return@hook chain.proceed()
                val host = fragmentField.get(source)?.takeIf { fragment.isInstance(it) } ?: return@hook chain.proceed()
                if (!enabled(host)) return@hook chain.proceed()
                val input = chain.getArg(0) as? List<*> ?: return@hook chain.proceed()
                val result = filter(input)
                val current = state(host)
                report("refresh", input, result)
                if (result.removed == 0) return@hook chain.proceed()
                if (result.items.isEmpty()) {
                    completeRefresh.invoke(source, false)
                    chain.getArg(3)?.let { refreshCallback.invoke(it) }
                    current.waitingForFirst = dataSize.invoke(source) == 0
                    refill(host, current)
                    return@hook null
                }
                current.refill.reset()
                val args = chain.args.toTypedArray()
                args[0] = result.items
                chain.proceed(args)
            }
            val deep = fragment.declaredMethods.singleOrNull {
                it.returnType == Void.TYPE && it.parameterTypes.contentEquals(arrayOf(Integer.TYPE, java.lang.Boolean.TYPE, list, list))
            }
            if (deep != null) hook(deep, "pugcDeepData") { chain ->
                val host = chain.thisObject ?: return@hook chain.proceed()
                if (!enabled(host)) return@hook chain.proceed()
                val input = chain.getArg(2) as? List<*> ?: return@hook chain.proceed()
                val tail = chain.getArg(3) as? List<*> ?: return@hook chain.proceed()
                val headResult = filter(input)
                val tailResult = filter(tail)
                val combined = filter(input + tail)
                report("deep", input + tail, combined)
                if (combined.removed == 0) return@hook chain.proceed()
                val current = state(host)
                if (combined.items.isNotEmpty()) current.refill.reset()
                if (chain.getArg(1) == true && headResult.items.isEmpty() && tailResult.items.isNotEmpty()) {
                    more.invoke(host, tailResult.items)
                    return@hook null
                }
                val args = chain.args.toTypedArray()
                args[2] = headResult.items.ifEmpty { tailResult.items }
                args[3] = if (headResult.items.isEmpty()) emptyList<Any?>() else tailResult.items
                val position = chain.getArg(0) as? Int ?: -1
                args[0] = if (position < 0) position else combined.remapPosition(position)
                val returned = chain.proceed(args)
                if (combined.items.isEmpty()) {
                    val source = agencyField.get(host)
                    current.waitingForFirst = source != null && dataSize.invoke(source) == 0
                    refill(host, current)
                }
                returned
            }
        } catch (error: Throwable) {
            LogUtil.error("信息流内容上游过滤安装失败 | pkg=$pkg", error)
        }
    }
}
