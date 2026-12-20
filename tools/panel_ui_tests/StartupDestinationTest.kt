package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.Intent
import android.os.Bundle
import android.view.View
import android.view.ViewGroup
import android.widget.RadioButton
import com.dragon.read.model.BookMallDefaultTabData
import com.dragon.read.model.Channel
import com.dragon.read.pages.main.MainFragmentActivity
import com.dragon.read.rpc.model.BottomTabBarItemType
import com.dragon.read.widget.BottomTabBarLayout
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class StartupDestinationTest {
    private val controller = Robolectric.buildActivity(MainFragmentActivity::class.java).setup()
    private val activity = controller.get()
    private val prefs get() = activity.getSharedPreferences("startup-test", 0)

    private fun state(name: String, value: Any?) {
        StartupNavigation.javaClass.getDeclaredField(name).apply { isAccessible = true }.set(StartupNavigation, value)
    }

    @Before fun reset() {
        com.dragon.read.pages.main.u5.e.clear()
        com.dragon.read.pages.main.q4.e.clear()
        prefs.edit().clear().commit()
        Hooks.gMasterOn = true
        Hooks.gPrefs = prefs
        Hooks.gHomeChannelsIndividual = false
        Hooks.gHiddenHomeChannels = emptySet()
        Hooks.gHiddenBottomTabs = emptySet()
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 75117L
        StartupDestinationStore.load(prefs)
        for (name in listOf("began", "launchObserved", "pageCommitted")) state(name, false)
        for (name in listOf("bottomPending", "channelPending", "eligible")) state(name, true)
        state("snapshot", null)
        state("owner", null)
        activity.intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
    }

    @After fun close() {
        ShadowDialog.getLatestDialog()?.dismiss()
        StartupNavigation.cancel()
        controller.pause().stop().destroy()
    }

    private fun configure(mode: StartupDestinationMode, key: String, label: String) {
        StartupDestinationStore.choose(prefs, mode, key, label)
        StartupDestinationStore.enable(prefs, mode, true)
    }

    private fun start() {
        StartupNavigation.observeLaunch(activity, false)
        StartupNavigation.begin(activity, false)
    }

    private fun call(module: MainHook, method: Method, owner: Any, args: List<Any?>,
        original: (Array<Any?>) -> Any?): Any? {
        return module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = owner
            override val args = args
            override fun proceed() = original(args.toTypedArray())
            override fun proceed(args: Array<Any?>) = original(args)
        })
    }

    @Test fun modesAreExclusivePersistentAndRememberBothSelections() {
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        assertEquals(StartupDestinationMode.CHANNEL, StartupDestinationStore.value.mode)
        StartupDestinationStore.enable(prefs, StartupDestinationMode.BOTTOM, false)
        assertEquals(StartupDestinationMode.CHANNEL, StartupDestinationStore.value.mode)
        StartupDestinationStore.load(prefs)
        assertEquals("type:MyProfile", StartupDestinationStore.value.bottomKey)
        assertEquals("title:找剧", StartupDestinationStore.value.channelKey)
        StartupDestinationStore.enable(prefs, StartupDestinationMode.BOTTOM, true)
        assertEquals(StartupDestinationMode.BOTTOM, StartupDestinationStore.value.mode)
        StartupDestinationStore.enable(prefs, StartupDestinationMode.BOTTOM, false)
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
        StartupDestinationStore.load(prefs)
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
    }

    @Test fun invalidPersistedModeDoesNotEnableAnything() {
        prefs.edit().putString("startup_destination_mode", "BOTH").commit()
        StartupDestinationStore.load(prefs)
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
    }

    @Test fun externalLaunchAndRestorationAreNotReplaced() {
        assertTrue(StartupNavigation.plainLaunch(activity.intent))
        for (intent in listOf(Intent(Intent.ACTION_VIEW), Intent(Intent.ACTION_SEND),
            Intent().setData(android.net.Uri.parse("hongguo://series/1")),
            Intent().putExtra("tabName", "mine"), Intent().putExtra("last_watch_video_data", "video"))) {
            assertFalse(StartupNavigation.plainLaunch(intent))
        }
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        activity.intent = Intent()
        StartupNavigation.begin(activity, true)
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
    }

    @Test fun coldCacheAndFirstOnlineSelectChannelThenStopWithoutPullingUserBack() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        val titles = listOf("推荐", "漫剧", "找剧")
        assertEquals(0, StartupNavigation.channelIndex(titles, 0, listOf(0, 1, 2), true))
        StartupNavigation.observeLaunch(activity, false)
        assertEquals(2, StartupNavigation.channelIndex(titles, 0, listOf(0, 1, 2), true))
        StartupNavigation.begin(activity, false)
        assertEquals(2, StartupNavigation.channelIndex(titles, 0, listOf(0, 1, 2), false))
        val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        StartupNavigation.confirmChannel(fragment, listOf("推荐", "漫剧", "找剧"), 2, 2, false)
        assertEquals(0, StartupNavigation.channelIndex(titles, 0, listOf(0, 1, 2), false))
        assertEquals(0, StartupNavigation.channelIndex(titles, 0, listOf(0, 1, 2), true))
    }

    @Test fun missingHiddenAmbiguousAndDisabledChannelsKeepNativeSelection() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        start()
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0), false))
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧", "找剧"), 0, listOf(0, 1, 2), false))
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐"), 0, listOf(0), false))
        Hooks.gMasterOn = false
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
    }

    @Test fun settingsChangedAfterStartupWaitForNextColdStart() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        start()
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        assertEquals(1, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
        StartupNavigation.cancel()
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
    }

    @Test fun bottomUsesAttachedBusinessIdentityRatherThanOrdinal() {
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        val bar = BottomTabBarLayout(activity)
        bar.add(BottomTabBarItemType.LuckyBenefit, "福利")
        bar.add(BottomTabBarItemType.MyProfile, "我的")
        activity.s = bar
        activity.p = bar
        activity.setContentView(bar)
        start()
        assertEquals(BottomTabBarItemType.MyProfile, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
        bar.removeViewAt(1)
        assertEquals(BottomTabBarItemType.BookStore, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
    }

    @Test fun actualOnlineHookCopiesIndexAndPreservesOriginalAndFilterMapping() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        start()
        Hooks.gHomeChannelsIndividual = true
        Hooks.gHiddenHomeChannels = setOf("title:漫剧")
        val module = MainHook()
        HomeChannelSource.javaClass.getDeclaredField("installed").apply { isAccessible = true }
            .let { (it.get(HomeChannelSource) as MutableMap<*, *>).clear() }
        HomeChannelSource.install(module, javaClass.classLoader)
        val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        val method = fragment.javaClass.getDeclaredMethod("Hj", BookMallDefaultTabData::class.java)
        val original = BookMallDefaultTabData().apply {
            bookMallTabDataList = listOf(Channel("推荐", 10), Channel("漫剧", 20), Channel("找剧", 30))
            selectIndex = 0
        }
        var passed: BookMallDefaultTabData? = null
        call(module, method, fragment, listOf(original)) { args -> passed = args[0] as BookMallDefaultTabData; null }
        assertEquals(1, passed!!.selectIndex)
        assertEquals(listOf("推荐", "找剧"), passed!!.bookMallTabDataList.map { (it as Channel).tabName })
        assertEquals(0, original.selectIndex)
        assertEquals(3, original.bookMallTabDataList.size)
        StartupNavigation.confirmChannel(fragment, listOf("推荐", "找剧"), 1, 1, false)
        call(module, method, fragment, listOf(original)) { args -> passed = args[0] as BookMallDefaultTabData; null }
        assertEquals(0, passed!!.selectIndex)
    }

    @Test fun realInstallerKeepsDefaultNavigationOneShotInBothEditions() {
        for (oversea in listOf(false, true)) {
            reset()
            Hooks.gPkg = if (oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            Hooks.gTargetVersionCode = if (oversea) 74332L else 75117L
            configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
            val bar = BottomTabBarLayout(activity)
            bar.add(BottomTabBarItemType.MyProfile, "我的")
            activity.s = bar
            activity.p = bar
            activity.setContentView(bar)
            StartupNavigation.javaClass.getDeclaredField("installed").apply { isAccessible = true }
                .let { (it.get(StartupNavigation) as MutableSet<*>).clear() }
            val module = MainHook()
            StartupNavigation.install(module, javaClass.classLoader, Hooks.gPkg, Hooks.gPkg)
            val initialize = activity.javaClass.getDeclaredMethod(if (oversea) "z1" else "L1", Bundle::class.java)
            val chooser = activity.javaClass.declaredMethods.single { it.name == (if (oversea) "S1" else "f2") && it.parameterCount == 0 && it.returnType == BottomTabBarItemType::class.java }
            val navigation = activity.javaClass.declaredMethods.single { it.name == if (oversea) "s2" else "G2" }
            val args = if (oversea) listOf(BottomTabBarItemType.BookStore, false, false, "default", false)
                else listOf(BottomTabBarItemType.BookStore, false, false, "default", false, false)
            var selected: Any? = null
            var originalCalls = 0
            call(module, initialize, activity, listOf(null)) {
                assertEquals(BottomTabBarItemType.MyProfile, call(module, chooser, activity, emptyList()) {
                    BottomTabBarItemType.BookStore
                })
                null
            }
            call(module, navigation, activity, args) { replaced -> selected = replaced[0]; originalCalls++; null }
            assertEquals(BottomTabBarItemType.MyProfile, selected)
            call(module, navigation, activity, args) { replaced -> selected = replaced[0]; originalCalls++; null }
            assertEquals(BottomTabBarItemType.BookStore, selected)
            assertEquals(2, originalCalls)
            assertEquals(BottomTabBarItemType.BookStore, call(module, chooser, activity, emptyList()) {
                BottomTabBarItemType.BookStore
            })
        }
    }

    @Test fun firstRunDisabledOrUnsupportedDoesNotHijackHome() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        Hooks.gMasterOn = false
        start()
        Hooks.gMasterOn = true
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
        state("snapshot", null)
        state("began", false)
        Hooks.gTargetVersionCode = 99999L
        StartupNavigation.begin(activity, false)
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
    }

    @Test fun actualMainPanelRowsAreOneGroupWithMutuallyExclusiveSwitches() {
        val section = startupDestinationRows(activity, Hooks.panelPalette(activity))
        assertEquals("首页与导航", section.title)
        fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
            (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
        val toggles = nodes(section).filterIsInstance<android.widget.Switch>()
        assertEquals(2, toggles.size)
        val bottom = toggles.single { it.contentDescription == "启动时打开底部页面" }
        val channel = toggles.single { it.contentDescription == "启动时打开顶部频道" }
        assertFalse(bottom.isChecked)
        assertFalse(channel.isChecked)
        bottom.isChecked = true
        assertFalse(channel.isChecked)
        channel.isChecked = true
        assertFalse(bottom.isChecked)
        assertTrue(channel.isChecked)
        assertEquals(StartupDestinationMode.CHANNEL, StartupDestinationStore.value.mode)
        bottom.isChecked = true
        assertTrue(bottom.isChecked)
        assertFalse(channel.isChecked)
        bottom.isChecked = false
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
        StartupDestinationStore.load(prefs)
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
    }

    @Test fun nativeRegistrySelectsBeforeButtonViewsExist() {
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        com.dragon.read.pages.main.u5.e = arrayListOf(BottomTabBarItemType.BookStore, BottomTabBarItemType.MyProfile)
        com.dragon.read.pages.main.q4.e = arrayListOf(BottomTabBarItemType.BookStore, BottomTabBarItemType.MyProfile)
        start()
        assertEquals(BottomTabBarItemType.MyProfile, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        assertEquals(BottomTabBarItemType.MyProfile, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
        com.dragon.read.pages.main.u5.e.clear()
        com.dragon.read.pages.main.q4.e.clear()
        assertEquals(BottomTabBarItemType.BookStore, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
    }

    @Test fun cnColdLaunchReadsRegistryThenUsesAttachedButtonsAndCommitsOnce() {
        val home = BottomTabBarItemType.VideoSeriesFeedTab
        val profile = BottomTabBarItemType.MyProfile
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        val module = installedModule()
        activity.s = null
        activity.p = null
        val registry = com.dragon.read.pages.main.u5.e
        registry.addAll(listOf(home, BottomTabBarItemType.BookStore, BottomTabBarItemType.ShopMall,
            BottomTabBarItemType.LuckyBenefit, profile))
        val create = activity.javaClass.getDeclaredMethod("onCreate", Bundle::class.java)
        val chooser = activity.javaClass.getDeclaredMethod("f2")
        call(module, create, activity, listOf(null)) {
            assertEquals(profile, call(module, chooser, activity, emptyList()) { home })
            null
        }
        val bar = BottomTabBarLayout(activity).apply { kmp = true }
        for (tab in registry.reversed()) bar.add(tab, tab.name)
        activity.s = bar
        activity.setContentView(bar)
        registry.clear()
        val bind = activity.javaClass.getDeclaredMethod("k2", BottomTabBarLayout::class.java, java.lang.Boolean.TYPE)
        call(module, bind, activity, listOf(bar, true)) {
            assertEquals(profile, call(module, chooser, activity, emptyList()) { home })
            null
        }
        val navigate = activity.javaClass.declaredMethods.single { it.name == "G2" }
        val args = listOf(home, false, true, "default", false, true)
        val calls = mutableListOf<List<Any?>>()
        repeat(2) { call(module, navigate, activity, args) { calls.add(it.toList()); null } }
        assertEquals(listOf(listOf(profile) + args.drop(1), args), calls)
    }

    @Test fun cnKmpTitleKeyDoesNotUseBadgeOrDetachedButtons() {
        configure(StartupDestinationMode.BOTTOM, "title:我的", "我的")
        val home = BottomTabBarItemType.VideoSeriesFeedTab
        val bar = BottomTabBarLayout(activity).apply { kmp = true }
        activity.s = bar
        activity.setContentView(bar)
        bar.add(home, "首页")
        bar.add(BottomTabBarItemType.MyProfile, " 我的 ")
        start()
        assertEquals(BottomTabBarItemType.MyProfile, StartupNavigation.nativeTarget(activity, home))
        bar.removeViewAt(1)
        assertEquals(home, StartupNavigation.nativeTarget(activity, home))
        bar.add(BottomTabBarItemType.LuckyBenefit, "福利")
        state("snapshot", null)
        configure(StartupDestinationMode.BOTTOM, "title:签到", "签到")
        assertEquals(home, StartupNavigation.nativeTarget(activity, home))
    }

    @Test fun cnBottomTouchCancelsAnOutstandingLaunchBeforeNavigation() {
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        val module = installedModule()
        controller.visible()
        val bar = requireNotNull(activity.s)
        bar.layout(0, 0, 520, 90)
        val rect = android.graphics.Rect()
        assertTrue(bar.getGlobalVisibleRect(rect))
        start()
        val event = android.view.MotionEvent.obtain(0, 0, android.view.MotionEvent.ACTION_DOWN,
            rect.exactCenterX(), rect.exactCenterY(), 0)
        val touch = Activity::class.java.getDeclaredMethod("dispatchTouchEvent", android.view.MotionEvent::class.java)
        try { call(module, touch, activity, listOf(event)) { false } } finally { event.recycle() }
        assertEquals(BottomTabBarItemType.BookStore, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
    }

    @Test fun cnChannelAndMissingDestinationRespectNativeAvailability() {
        val home = BottomTabBarItemType.VideoSeriesFeedTab
        val original = BottomTabBarItemType.BookStore
        val registry = com.dragon.read.pages.main.u5.e
        registry.addAll(listOf(original, home))
        configure(StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
        start()
        assertEquals(home, StartupNavigation.nativeTarget(activity, original))
        registry.remove(home)
        assertEquals(original, StartupNavigation.nativeTarget(activity, original))
        registry.addAll(listOf(home, home))
        assertEquals(original, StartupNavigation.nativeTarget(activity, original))
    }

    @Test fun homeChoicePrefersNativeHomepageAndTopChannelAlsoOpensHome() {
        configure(StartupDestinationMode.BOTTOM, "home", "主页")
        val bar = BottomTabBarLayout(activity)
        bar.add(BottomTabBarItemType.BookStore, "剧场")
        bar.add(BottomTabBarItemType.VideoSeriesFeedTab, "首页")
        activity.s = bar
        activity.p = bar
        activity.setContentView(bar)
        start()
        assertEquals(BottomTabBarItemType.VideoSeriesFeedTab, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
        state("snapshot", null)
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        assertEquals(BottomTabBarItemType.VideoSeriesFeedTab, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
    }

    private fun installedModule(): MainHook {
        StartupNavigation.javaClass.getDeclaredField("installed").apply { isAccessible = true }
            .let { (it.get(StartupNavigation) as MutableSet<*>).clear() }
        val bar = BottomTabBarLayout(activity)
        bar.add(BottomTabBarItemType.VideoSeriesFeedTab, "首页")
        bar.add(BottomTabBarItemType.MyProfile, "我的")
        activity.s = bar
        activity.p = bar
        activity.setContentView(bar)
        return MainHook().also { StartupNavigation.install(it, javaClass.classLoader, Hooks.gPkg, Hooks.gPkg) }
    }

    @Test fun mainLifecycleInitializesEvenWhenInternalInitializerIsNotDispatched() {
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        val module = installedModule()
        val create = activity.javaClass.getDeclaredMethod("onCreate", Bundle::class.java)
        val chooser = activity.javaClass.getDeclaredMethod("f2")
        call(module, create, activity, listOf(null)) {
            assertEquals(BottomTabBarItemType.MyProfile,
                call(module, chooser, activity, emptyList()) { BottomTabBarItemType.BookStore })
            null
        }
        assertEquals(BottomTabBarItemType.MyProfile, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
    }

    @Test fun nativeFirstCommitDoesNotDependOnDefaultReasonLiteral() {
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        val module = installedModule()
        start()
        val navigation = activity.javaClass.declaredMethods.single { it.name == "G2" }
        var selected: Any? = null
        call(module, navigation, activity,
            listOf(BottomTabBarItemType.BookStore, false, false, "", false, false)) {
            selected = it[0]
            null
        }
        assertEquals(BottomTabBarItemType.MyProfile, selected)
    }

    @Test fun splashHandoffKeepsBothStartupModesPending() {
        for (mode in listOf(StartupDestinationMode.BOTTOM, StartupDestinationMode.CHANNEL)) {
            reset()
            configure(mode, if (mode == StartupDestinationMode.BOTTOM) "type:MyProfile" else "title:找剧", "找剧")
            val module = installedModule()
            start()
            val next = activity.javaClass.getDeclaredMethod("onNewIntent", Intent::class.java)
            val handoff = Intent().putExtra("start_main_form_splash", true)
            call(module, next, activity, listOf(handoff)) { activity.intent = handoff; null }
            if (mode == StartupDestinationMode.BOTTOM) {
                assertEquals(BottomTabBarItemType.MyProfile, StartupNavigation.nativeTarget(activity, BottomTabBarItemType.BookStore))
            } else {
                assertEquals(1, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
            }
        }
    }

    @Test fun splashReturnAfterHomeCommitStillKeepsInitialChannelSelection() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        val module = installedModule()
        start()
        val navigation = activity.javaClass.declaredMethods.single { it.name == "G2" }
        call(module, navigation, activity,
            listOf(BottomTabBarItemType.VideoSeriesFeedTab, false, false, "default", false, false)) { null }
        StartupNavigation.incoming(activity, Intent().putExtra("start_main_form_splash", true))
        assertEquals(1, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
        StartupNavigation.incoming(activity, Intent(Intent.ACTION_VIEW).setData(android.net.Uri.parse("hongguo://series/1")))
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
    }

    @Test fun choosingHiddenChannelRevealsOnlyThatChannelAndPersistsIt() {
        Hooks.gHomeChannelsIndividual = true
        Hooks.gHomeChannelSelectionReady = false
        Hooks.gHiddenHomeChannels = setOf("id:2", "title:找剧", "title:漫剧")
        prefs.edit().putString(Hooks.HOME_CHANNEL_BLOCKED_PREF,
            HomeChannelPolicy.encode(Hooks.gHiddenHomeChannels)).commit()
        StartupDestinationStore.choose(prefs, StartupDestinationMode.CHANNEL, "id:2", "找剧")
        assertEquals(setOf("title:漫剧"), Hooks.gHiddenHomeChannels)
        assertEquals(setOf("title:漫剧"), HomeChannelPolicy.decode(prefs.getString(Hooks.HOME_CHANNEL_BLOCKED_PREF, "").orEmpty()))
        assertTrue(Hooks.gHomeChannelsIndividual)
        assertTrue(Hooks.gHomeChannelSelectionReady)
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
        StartupDestinationStore.load(prefs)
        assertEquals("id:2", StartupDestinationStore.value.channelKey)
    }

    @Test fun choosingBottomPageDoesNotModifyHiddenChannels() {
        Hooks.gHiddenHomeChannels = setOf("title:漫剧", "title:找剧")
        StartupDestinationStore.choose(prefs, StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        assertEquals(setOf("title:漫剧", "title:找剧"), Hooks.gHiddenHomeChannels)
        assertFalse(prefs.contains(Hooks.HOME_CHANNEL_BLOCKED_PREF))
    }

    @Test fun tappingAlreadySelectedHiddenChannelAlsoRevealsIt() {
        StartupDestinationStore.choose(prefs, StartupDestinationMode.CHANNEL, "id:2", "找剧")
        Hooks.gHiddenHomeChannels = setOf("id:2", "title:找剧", "title:漫剧")
        prefs.edit().putString(Hooks.HOME_CHANNEL_BLOCKED_PREF,
            HomeChannelPolicy.encode(Hooks.gHiddenHomeChannels)).commit()
        StartupDestinationEditor.show(activity, Hooks.panelPalette(activity), StartupDestinationMode.CHANNEL) {}
        val dialog = ShadowDialog.getLatestDialog()
        fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
            (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
        val channel = nodes(dialog.window!!.decorView).filterIsInstance<RadioButton>().single { it.text == "找剧" }
        assertTrue(channel.isChecked)
        channel.performClick()
        assertEquals(setOf("title:漫剧"), Hooks.gHiddenHomeChannels)
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
    }

    @Test fun launcherTaskRestorationAppliesConfiguredBottomPage() {
        configure(StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        val module = installedModule()
        val create = activity.javaClass.getDeclaredMethod("onCreate", Bundle::class.java)
        val chooser = activity.javaClass.getDeclaredMethod("f2")
        call(module, create, activity, listOf(Bundle())) {
            assertEquals(BottomTabBarItemType.MyProfile,
                call(module, chooser, activity, emptyList()) { BottomTabBarItemType.BookStore })
            null
        }
    }

    @Test fun launcherTaskRestorationSelectsConfiguredChannelInCacheAndOnline() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        StartupNavigation.observeLaunch(activity, true)
        assertEquals(1, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), true))
        StartupNavigation.begin(activity, true)
        assertEquals(1, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
        val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        StartupNavigation.confirmChannel(fragment, listOf("推荐", "找剧"), 1, 1, false)
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
    }

    @Test fun laterActivityRecreationDoesNotRestartTheStartupChoice() {
        configure(StartupDestinationMode.CHANNEL, "title:找剧", "找剧")
        start()
        StartupNavigation.cancel()
        StartupNavigation.begin(activity, true)
        assertEquals(0, StartupNavigation.channelIndex(listOf("推荐", "找剧"), 0, listOf(0, 1), false))
    }

    @Test fun finalNativeTabAndReduxCommitUseTheChosenChannelInBothEditions() {
        for (oversea in listOf(false,true)) {
            reset()
            Hooks.gPkg=if(oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            Hooks.gTargetVersionCode=if(oversea) 74332L else 75117L
            configure(StartupDestinationMode.CHANNEL,"title:漫剧","漫剧")
            val module=installedModule()
            start()
            val fragment=com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
            fragment.h.labels=listOf("漫剧","推荐")
            val builder=fragment.javaClass.getDeclaredMethod(if(oversea) "Mh" else "Hj",BookMallDefaultTabData::class.java)
            val tab=fragment.h.javaClass.getDeclaredMethod("u",Int::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,
                Boolean::class.javaPrimitiveType,com.dragon.read.widget.tab.CallType::class.java)
            val commit=fragment.javaClass.declaredMethods.single {it.name==if(oversea) "bh" else "Si"}
            val model=BookMallDefaultTabData().apply {bookMallTabDataList=listOf(Channel("漫剧",20),Channel("推荐",30));selectIndex=1}
            call(module,builder,fragment,listOf(model)) {
                call(module,tab,fragment.h,listOf(1,false,false,com.dragon.read.widget.tab.CallType.DEFAULT)) {args->
                    fragment.h.u(args[0] as Int,false,false,com.dragon.read.widget.tab.CallType.DEFAULT);
                }
                call(module,commit,fragment,listOf(com.dragon.read.component.biz.impl.seriesmall.pagecomponent.action.SeriesMallTopTabCommitSource.RESPONSE,
                    listOf(20,30),1,null,null,null,model)) {args->
                    fragment.committed=args[2] as Int;fragment.t.current=args[2] as Int;
                }
                null
            }
            assertEquals(0,fragment.h.getCurrentTab())
            assertEquals(0,fragment.t.getCurrentItem())
            assertEquals(0,fragment.committed)
            assertEquals(1,model.selectIndex)
        }
    }

    @Test fun videoTouchDoesNotDiscardPendingChannelBeforeOnlineResponse() {
        configure(StartupDestinationMode.CHANNEL,"title:漫剧","漫剧")
        val module=installedModule()
        start()
        val event=android.view.MotionEvent.obtain(0,0,android.view.MotionEvent.ACTION_DOWN,30f,300f,0)
        val touch=Activity::class.java.getDeclaredMethod("dispatchTouchEvent",android.view.MotionEvent::class.java)
        call(module,touch,activity,listOf(event)){false}
        event.recycle()
        assertEquals(0,StartupNavigation.channelIndex(listOf("漫剧","推荐"),1,listOf(0,1),false))
    }

    @Test fun launcherReentryKeepsInitialChannelButExternalLinkCancelsIt() {
        configure(StartupDestinationMode.CHANNEL,"title:漫剧","漫剧")
        start()
        StartupNavigation.incoming(activity,Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER))
        assertEquals(0,StartupNavigation.channelIndex(listOf("漫剧","推荐"),1,listOf(0,1),false))
        StartupNavigation.incoming(activity,Intent(Intent.ACTION_VIEW).setData(android.net.Uri.parse("hongguo://series/1")))
        assertEquals(1,StartupNavigation.channelIndex(listOf("漫剧","推荐"),1,listOf(0,1),false))
    }

    @Test fun incompleteOrCacheOnlySelectionDoesNotConsumeOnlineStartup() {
        configure(StartupDestinationMode.CHANNEL,"title:漫剧","漫剧")
        start()
        val fragment=com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        StartupNavigation.confirmChannel(fragment,listOf("漫剧","推荐"),0,1,false)
        assertEquals(0,StartupNavigation.channelIndex(listOf("漫剧","推荐"),1,listOf(0,1),false))
        StartupNavigation.confirmChannel(fragment,listOf("漫剧","推荐"),0,0,true)
        assertEquals(0,StartupNavigation.channelIndex(listOf("漫剧","推荐"),1,listOf(0,1),false))
        StartupNavigation.confirmChannel(fragment,listOf("漫剧","推荐"),0,0,false)
        assertEquals(1,StartupNavigation.channelIndex(listOf("漫剧","推荐"),1,listOf(0,1),false))
    }

    @Test fun manualChannelClickCancelsStartupAndAllowsFollowingResponse() {
        configure(StartupDestinationMode.CHANNEL,"title:漫剧","漫剧")
        val module=installedModule()
        start()
        val fragment=com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        fragment.h.labels=listOf("漫剧","推荐")
        val builder=fragment.javaClass.getDeclaredMethod("Hj",BookMallDefaultTabData::class.java)
        val tab=fragment.h.javaClass.getDeclaredMethod("u",Int::class.javaPrimitiveType,Boolean::class.javaPrimitiveType,
            Boolean::class.javaPrimitiveType,com.dragon.read.widget.tab.CallType::class.java)
        val model=BookMallDefaultTabData().apply{bookMallTabDataList=listOf(Channel("漫剧",20),Channel("推荐",30));selectIndex=1}
        call(module,builder,fragment,listOf(model)) {
            call(module,tab,fragment.h,listOf(1,false,false,com.dragon.read.widget.tab.CallType.CLICK_FOR_SET)) {args->
                fragment.h.u(args[0] as Int,false,false,com.dragon.read.widget.tab.CallType.CLICK_FOR_SET)
            }
            null
        }
        assertEquals(1,fragment.h.getCurrentTab())
        assertEquals(1,StartupNavigation.channelIndex(listOf("漫剧","推荐"),1,listOf(0,1),false))
    }

    @Test fun enablingSavedChannelRevealsItWithoutReselecting() {
        StartupDestinationStore.choose(prefs, StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
        Hooks.gHiddenHomeChannels = setOf("title:漫剧", "title:找剧")
        prefs.edit().putString(Hooks.HOME_CHANNEL_BLOCKED_PREF,
            HomeChannelPolicy.encode(Hooks.gHiddenHomeChannels)).commit()
        StartupDestinationStore.enable(prefs, StartupDestinationMode.CHANNEL, true)
        assertEquals(setOf("title:找剧"), Hooks.gHiddenHomeChannels)
        assertEquals(setOf("title:找剧"), HomeChannelPolicy.decode(prefs.getString(Hooks.HOME_CHANNEL_BLOCKED_PREF, "").orEmpty()))
    }

    @Test fun coldStartRepairsPreviouslySavedHiddenDestination() {
        configure(StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
        Hooks.gHiddenHomeChannels = setOf("title:漫剧", "title:找剧")
        prefs.edit().putString(Hooks.HOME_CHANNEL_BLOCKED_PREF,
            HomeChannelPolicy.encode(Hooks.gHiddenHomeChannels)).commit()
        StartupDestinationStore.load(prefs)
        start()
        assertEquals(setOf("title:找剧"), Hooks.gHiddenHomeChannels)
        assertEquals(setOf("title:找剧"), HomeChannelPolicy.decode(prefs.getString(Hooks.HOME_CHANNEL_BLOCKED_PREF, "").orEmpty()))
    }

    @Test fun legacyShownMigrationKeepsStartupChannelAndOtherHiddenEntries() {
        configure(StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
        prefs.edit().remove(Hooks.HOME_CHANNEL_BLOCKED_PREF)
            .putString(Hooks.HOME_CHANNEL_SHOWN_PREF, HomeChannelPolicy.encode(setOf("title:推荐"))).commit()
        Hooks.gHomeChannelSelectionReady = false
        Hooks.gHiddenHomeChannels = emptySet()
        Hooks.initializeHomeChannelSelection(listOf(HomeChannel("title:推荐", "推荐"),
            HomeChannel("title:漫剧", "漫剧"), HomeChannel("title:找剧", "找剧")))
        assertEquals(setOf("title:找剧"), Hooks.gHiddenHomeChannels)
        assertEquals(setOf("title:找剧"), HomeChannelPolicy.decode(prefs.getString(Hooks.HOME_CHANNEL_BLOCKED_PREF, "").orEmpty()))
    }

    @Test fun disabledStartupDoesNotRepairOrChangeHiddenChannels() {
        StartupDestinationStore.choose(prefs, StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
        Hooks.gHiddenHomeChannels = setOf("title:漫剧", "title:找剧")
        prefs.edit().putString(Hooks.HOME_CHANNEL_BLOCKED_PREF,
            HomeChannelPolicy.encode(Hooks.gHiddenHomeChannels)).commit()
        start()
        assertEquals(setOf("title:漫剧", "title:找剧"), Hooks.gHiddenHomeChannels)
        assertEquals(setOf("title:漫剧", "title:找剧"), HomeChannelPolicy.decode(prefs.getString(Hooks.HOME_CHANNEL_BLOCKED_PREF, "").orEmpty()))
    }

    @Test fun startupChannelResponseDoesNotWaitForFirstPageDrawInEitherEdition() {
        for (oversea in listOf(false, true)) {
            reset()
            Hooks.gPkg = if (oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            Hooks.gTargetVersionCode = if (oversea) 74332L else 75117L
            configure(StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
            val module = installedModule()
            start()
            val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
            val observer = Class.forName(if (oversea) "ed4.q2" else "nn4.d3")
                .getConstructor(fragment.javaClass).newInstance(fragment)
            val changed = observer.javaClass.getDeclaredMethod("onChanged", Any::class.java)
            val opt = com.dragon.read.base.ssconfig.settings.template.SeriesLaunchOptV709()
            val gate = opt.javaClass.getDeclaredMethod("b", String::class.java)
            val model = BookMallDefaultTabData().apply {
                bookMallTabDataList = listOf(Channel("推荐", 10), Channel("漫剧", 20))
                selectIndex = 0
            }
            var originalCalls = 0
            var queued = 0
            var rendered = 0
            fun dispatch(method: Method, owner: Any, args: List<Any?>, original: (Array<Any?>) -> Any?): Any? =
                if (module.hooks.containsKey(method)) call(module, method, owner, args, original) else original(args.toTypedArray())
            fun response() {
                dispatch(changed, observer, listOf(model)) {
                    originalCalls++
                    assertEquals(true, dispatch(gate, opt, listOf("unrelatedOptimization")) { true })
                    if (dispatch(gate, opt, listOf("onFeedDataReady")) { true } == true) queued++ else rendered++
                    null
                }
            }
            response()
            assertEquals(1, originalCalls)
            assertEquals(0, queued)
            assertEquals(1, rendered)
            assertEquals(true, dispatch(gate, opt, listOf("onFeedDataReady")) { true })
            Hooks.gMasterOn = false
            response()
            assertEquals(1, queued)
            Hooks.gMasterOn = true
            val otherController = Robolectric.buildActivity(Activity::class.java).setup()
            val other = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(otherController.get())
            val otherObserver = observer.javaClass.getConstructor(other.javaClass).newInstance(other)
            dispatch(changed, otherObserver, listOf(model)) {
                assertEquals(true, dispatch(gate, opt, listOf("onFeedDataReady")) { true })
                null
            }
            otherController.pause().stop().destroy()
            val failure = IllegalStateException("native response failed")
            try {
                dispatch(changed, observer, listOf(model)) {
                    assertEquals(false, dispatch(gate, opt, listOf("onFeedDataReady")) { true })
                    throw failure
                }
                fail("native exception must be preserved")
            } catch (actual: IllegalStateException) {
                assertSame(failure, actual)
            }
            assertEquals(true, dispatch(gate, opt, listOf("onFeedDataReady")) { true })
            StartupNavigation.cancel()
            response()
            assertEquals(3, originalCalls)
            assertEquals(2, queued)
            assertEquals(1, rendered)
        }
    }

    @Test fun choosingAnyHiddenBottomDestinationRevealsOnlyItsEntryAndPersists() {
        for (entry in listOf("ShopMall" to "商城", "MyProfile" to "我的", "BookStore" to "剧场", "LuckyBenefit" to "福利")) {
            reset()
            Hooks.gHiddenBottomTabs = setOf("type:${entry.first}", "title:${entry.second}", "type:Other")
            prefs.edit().putString(Hooks.BOTTOM_TABS_BLOCKED_PREF, BottomTabPolicy.encode(Hooks.gHiddenBottomTabs)).commit()
            StartupDestinationStore.choose(prefs, StartupDestinationMode.BOTTOM, "type:${entry.first}", entry.second)
            assertEquals(setOf("type:Other"), Hooks.gHiddenBottomTabs)
            assertEquals(BottomTabPolicy.encode(setOf("type:Other")), prefs.getString(Hooks.BOTTOM_TABS_BLOCKED_PREF, "").orEmpty())
        }
    }

    @Test fun enablingAndColdStartingSavedBottomDestinationRepairsHiddenConflict() {
        StartupDestinationStore.choose(prefs, StartupDestinationMode.BOTTOM, "type:MyProfile", "我的")
        repeat(2) { stage ->
            Hooks.gHiddenBottomTabs = setOf("type:MyProfile", "type:Other")
            prefs.edit().putString(Hooks.BOTTOM_TABS_BLOCKED_PREF, BottomTabPolicy.encode(Hooks.gHiddenBottomTabs)).commit()
            if (stage == 0) StartupDestinationStore.enable(prefs, StartupDestinationMode.BOTTOM, true)
            else { StartupDestinationStore.load(prefs); start() }
            assertEquals(setOf("type:Other"), Hooks.gHiddenBottomTabs)
            assertEquals(BottomTabPolicy.encode(setOf("type:Other")), prefs.getString(Hooks.BOTTOM_TABS_BLOCKED_PREF, "").orEmpty())
        }
    }

    @Test fun onlineDestinationRequestsItsOwnDataInsteadOfUsingAnotherChannelsDefault() {
        for (oversea in listOf(false, true)) {
            reset()
            Hooks.gPkg = if (oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            Hooks.gTargetVersionCode = if (oversea) 74332L else 75117L
            configure(StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
            val module = installedModule()
            start()
            val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
            val builder = fragment.javaClass.getDeclaredMethod(if (oversea) "Mh" else "Hj", BookMallDefaultTabData::class.java)
            val factory = Class.forName(if (oversea) "av3.b" else "j44.b").declaredMethods.single { it.name == "a" }
            val target = com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment(20)
            val recommended = com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment(30)
            val markDefault = target.javaClass.getDeclaredMethod(if (oversea) "th" else "hj", Boolean::class.javaPrimitiveType)
            fun dispatch(method:Method, owner:Any, args:List<Any?>, original:(Array<Any?>)->Any?):Any? =
                if (module.hooks.containsKey(method)) call(module, method, owner, args, original) else original(args.toTypedArray())
            val model = BookMallDefaultTabData().apply {
                bookMallTabDataList = listOf(Channel("漫剧",20), Channel("推荐",30))
                selectIndex = 1
                defaultTabType = 30
            }
            call(module, builder, fragment, listOf(model)) {
                dispatch(factory, fragment, listOf(fragment, Channel("漫剧",20), null, true, listOf("recommendation-data"), emptyMap<String,Any>())) { args ->
                    assertEquals(false, args[3])
                    assertTrue((args[4] as? List<*>)?.isEmpty() != false)
                    target
                }
                dispatch(markDefault, target, listOf(true)) { args -> target.usesDefault = args[0] as Boolean; null }
                dispatch(markDefault, recommended, listOf(true)) { args -> recommended.usesDefault = args[0] as Boolean; null }
                null
            }
            assertFalse(target.usesDefault)
            assertTrue(recommended.usesDefault)
            assertEquals(30, model.defaultTabType)
            assertEquals(true, dispatch(markDefault, target, listOf(true)) { args -> args[0] })
        }
    }

    @Test fun cachedDestinationDoesNotClaimUnrelatedDefaultDataAndScopeRestores() {
        for (oversea in listOf(false, true)) {
            reset()
            Hooks.gPkg = if (oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            Hooks.gTargetVersionCode = if (oversea) 74332L else 75117L
            configure(StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
            val module = installedModule()
            start()
            val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
            val create = fragment.javaClass.getDeclaredMethod("onCreateContent", android.view.LayoutInflater::class.java,
                ViewGroup::class.java, Bundle::class.java)
            val helperType = Class.forName(if (oversea) "vu4.k2" else "com.dragon.read.component.shortvideo.impl.landingcache.VideoFeedLandingCacheHelperV2")
            val helper = helperType.getDeclaredConstructor().newInstance()
            val getter = helperType.declaredMethods.single { it.returnType.name.endsWith("VideoFeedLandingCacheTabData") }
            val raw = com.dragon.read.component.shortvideo.model.VideoFeedLandingCacheTabData(
                listOf(20,30), listOf("漫剧","推荐"), 1, emptyList(), "disk")
            val target = com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment(20)
            val mark = target.javaClass.getDeclaredMethod(if (oversea) "th" else "hj", Boolean::class.javaPrimitiveType)
            fun markDefault():Any? = if (module.hooks.containsKey(mark)) call(module,mark,target,listOf(true)) { it[0] } else true
            val failure = IllegalStateException("native cache build failed")
            try {
                call(module, create, fragment, listOf(android.view.LayoutInflater.from(activity)) + arrayOfNulls<Any>(2).toList()) {
                    val shown = call(module,getter,helper,emptyList()) { raw } as com.dragon.read.component.shortvideo.model.VideoFeedLandingCacheTabData
                    assertEquals(0, shown.selectIndex)
                    assertEquals(false, markDefault())
                    throw failure
                }
                fail("native cache failure must be preserved")
            } catch (actual:IllegalStateException) {
                assertSame(failure, actual)
            }
            assertEquals(true, markDefault())
            assertEquals(1, raw.selectIndex)
            assertEquals(listOf(20,30),raw.tabIds)
        }
    }

    @Test fun hiddenNativeDefaultFallsBackToIndependentChannelLoadingWithoutStartupOverride() {
        for (oversea in listOf(false, true)) {
            reset()
            Hooks.gPkg = if (oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            Hooks.gTargetVersionCode = if (oversea) 74332L else 75117L
            Hooks.gHomeChannelsIndividual = true
            Hooks.gHomeChannelSelectionReady = true
            Hooks.gHiddenHomeChannels = setOf("title:推荐")
            val module = installedModule()
            start()
            val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
            val builder = fragment.javaClass.getDeclaredMethod(if (oversea) "Mh" else "Hj", BookMallDefaultTabData::class.java)
            val target = com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment(20)
            val mark = target.javaClass.getDeclaredMethod(if (oversea) "th" else "hj", Boolean::class.javaPrimitiveType)
            val model = BookMallDefaultTabData().apply {
                bookMallTabDataList = listOf(Channel("漫剧",20),Channel("推荐",30))
                selectIndex = 1
                defaultTabType = 30
            }
            call(module,builder,fragment,listOf(model)) { shown ->
                assertEquals(0,(shown[0] as BookMallDefaultTabData).selectIndex)
                assertEquals(false,call(module,mark,target,listOf(true)) { it[0] })
                null
            }
            assertEquals(1,model.selectIndex)
        }
    }

    @Test fun unchangedNativeChannelKeepsItsDefaultDataEvenWhenModuleIsInstalled() {
        configure(StartupDestinationMode.CHANNEL, "title:推荐", "推荐")
        val module = installedModule()
        start()
        val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        val builder = fragment.javaClass.getDeclaredMethod("Hj",BookMallDefaultTabData::class.java)
        val target = com.dragon.read.feed.bookmall.subtab.BaseBookMallFragment(30)
        val mark = target.javaClass.getDeclaredMethod("hj",Boolean::class.javaPrimitiveType)
        val model = BookMallDefaultTabData().apply {
            bookMallTabDataList=listOf(Channel("漫剧",20),Channel("推荐",30))
            selectIndex=1
            defaultTabType=30
        }
        call(module,builder,fragment,listOf(model)) {
            assertEquals(true,call(module,mark,target,listOf(true)) { it[0] })
            null
        }
    }

    @Test fun pickerIsSingleChoiceAndDoesNotEnableEitherMode() {
        val palette = Hooks.panelPalette(activity)
        var changes = 0
        StartupDestinationEditor.show(activity, palette, StartupDestinationMode.BOTTOM) { changes++ }
        val dialog = ShadowDialog.getLatestDialog()
        fun nodes(view: View): List<View> = listOf(view) + if (view is ViewGroup)
            (0 until view.childCount).flatMap { nodes(view.getChildAt(it)) } else emptyList()
        val buttons = nodes(dialog.window!!.decorView).filterIsInstance<RadioButton>()
        assertTrue(buttons.any { it.text == "主页" })
        val mine = buttons.single { it.text == "我的" }
        mine.performClick()
        assertEquals(1, buttons.count { it.isChecked })
        assertEquals("type:MyProfile", StartupDestinationStore.value.bottomKey)
        assertEquals(StartupDestinationMode.NONE, StartupDestinationStore.value.mode)
        assertEquals(1, changes)
    }
}
