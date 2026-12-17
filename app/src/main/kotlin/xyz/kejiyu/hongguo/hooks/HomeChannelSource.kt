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
    private val channels = LinkedHashMap<String, HomeChannel>()
    private val rendered = WeakHashMap<Activity, String>()
    @Volatile private var landingSignature: String? = null
    private val originalModel = ThreadLocal<Any>()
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

    private fun plan(titles: List<String>, selected: Int): HomeChannelPlan {
        val found = HomeChannelPolicy.discover(titles, emptyList<Any>()).filterNotNull()
        synchronized(channels) { found.forEach { channels[it.key] = it } }
        Hooks.initializeHomeChannelSelection(found)
        return HomeChannelPolicy.plan(titles, emptyList<Any>(), Hooks.gHiddenHomeChannels,
            Hooks.gMasterOn && Hooks.gHomeChannelsIndividual, selected)
    }

    fun choices(): List<HomeChannel> = synchronized(channels) { channels.values.toList() }

    private fun copyModel(model: Any): Any {
        val items = value(model, "bookMallTabDataList") as? List<*> ?: return model
        val titles = items.map { item -> (item?.let { value(it, "tabName") } as? String) ?: return model }
        val selected = (value(model, "selectIndex") as? Number)?.toInt() ?: return model
        val plan = plan(titles, selected)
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
        val plan = plan(titles, selected)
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

    fun refresh(header: View) {
        if (Looper.myLooper() != Looper.getMainLooper()) return
        val host = activity(header.context) ?: return
        if (!rendered.containsKey(host)) landingSignature?.let { rendered[host] = it }
        refresh(host)
    }

    fun refresh(host: Activity) {
        if (editing || Looper.myLooper() != Looper.getMainLooper()) return
        val previous = rendered[host] ?: return
        if (previous == signature() || host.isFinishing || host.isDestroyed || !pending.add(host)) return
        val owner = WeakReference(host)
        main.postDelayed({
            val target = owner.get() ?: return@postDelayed
            pending.remove(target)
            if (editing || target.isFinishing || target.isDestroyed || rendered[target] == null || rendered[target] == signature()) return@postDelayed
            runCatching { target.recreate() }.onSuccess {
                rendered.remove(target)
                landingSignature = null
                LogUtil.info("首页频道设置变更，已重建首页分页")
            }.onFailure { LogUtil.error("首页频道重建失败，下次进入生效", it) }
        }, 500L)
    }

    fun install(module: MainHook, loader: ClassLoader) {
        val oversea = Hooks.gPkg == TargetNames.OVERSEA_PACKAGE
        val builders = listOf(
            "com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment" to if (oversea) "Mh" else "wj",
            "com.dragon.read.component.biz.impl.NewVideoMallFragment" to if (oversea) "Kh" else "pj",
        )
        for ((index, target) in builders.withIndex()) {
            runCatching {
                val owner = Class.forName(target.first, false, loader)
                val method = owner.declaredMethods.single { it.name == target.second && !Modifier.isStatic(it.modifiers) &&
                    it.returnType == Void.TYPE && it.parameterTypes.map { p -> p.name } == listOf(TAB_DATA) }
                module.hook(method).setId("homeChannelSource_$index").setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { chain ->
                        val model = chain.args.firstOrNull() ?: return@Hooker chain.proceed()
                        val filtered = runCatching { copyModel(model) }.getOrElse {
                            LogUtil.error("首页在线频道过滤失败，保留原始数据", it)
                            model
                        }
                        val previous = originalModel.get()
                        if (filtered !== model) originalModel.set(model) else originalModel.remove()
                        try {
                            val result = if (filtered === model) chain.proceed() else chain.proceed(arrayOf(filtered))
                            chain.thisObject?.let(::mark)
                            result
                        } finally {
                            if (previous == null) originalModel.remove() else originalModel.set(previous)
                        }
                    })
                LogUtil.info("首页在线频道数据源已安装 | ${owner.name}.${method.name}")
            }.onFailure { LogUtil.error("首页在线频道过滤安装失败 | ${target.first}", it) }
        }
        val helpers = if (oversea) listOf("vu4.k2", "ww4.a", "ww4.b", "ww4.t", "ww4.u") else {
            listOf("VideoFeedLandingCacheHelperV2", "a", "b", "e").map {
                "com.dragon.read.component.shortvideo.impl.landingcache.$it"
            } + listOf("i55.l2", "l75.j")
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
