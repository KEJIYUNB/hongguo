package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import com.dragon.read.model.BookMallDefaultTabData
import com.dragon.read.model.Channel
import com.dragon.read.component.shortvideo.model.VideoFeedLandingCacheTabData
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.time.Duration
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.LooperMode
import xyz.kejiyu.hongguo.MainHook

class ChannelTrackingActivity : Activity() {
    var recreations = 0
    override fun recreate() { recreations++ }
}

@RunWith(RobolectricTestRunner::class)
@Config(manifest = Config.NONE, sdk = [34])
@ConscryptMode(ConscryptMode.Mode.OFF)
@LooperMode(LooperMode.Mode.PAUSED)
class HomeChannelSourceTest {
    @Before fun reset() {
        Hooks.gMasterOn = true
        Hooks.gHomeChannelsIndividual = true
        Hooks.gHiddenHomeChannels = setOf("title:漫剧")
        Hooks.gHomeChannelSelectionReady = true
        HomeChannelSource.editing = false
    }

    private fun model() = BookMallDefaultTabData().apply {
        bookMallTabDataList = listOf(Channel("推荐", 10), Channel("漫剧", 20), Channel("找剧", 30))
        selectIndex = 1
    }

    private fun call(module: MainHook, method: Method, owner: Any, args: List<Any?>,
        original: (Array<Any?>) -> Any?): Any? {
        val chain = object : XposedInterface.Chain {
            override val thisObject = owner
            override val args = args
            override fun proceed() = original(args.toTypedArray())
            override fun proceed(args: Array<Any?>) = original(args)
        }
        return module.hooks.getValue(method).intercept(chain)
    }

    @Test fun bothEditionsFilterActualBuilderArgumentsAndKeepSourceIntact() {
        for (oversea in listOf(false, true)) {
            Hooks.gPkg = if (oversea) TargetNames.OVERSEA_PACKAGE else "com.phoenix.read"
            val activity = Robolectric.buildActivity(ChannelTrackingActivity::class.java).setup().get()
            val module = MainHook()
            HomeChannelSource.install(module, javaClass.classLoader)
            val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
            val method = fragment.javaClass.getDeclaredMethod(if (oversea) "Mh" else "Hj", BookMallDefaultTabData::class.java)
            val source = model()
            var passed: BookMallDefaultTabData? = null
            var calls = 0
            call(module, method, fragment, listOf(source)) { args ->
                calls++
                passed = args[0] as BookMallDefaultTabData
                null
            }
            assertEquals(1, calls)
            val filtered = passed!!
            assertNotSame(source, filtered)
            assertEquals(listOf("推荐", "找剧"), filtered.bookMallTabDataList!!.map { (it as Channel).tabName })
            assertEquals(1, filtered.selectIndex)
            assertEquals(source.defaultTabType, filtered.defaultTabType)
            assertEquals(source.serverToken, filtered.serverToken)
            assertEquals(3, source.bookMallTabDataList.size)
            assertEquals(1, source.selectIndex)
            Hooks.gHomeChannelsIndividual = false
            call(module, method, fragment, listOf(source)) { args -> passed = args[0] as BookMallDefaultTabData; null }
            assertSame(source, passed)
            Hooks.gHomeChannelsIndividual = true
        }
    }

    @Test fun landingCacheListsStayAlignedAndOriginalIsUnmodified() {
        Hooks.gPkg = "com.phoenix.read"
        val module = MainHook()
        HomeChannelSource.install(module, javaClass.classLoader)
        val owner = com.dragon.read.component.shortvideo.impl.landingcache.VideoFeedLandingCacheHelperV2()
        val method = owner.javaClass.getDeclaredMethod("t")
        val source = VideoFeedLandingCacheTabData(listOf(10, 20, 30), listOf("推荐", "漫剧", "找剧"),
            1, model().bookMallTabDataList, "disk")
        val filtered = call(module, method, owner, emptyList()) { source } as VideoFeedLandingCacheTabData
        assertEquals(listOf(10, 30), filtered.tabIds)
        assertEquals(listOf("推荐", "找剧"), filtered.tabNames)
        assertEquals(listOf("推荐", "找剧"), filtered.bookMallTabDataList!!.map { (it as Channel).tabName })
        assertEquals(1, filtered.selectIndex)
        assertEquals("disk", filtered.cacheFrom)
        assertEquals(3, source.tabNames.size)
        assertTrue(HomeChannelSource.choices().any { it.title == "漫剧" })
        val namesOnly = VideoFeedLandingCacheTabData(source.tabIds, source.tabNames, 1, null, "disk")
        val filteredNames = call(module, method, owner, emptyList()) { namesOnly } as VideoFeedLandingCacheTabData
        assertEquals(listOf("推荐", "找剧"), filteredNames.tabNames)
        assertEquals(listOf(10, 30), filteredNames.tabIds)
        assertNull(filteredNames.bookMallTabDataList)
        val mismatch = VideoFeedLandingCacheTabData(listOf(10), source.tabNames, 1, source.bookMallTabDataList, "disk")
        assertSame(mismatch, call(module, method, owner, emptyList()) { mismatch })
        Hooks.gMasterOn = false
        assertSame(source, call(module, method, owner, emptyList()) { source })
    }

    @Test fun filteredOnlinePagesNeverOverwriteTheOriginalDiskCache() {
        Hooks.gPkg = "com.phoenix.read"
        val activity = Robolectric.buildActivity(ChannelTrackingActivity::class.java).setup().get()
        val module = MainHook()
        HomeChannelSource.install(module, javaClass.classLoader)
        val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        val builder = fragment.javaClass.getDeclaredMethod("Hj", BookMallDefaultTabData::class.java)
        val helper = com.dragon.read.component.shortvideo.impl.landingcache.VideoFeedLandingCacheHelperV2()
        val setter = helper.javaClass.getDeclaredMethod("n", VideoFeedLandingCacheTabData::class.java)
        var saved: VideoFeedLandingCacheTabData? = null
        call(module, builder, fragment, listOf(model())) { args ->
            val filtered = args[0] as BookMallDefaultTabData
            val cache = VideoFeedLandingCacheTabData(listOf(10, 30), listOf("推荐", "找剧"),
                1, filtered.bookMallTabDataList, "disk")
            call(module, setter, helper, listOf(cache)) { setterArgs ->
                saved = setterArgs[0] as VideoFeedLandingCacheTabData
                null
            }
            null
        }
        assertEquals(listOf(10, 20, 30), saved!!.tabIds)
        assertEquals(listOf("推荐", "漫剧", "找剧"), saved!!.tabNames)
        assertEquals(3, saved!!.bookMallTabDataList!!.size)
        val unscoped = VideoFeedLandingCacheTabData(listOf(10), listOf("推荐"), 0, listOf(Channel("推荐")), "disk")
        call(module, setter, helper, listOf(unscoped)) { args ->
            assertSame(unscoped, args[0])
            null
        }
    }

    @Test fun internationalLandingCacheIsFilteredAtTheNativeGetter() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        val module = MainHook()
        HomeChannelSource.install(module, javaClass.classLoader)
        val helper = ww4.t()
        val getter = helper.javaClass.getDeclaredMethod("u")
        val cache = VideoFeedLandingCacheTabData(listOf(10, 20, 30), listOf("推荐", "漫剧", "找剧"),
            1, model().bookMallTabDataList, "disk")
        val filtered = call(module, getter, helper, emptyList()) { cache } as VideoFeedLandingCacheTabData
        assertEquals(listOf("推荐", "找剧"), filtered.tabNames)
        assertEquals(listOf(10, 30), filtered.tabIds)
        assertEquals(3, cache.tabNames.size)
    }

    @Test fun allHiddenLeavesNativePagesAndSelectionValid() {
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gHiddenHomeChannels = setOf("title:推荐", "title:漫剧", "title:找剧")
        val activity = Robolectric.buildActivity(ChannelTrackingActivity::class.java).setup().get()
        val module = MainHook()
        HomeChannelSource.install(module, javaClass.classLoader)
        val fragment = com.dragon.read.component.biz.impl.NewVideoMallFragment(activity)
        val method = fragment.javaClass.getDeclaredMethod("lj", BookMallDefaultTabData::class.java)
        val source = model()
        var passed: Any? = null
        call(module, method, fragment, listOf(source)) { args -> passed = args[0]; null }
        assertSame(source, passed)
    }

    @Test fun choosingHiddenStartupChannelDoesNotRecreateCurrentActivity() {
        val controller = Robolectric.buildActivity(ChannelTrackingActivity::class.java).setup()
        val host = controller.get()
        Hooks.gPkg = "com.phoenix.read"
        val prefs = host.getSharedPreferences("startup-refresh", 0)
        prefs.edit().clear().commit()
        Hooks.gPrefs = prefs
        StartupDestinationStore.load(prefs)
        val module = MainHook()
        HomeChannelSource.install(module, javaClass.classLoader)
        val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(host)
        val method = fragment.javaClass.getDeclaredMethod("Hj", BookMallDefaultTabData::class.java)
        call(module, method, fragment, listOf(model())) { null }
        StartupDestinationStore.choose(prefs, StartupDestinationMode.CHANNEL, "title:漫剧", "漫剧")
        assertTrue(Hooks.gHiddenHomeChannels.isEmpty())
        HomeChannelSource.refresh(host)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(0, host.recreations)
        Hooks.gMasterOn = false
        HomeChannelSource.refresh(host)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(1, host.recreations)
        Hooks.gMasterOn = true
        call(module, method, fragment, listOf(model())) { null }
        Hooks.gHiddenHomeChannels = setOf("title:找剧")
        HomeChannelSource.refresh(host)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(2, host.recreations)
        controller.pause().stop().destroy()
    }

    @Test fun editorDefersRebuildAndRepeatedRefreshOnlyRebuildsOnce() {
        Hooks.gPkg = "com.phoenix.read"
        val activity = Robolectric.buildActivity(ChannelTrackingActivity::class.java).setup().get()
        val module = MainHook()
        HomeChannelSource.install(module, javaClass.classLoader)
        val fragment = com.dragon.read.component.biz.impl.seriesmall.SeriesMallFragment(activity)
        val method = fragment.javaClass.getDeclaredMethod("Hj", BookMallDefaultTabData::class.java)
        call(module, method, fragment, listOf(model())) { null }
        Hooks.gHiddenHomeChannels = emptySet()
        HomeChannelSource.editing = true
        HomeChannelSource.refresh(activity)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(0, activity.recreations)
        HomeChannelSource.editing = false
        repeat(10) { HomeChannelSource.refresh(activity) }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertEquals(1, activity.recreations)
    }
}
