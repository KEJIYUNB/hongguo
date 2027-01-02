package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import io.github.libxposed.api.XposedInterface
import java.lang.ref.WeakReference
import java.lang.reflect.Modifier
import xyz.kejiyu.hongguo.LogUtil
import xyz.kejiyu.hongguo.MainHook

internal object StartupNavigation {
    private const val MAIN = "com.dragon.read.pages.main.MainFragmentActivity"
    private const val TYPE = "com.dragon.read.rpc.model.BottomTabBarItemType"
    private val installed = java.util.concurrent.ConcurrentHashMap.newKeySet<ClassLoader>()
    @Volatile private var owner: WeakReference<Activity>? = null
    @Volatile private var launchObserved = false
    @Volatile private var began = false
    @Volatile private var eligible = true
    @Volatile private var bottomPending = true
    @Volatile private var channelPending = true
    @Volatile private var snapshot: StartupDestination? = null
    private val choosing = ThreadLocal<Activity>()
    @Volatile private var pageCommitted = false

    internal fun settings(context: Context? = null): StartupDestination? {
        if (snapshot != null) return snapshot
        if (Hooks.gPrefs == null) {
            val app = context ?: runCatching {
                Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
            }.getOrNull() ?: return null
            Hooks.initPrefs(app)
        }
        if (Hooks.gPrefs == null) return null
        if (Hooks.gMasterOn) StartupDestinationStore.ensureDestinationVisible()
        return StartupDestinationStore.value.copy(mode = if (Hooks.gMasterOn) StartupDestinationStore.value.mode
            else StartupDestinationMode.NONE).also { snapshot = it }
    }

    internal fun plainLaunch(intent: Intent?): Boolean = intent != null && intent.data == null &&
        intent.action != Intent.ACTION_VIEW && intent.action != Intent.ACTION_SEND &&
        intent.action != Intent.ACTION_SEND_MULTIPLE && intent.getStringExtra("tabName").isNullOrEmpty() &&
        !intent.hasExtra("open_left_drawer") && !intent.hasExtra("last_watch_video_data") &&
        !intent.hasExtra("intent_key_retain_to_short_series") &&
        (intent.action == null || intent.action == Intent.ACTION_MAIN)

    private fun eligibleLaunch(intent: Intent?, restored: Boolean): Boolean = plainLaunch(intent) &&
        (!restored || intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER))

    private fun supported(): Boolean = Hooks.gPkg == "com.phoenix.read" &&
        (Hooks.gTargetVersionCode == CnHost.CODE || Hooks.gTargetVersionCode == 63599L) ||
        Hooks.gPkg == TargetNames.OVERSEA_PACKAGE && Hooks.gTargetVersionCode == 74332L

    internal fun observeLaunch(activity: Activity, restored: Boolean) {
        if (launchObserved) return
        settings(activity.applicationContext)
        launchObserved = true
        eligible = supported() && eligibleLaunch(activity.intent, restored)
        LogUtil.info("启动界面来源 | activity=${activity.javaClass.name} | action=${activity.intent?.action} | restored=$restored | eligible=$eligible | mode=${snapshot?.mode}")
        if (!eligible) cancel("非普通冷启动")
    }

    internal fun begin(activity: Activity, restored: Boolean) {
        if (began) return
        if (!launchObserved) observeLaunch(activity, restored)
        began = true
        owner = WeakReference(activity)
        settings(activity.applicationContext)
        eligible = supported() && eligible && eligibleLaunch(activity.intent, restored)
        LogUtil.info("启动界面接管 | eligible=$eligible | mode=${snapshot?.mode} | bottom=${snapshot?.bottomKey} | channel=${snapshot?.channelTitle}")
        if (!eligible) cancel("主页启动条件不满足")
    }

    private fun beginLegacy(activity: Activity, restored: Boolean) {
        if (began) return
        if (!launchObserved) observeLaunch(activity, restored)
        began = true
        owner = WeakReference(activity)
        settings(activity.applicationContext)
        eligible = supported() && eligible
        LogUtil.info("启动界面接管 | eligible=$eligible | mode=${snapshot?.mode} | bottom=${snapshot?.bottomKey} | channel=${snapshot?.channelTitle} | legacy=63599")
        if (!eligible) cancel("主页启动条件不满足")
    }

    internal fun incoming(activity: Activity, intent: Intent?) {
        if (!began || owner?.get() !== activity) return
        val splash = intent?.getBooleanExtra("start_main_form_splash", false) == true ||
            intent?.getBooleanExtra("start_main_form_splash_new_user", false) == true
        val launcher = intent?.action == Intent.ACTION_MAIN && intent.hasCategory(Intent.CATEGORY_LAUNCHER)
        if ((splash || launcher) && plainLaunch(intent)) {
            LogUtil.info("启动界面保留原生交接 | splash=$splash | launcher=$launcher | mode=${snapshot?.mode}")
        } else {
            LogUtil.info("启动界面收到跳转 | action=${intent?.action} | hasData=${intent?.data != null} | tab=${intent?.getStringExtra("tabName")}")
            cancel("新的主动跳转")
        }
    }

    internal fun cancel(reason: String = "主动取消") {
        if (bottomPending || channelPending) {
            LogUtil.info("启动界面选择结束 | reason=$reason | committed=$pageCommitted")
        }
        bottomPending = false
        channelPending = false
    }

    private fun field(owner: Any, name: String): Any? = generateSequence(owner.javaClass) { it.superclass }
        .mapNotNull { runCatching { it.getDeclaredField(name).apply { isAccessible = true } }.getOrNull() }
        .firstOrNull()?.get(owner)

    private fun bottomBar(activity: Activity): ViewGroup? {
        val name = when {
            Hooks.gPkg == TargetNames.OVERSEA_PACKAGE -> "p"
            Hooks.gTargetVersionCode == 63599L -> "E"
            else -> "s"
        }
        return field(activity, name) as? ViewGroup
    }

    internal fun nativeTarget(activity: Activity, fallback: Any?): Any? {
        val config = settings(activity) ?: return fallback
        if (!eligible || !bottomPending || !Hooks.gMasterOn || owner?.get() !== activity) return fallback
        val key = when (config.mode) {
            StartupDestinationMode.BOTTOM -> config.bottomKey
            StartupDestinationMode.CHANNEL -> "type:VideoSeriesFeedTab"
            StartupDestinationMode.NONE -> return fallback
        }
        val oversea = Hooks.gPkg == TargetNames.OVERSEA_PACKAGE
        val bar = bottomBar(activity)
        val buttons = bar?.javaClass?.getMethod("getTabButtonList")?.invoke(bar) as? List<*> ?: emptyList<Any>()
        val byTitle = key.startsWith("title:")
        val seen = java.util.IdentityHashMap<View, Any>()
        val entries = buttons.filterNotNull().mapNotNull { button ->
            val contract = generateSequence(button.javaClass) { it.superclass }.flatMap { it.interfaces.asSequence() }
                .distinct().singleOrNull { type -> type.methods.any { it.parameterCount == 0 && it.returnType.name == TYPE } }
            val methods = (contract?.methods ?: button.javaClass.methods)
                .filter { !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 }
            val type = methods.singleOrNull { it.returnType.name == TYPE } ?: return@mapNotNull null
            val tabType = type
                .apply { isAccessible = true }.invoke(button) as? Enum<*> ?: return@mapNotNull null
            val view = runCatching {
                button.javaClass.getMethod("getView").apply { isAccessible = true }.invoke(button) as? View
            }.getOrNull() ?: return@mapNotNull null
            if (bar == null || view.parent !== bar) return@mapNotNull null
            val previous = seen.put(view, button)
            if (previous === button) return@mapNotNull null
            if (previous != null) return fallback
            val title = if (byTitle) BottomTabControls.buttonTitle(bar, button, methods) else ""
            tabType to title
        }
        if (byTitle) {
            val title = key.removePrefix("title:").trim()
            if (title.isEmpty()) return fallback
            return entries.singleOrNull { it.second == title }?.first ?: fallback
        }
        val available = if (buttons.isNotEmpty()) entries.map { it.first } else {
            val registry = Class.forName("com.dragon.read.pages.main." + if (oversea) "q4" else "u5",
                true, activity.javaClass.classLoader)
            val list = registry.getDeclaredField("e").apply { isAccessible = true }
            if (!Modifier.isStatic(list.modifiers) || !List::class.java.isAssignableFrom(list.type)) return fallback
            (list.get(null) as? List<*>)?.filterIsInstance<Enum<*>>()?.filter { it.declaringJavaClass.name == TYPE }
                ?: return fallback
        }
        if (key == "home") {
            return available.singleOrNull { it.name == "VideoSeriesFeedTab" }
                ?: available.singleOrNull { it.name == "BookStore" } ?: fallback
        }
        return available.singleOrNull { key == "type:${it.name}" } ?: fallback
    }

    internal fun channelIndex(titles: List<String>, native: Int, allowed: List<Int>, cache: Boolean): Int {
        val config = settings() ?: return native
        if (!Hooks.gMasterOn || !eligible || !channelPending || config.mode != StartupDestinationMode.CHANNEL ||
            !began && (!cache || !launchObserved)) return native
        val title = config.channelKey.takeIf { it.startsWith("title:") }?.removePrefix("title:")
            ?: config.channelTitle
        val matches = titles.indices.filter { titles[it].trim() == title.trim() && it in allowed }
        val chosen = matches.singleOrNull()
        LogUtil.info("启动顶部频道选择 | target=$title | cache=$cache | selected=$chosen | native=$native")
        return chosen ?: native
    }

    internal fun owns(fragment: Any?): Boolean = began && fragment != null && runCatching {
        fragment.javaClass.getMethod("getActivity").invoke(fragment) === owner?.get()
    }.getOrDefault(false)

    internal fun selectingChannel(fragment: Any?): Boolean = Hooks.gMasterOn && eligible && channelPending &&
        snapshot?.mode == StartupDestinationMode.CHANNEL && !snapshot?.channelKey.isNullOrBlank() && owns(fragment)

    internal fun confirmChannel(fragment: Any, titles: List<String>, tab: Int, pager: Int, cache: Boolean) {
        if (!owns(fragment) || tab != pager || tab !in titles.indices) return
        val expected = channelIndex(titles, -1, titles.indices.toList(), cache)
        if (expected < 0 || expected != tab) return
        LogUtil.info("启动频道原生选中已核对 | channel=${titles[tab]} | index=$tab | cache=$cache")
        if (!cache) channelPending = false
    }

    internal fun touch(activity: Activity, event: MotionEvent) {
        if (activity !== owner?.get() || event.actionMasked != MotionEvent.ACTION_DOWN) return
        if (HomeChannelSource.touchedChannel(event)) {
            cancel("用户选择顶部频道")
            return
        }
        val bar = bottomBar(activity) ?: return
        val rect = android.graphics.Rect()
        if (bar.isShown && bar.getGlobalVisibleRect(rect) && rect.contains(event.rawX.toInt(), event.rawY.toInt())) {
            cancel("用户选择底部导航")
        }
    }

    private fun applyLegacyChannel(tab: View, pager: Any?, titles: List<String>) {
        if (!channelPending) return
        val config = settings() ?: return
        if (!eligible || !Hooks.gMasterOn || config.mode != StartupDestinationMode.CHANNEL) return
        val current = runCatching {
            tab.javaClass.getMethod("getCurrentTab").invoke(tab) as? Int
        }.getOrNull() ?: 0
        val chosen = channelIndex(titles, current, titles.indices.toList(), false)
        if (chosen !in titles.indices) return
        if (chosen != current) {
            runCatching {
                pager?.javaClass?.getMethod("setCurrentItem", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
                    ?.invoke(pager, chosen, false)
                    ?: pager?.javaClass?.getMethod("setCurrentItem", Int::class.javaPrimitiveType)?.invoke(pager, chosen)
            }.onFailure { LogUtil.warn("启动顶部频道分页设置失败 | error=${it.javaClass.simpleName}") }
            runCatching {
                tab.javaClass.getMethod("setCurrentTab", Int::class.javaPrimitiveType).invoke(tab, chosen)
            }.onFailure { LogUtil.warn("启动顶部频道标签设置失败 | error=${it.javaClass.simpleName}") }
            LogUtil.info("启动顶部频道已选择 | target=${config.channelTitle} | index=$chosen | native=$current")
        }
        channelPending = false
    }

    private fun installLegacy63599(module: MainHook, loader: ClassLoader, pkg: String) {
        val main = Class.forName(MAIN, false, loader)
        val navigate = main.declaredMethods.single {
            it.name == "a" && it.returnType == Void.TYPE &&
                it.parameterTypes.map { parameter -> parameter.name } == listOf(TYPE, "boolean", "boolean", "java.lang.String")
        }
        val onCreate = main.getDeclaredMethod("onCreate", Bundle::class.java)
        for ((index, lifecycle) in android.app.Instrumentation::class.java.declaredMethods.filter {
            it.name == "callActivityOnCreate" && it.parameterTypes.firstOrNull() == Activity::class.java
        }.withIndex()) {
            module.hook(lifecycle).setId("startupDestinationLaunch63599_$index")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    val activity = chain.args.firstOrNull() as? Activity
                    if (activity?.packageName == pkg) runCatching {
                        observeLaunch(activity, chain.args.getOrNull(1) != null)
                    }.onFailure { cancel(); LogUtil.error("启动来源无法确认，保留原生页面", it) }
                    chain.proceed()
                })
        }
        module.hook(onCreate).setId("startupDestinationMainCreate63599")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                val activity = chain.thisObject as? Activity ?: return@Hooker chain.proceed()
                runCatching { beginLegacy(activity, chain.args.firstOrNull() != null) }
                    .onFailure { cancel("主页创建识别失败"); LogUtil.error("启动界面主页创建失败", it) }
                val previous = choosing.get()
                choosing.set(activity)
                try { chain.proceed() } finally {
                    if (previous == null) choosing.remove() else choosing.set(previous)
                }
            })
        module.hook(navigate).setId("startupDestinationNavigate63599")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                val activity = chain.thisObject as? Activity
                if (activity != null && owner?.get() === activity && !bottomPending &&
                    (chain.args.firstOrNull() as? Enum<*>)?.name != "VideoSeriesFeedTab") cancel("原生切换离开首页")
                if (activity == null || owner?.get() !== activity || !bottomPending || !eligible ||
                    !Hooks.gMasterOn || settings(activity)?.mode.let { it == null || it == StartupDestinationMode.NONE }) {
                    return@Hooker chain.proceed()
                }
                val target = runCatching { nativeTarget(activity, null) }.onFailure {
                    LogUtil.warn("启动底栏读取失败，保留原生导航 | error=${it.javaClass.simpleName}")
                }.getOrNull()
                if (target == null) {
                    cancel("启动目标不可用，保留原生导航")
                    return@Hooker chain.proceed()
                }
                val args = chain.args.toTypedArray()
                args[0] = target
                LogUtil.info("启动默认界面已交给原生导航 | target=$target | reason=${chain.args.getOrNull(3)} | eligible=$eligible | mode=${snapshot?.mode}")
                bottomPending = false
                pageCommitted = true
                val result = chain.proceed(args)
                val current = runCatching { field(activity, "b") as? Enum<*> }.getOrNull()
                LogUtil.info("启动底栏导航返回 | target=$target | current=${current?.name} | matched=${current === target}")
                result
            })
        runCatching {
            val tabClass = Class.forName("com.dragon.read.widget.tab.SlidingTabLayout", false, loader)
            val tabMethods = tabClass.declaredMethods.filter {
                it.returnType == Void.TYPE && it.parameterCount in 2..4 &&
                    it.parameterTypes[0].name == "androidx.viewpager.widget.ViewPager" &&
                    it.parameterTypes[1] == List::class.java
            }
            for ((index, method) in tabMethods.withIndex()) {
                module.hook(method).setId("startupChannelLegacy63599_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                        val result = chain.proceed()
                        runCatching {
                            val raw = chain.getArg(1) as? List<*> ?: return@runCatching
                            val titles = raw.map { it as? String ?: return@map null }
                            if (titles.size >= 2 && titles.none { it == null }) {
                                applyLegacyChannel(chain.thisObject as View, chain.getArg(0), titles.filterNotNull())
                            }
                        }.onFailure { LogUtil.warn("启动顶部频道选择失败 | error=${it.javaClass.simpleName}") }
                        result
                    })
            }
            LogUtil.info("启动顶部频道监听已安装 | methods=${tabMethods.map { it.name + "/" + it.parameterCount }}")
        }.onFailure { LogUtil.warn("启动顶部频道监听安装失败 | error=${it.javaClass.simpleName}") }
        module.hook(main.getDeclaredMethod("onNewIntent", Intent::class.java)).setId("startupDestinationNewIntent63599")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                (chain.thisObject as? Activity)?.let { incoming(it, chain.args.firstOrNull() as? Intent) }
                chain.proceed()
            })
        module.hook(Activity::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java))
            .setId("startupDestinationUserNavigation63599")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                val activity = chain.thisObject as? Activity
                val event = chain.args.firstOrNull() as? MotionEvent
                if (activity != null && event != null) touch(activity, event)
                chain.proceed()
            })
        module.hook(main.getDeclaredMethod("onPause")).setId("startupDestinationBackground63599")
            .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                if (chain.thisObject === owner?.get() && pageCommitted) cancel("主页进入后台")
                chain.proceed()
            })
        for (caller in listOf(onCreate, navigate, main.getDeclaredMethod("onNewIntent", Intent::class.java))) {
            runCatching { if (!module.deoptimize(caller)) LogUtil.warn("启动导航调用方去优化未生效 | method=${caller.name}") }
        }
        LogUtil.info("启动默认界面监听已安装 | package=$pkg | legacy=63599")
    }

    fun install(module: MainHook, loader: ClassLoader, pkg: String, process: String) {
        if (pkg != process || !installed.add(loader)) return
        val mainClass = runCatching { Class.forName(MAIN, false, loader) }.getOrNull()
        val modernBinding = mainClass?.declaredMethods?.firstOrNull {
            !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE && it.parameterCount == 2 &&
                it.parameterTypes.map { parameter -> parameter.simpleName } == listOf("BottomTabBarLayout", "boolean")
        }?.name
        if (pkg == TargetNames.CN_PACKAGE && mainClass != null && modernBinding == null) {
            if (Hooks.gTargetVersionCode < 0L) {
                Hooks.gTargetVersionCode = 63599L
            }
            runCatching { installLegacy63599(module, loader, pkg) }.onFailure {
                cancel()
                LogUtil.error("启动默认界面适配未安装，保留原生行为", it)
            }
            return
        }
        runCatching {
            val main = Class.forName(MAIN, false, loader)
            val oversea = pkg == TargetNames.OVERSEA_PACKAGE
            val latestBinding = modernBinding == "e2"
            val bottomBar = Class.forName("com.dragon.read.widget.BottomTabBarLayout", false, loader)
            val boolType = Boolean::class.javaPrimitiveType
            val bindBottom = main.declaredMethods.singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE && it.parameterCount == 2 &&
                    it.parameterTypes[0].name == bottomBar.name && it.parameterTypes[1] == boolType
            } ?: main.getDeclaredMethod(if (oversea) "X1" else modernBinding ?: "k2", bottomBar, boolType)
            val initialize = main.declaredMethods.singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE && it.parameterCount == 1 &&
                    it.parameterTypes[0] == Bundle::class.java && !it.name.startsWith("on")
            } ?: main.getDeclaredMethod(if (oversea) "z1" else if (latestBinding) "F1" else "L1", Bundle::class.java)
            val chooser = main.declaredMethods.singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.parameterCount == 0 && it.returnType.name == TYPE
            } ?: main.declaredMethods.single { it.name == (if (oversea) "S1" else if (latestBinding) "Z1" else "f2") && it.parameterCount == 0 && it.returnType.name == TYPE }
            require(chooser.returnType.name == TYPE && !Modifier.isStatic(chooser.modifiers))
            val navigation = main.declaredMethods.singleOrNull {
                !Modifier.isStatic(it.modifiers) && it.returnType == Void.TYPE && it.parameterCount >= 5 &&
                    it.parameterTypes[0].name == TYPE && it.parameterTypes[1] == boolType && it.parameterTypes[2] == boolType &&
                    it.parameterTypes[3].name == "java.lang.String" &&
                    it.parameterTypes.drop(4).all { parameter -> parameter == boolType }
            } ?: main.declaredMethods.single { it.name == if (oversea) "s2" else "G2" }
            require(navigation.parameterTypes.map { it.name } == listOf(TYPE, "boolean", "boolean", "java.lang.String") +
                if (oversea) listOf("boolean") else listOf("boolean", "boolean"))
            for ((index, lifecycle) in android.app.Instrumentation::class.java.declaredMethods.filter {
                it.name == "callActivityOnCreate" && it.parameterTypes.firstOrNull() == Activity::class.java
            }.withIndex()) {
                module.hook(lifecycle).setId("startupDestinationLaunch_$index")
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                        val activity = chain.args.firstOrNull() as? Activity
                        if (activity?.packageName == pkg) runCatching {
                            observeLaunch(activity, chain.args.getOrNull(1) != null)
                        }.onFailure { cancel(); LogUtil.error("启动来源无法确认，保留原生页面", it) }
                        chain.proceed()
                    })
            }
            module.hook(main.getDeclaredMethod("onCreate", Bundle::class.java)).setId("startupDestinationMainCreate")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    val activity = chain.thisObject as? Activity ?: return@Hooker chain.proceed()
                    runCatching { begin(activity, chain.args.firstOrNull() != null) }
                        .onFailure { cancel("主页创建识别失败"); LogUtil.error("启动界面主页创建失败", it) }
                    val previous = choosing.get()
                    choosing.set(activity)
                    try { chain.proceed() } finally {
                        if (previous == null) choosing.remove() else choosing.set(previous)
                    }
                })
            module.hook(bindBottom).setId("startupDestinationBottomBinding")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    val activity = chain.thisObject as? Activity
                    if (activity == null || owner?.get() !== activity || !bottomPending || chain.args.getOrNull(1) != true) {
                        return@Hooker chain.proceed()
                    }
                    val previous = choosing.get()
                    choosing.set(activity)
                    try { chain.proceed() } finally {
                        if (previous == null) choosing.remove() else choosing.set(previous)
                    }
                })
            module.hook(initialize).setId("startupDestinationInitialize")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    val activity = chain.thisObject as? Activity ?: return@Hooker chain.proceed()
                    runCatching { begin(activity, chain.args.firstOrNull() != null) }
                        .onFailure { cancel(); LogUtil.error("启动界面初始化失败，保留原生导航", it) }
                    val previous = choosing.get()
                    choosing.set(activity)
                    try { chain.proceed() } finally {
                        if (previous == null) choosing.remove() else choosing.set(previous)
                    }
                })
            module.hook(chooser).setId("startupDestinationChooser")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    val original = chain.proceed()
                    val activity = chain.thisObject as? Activity
                    if (activity == null || choosing.get() !== activity) original else runCatching {
                        nativeTarget(activity, original)
                    }.getOrElse { LogUtil.error("启动底部页面不可用，使用红果默认页面", it); original }
                })
            module.hook(navigation).setId("startupDestinationNavigate")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    val activity = chain.thisObject as? Activity
                    if (activity != null && owner?.get() === activity && !bottomPending &&
                        (chain.args.firstOrNull() as? Enum<*>)?.name != "VideoSeriesFeedTab") cancel("原生切换离开首页")
                    if (activity == null || owner?.get() !== activity || !bottomPending || !eligible ||
                        !Hooks.gMasterOn || settings(activity)?.mode.let { it == null || it == StartupDestinationMode.NONE }) {
                        return@Hooker chain.proceed()
                    }
                    val target = runCatching { nativeTarget(activity, null) }.onFailure {
                        LogUtil.warn("启动底栏读取失败，保留原生导航 | error=${it.javaClass.simpleName}")
                    }.getOrNull()
                    if (target == null) {
                        cancel("启动目标不可用，保留原生导航")
                        return@Hooker chain.proceed()
                    }
                    bottomPending = false
                    pageCommitted = true
                    val args = chain.args.toTypedArray()
                    args[0] = target
                    LogUtil.info("启动默认界面已交给原生导航 | target=$target | reason=${chain.args.getOrNull(3)} | eligible=$eligible | mode=${snapshot?.mode}")
                    val result = chain.proceed(args)
                    val current = runCatching { field(activity, if (oversea) "c" else "d") as? Enum<*> }.getOrNull()
                    LogUtil.info("启动底栏导航返回 | target=$target | current=${current?.name} | matched=${current === target}")
                    result
                })
            module.hook(main.getDeclaredMethod("onNewIntent", Intent::class.java)).setId("startupDestinationNewIntent")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    (chain.thisObject as? Activity)?.let { incoming(it, chain.args.firstOrNull() as? Intent) }
                    chain.proceed()
                })
            val dispatch = Activity::class.java.getDeclaredMethod("dispatchTouchEvent", MotionEvent::class.java)
            module.hook(dispatch).setId("startupDestinationUserNavigation")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    val activity = chain.thisObject as? Activity
                    val event = chain.args.firstOrNull() as? MotionEvent
                    if (activity != null && event != null) touch(activity, event)
                    chain.proceed()
                })
            module.hook(main.getDeclaredMethod("onPause")).setId("startupDestinationBackground")
                .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE).intercept(XposedInterface.Hooker { chain ->
                    if (chain.thisObject === owner?.get() && pageCommitted) cancel("主页进入后台")
                    chain.proceed()
                })
            for (caller in listOf(main.getDeclaredMethod("onCreate", Bundle::class.java), initialize,
                bindBottom, main.getDeclaredMethod("onNewIntent", Intent::class.java))) {
                runCatching {
                    if (!module.deoptimize(caller)) LogUtil.warn("启动导航调用方去优化未生效 | method=${caller.name}")
                }.onFailure {
                    LogUtil.warn("启动导航调用方去优化未完成 | method=${caller.name} | error=${it.javaClass.simpleName}")
                }
            }
            HomeChannelSource.install(module, loader)
            LogUtil.info("启动默认界面监听已安装 | package=$pkg | bind=${bindBottom.name} | initialize=${initialize.name} | chooser=${chooser.name} | navigation=${navigation.name}")
        }.onFailure { cancel(); LogUtil.error("启动默认界面适配未安装，保留原生行为", it) }
    }
}
