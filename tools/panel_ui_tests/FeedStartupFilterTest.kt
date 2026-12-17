package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.os.Looper
import android.view.View
import com.dragon.read.component.shortvideo.impl.feedtab.VideoFeedTabFragmentImpl
import com.dragon.read.component.shortvideo.impl.feedtab.FeedTabDataStrategyAgency
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import io.github.libxposed.api.XposedInterface
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.util.ReflectionHelpers
import xyz.kejiyu.hongguo.MainHook
import seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfo
import seriessdk.com.dragon.read.saas.rpc.model.SecondaryInfoDataType

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class FeedStartupFilterTest {
    private lateinit var module: MainHook
    private lateinit var context: Context
    private lateinit var fragment: VideoFeedTabFragmentImpl
    private lateinit var agency: FeedTabDataStrategyAgency

    class Video(private val data: SaasVideoData) {
        fun getVideoData(): SaasVideoData = data
    }
    enum class Kind(val value: Int) { ShortPlay(7), MotionComic(1004) }

    @Before fun setup() {
        context = RuntimeEnvironment.getApplication()
        module = MainHook()
        Hooks.gPkg = context.packageName
        Hooks.gCurrentActivity = null
        Hooks.gPrefs = null
        Hooks.gMasterOn = false
        Hooks.gBlockPugcOn = false
        Hooks.gBlockLiveOn = false
        Hooks.gBlockMiniGameOn = false
        Hooks.gBlockMotionComicOn = false
        Hooks.gBlockFeedTagsOn = false
        Hooks.gBlockedFeedVideoTypes = emptySet()
        Hooks.gBlockedFeedTags = emptySet()
        context.getSharedPreferences("kejiyu", 0).edit().clear().putBoolean("master_on", true)
            .putBoolean("block_feed_motion_comic", true).putString("blocked_feed_video_types", "1004").commit()
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", Hooks.gPkg)
        fragment = VideoFeedTabFragmentImpl().apply { this.context = this@FeedStartupFilterTest.context }
        agency = FeedTabDataStrategyAgency().apply { b = fragment }
        fragment.p = agency
    }

    @After fun cleanup() {
        Hooks.gPrefs = null
        Hooks.gMasterOn = false
        Hooks.gBlockPugcOn = false
        Hooks.gBlockLiveOn = false
        Hooks.gBlockMiniGameOn = false
        Hooks.gBlockMotionComicOn = false
        Hooks.gBlockFeedTagsOn = false
        Hooks.gBlockedFeedVideoTypes = emptySet()
        Hooks.gBlockedFeedTags = emptySet()
    }

    private fun video(kind: Kind) = Video(SaasVideoData().apply { contentType = kind })
    private fun install() { PugcFilter.install(module, javaClass.classLoader!!, Hooks.gPkg) }
    private fun invoke(target: java.lang.reflect.Method, owner: Any, input: List<Any?>, original: (Array<Any?>) -> Any?): Any? {
        return module.hooks.getValue(target).intercept(object : XposedInterface.Chain {
            override val thisObject: Any = owner
            override val args: List<Any?> = input
            override fun proceed(): Any? = original(args.toTypedArray())
            override fun proceed(args: Array<Any?>): Any? = original(args)
        })
    }

    private fun first(position: Int?, input: List<Any?>): Pair<List<Any?>, Int?> {
        val target = VideoFeedTabFragmentImpl::class.java.getDeclaredMethod("first", Integer::class.java, List::class.java)
        val hook = module.hooks.getValue(target)
        var passed: List<Any?> = emptyList()
        var selected: Int? = null
        hook.intercept(object : XposedInterface.Chain {
            override val thisObject: Any = fragment
            override val args: List<Any?> = listOf(position, input)
            override fun proceed(): Any? = proceed(args.toTypedArray())
            override fun proceed(args: Array<Any?>): Any? {
                @Suppress("UNCHECKED_CAST")
                val items = args[1] as List<Any?>
                passed = items
                selected = args[0] as Int?
                fragment.first(selected, items)
                return null
            }
        })
        return passed to selected
    }

    @Test fun firstCachedBatchLoadsSavedRulesBeforeItCanRenderBlockedVideo() {
        install()
        assertNull(Hooks.gPrefs)
        val blocked = video(Kind.MotionComic)
        val allowed = video(Kind.ShortPlay)
        val input = listOf(blocked, allowed)
        val (items, selected) = first(0, input)
        assertEquals("首批渲染前必须读取已保存的屏蔽配置", listOf(allowed), items)
        assertEquals(0, selected)
        assertEquals(listOf(allowed), fragment.rendered)
        assertEquals(listOf(blocked, allowed), input)
    }

    @Test fun installingAgainAfterDexReadyMustNotReplaceEarlyHooks() {
        install()
        val original = module.hooks.toMap()
        install()
        assertEquals(4, module.hooks.size)
        for ((method, hook) in original) assertSame(method.name, hook, module.hooks[method])
    }

    @Test fun disabledMasterKeepsOriginalStartupItems() {
        context.getSharedPreferences("kejiyu", 0).edit().putBoolean("master_on", false).commit()
        install()
        val input = listOf(video(Kind.MotionComic), video(Kind.ShortPlay))
        val (items, position) = first(1, input)
        assertSame(input, items)
        assertEquals(1, position)
    }
    @Test fun cachedBatchRemapsSelectedIndexAndKeepsAllowedItemsInOriginalOrder() {
        install()
        val allowed = video(Kind.ShortPlay)
        val next = video(Kind.ShortPlay)
        val input = listOf(video(Kind.MotionComic), allowed, video(Kind.MotionComic), next)
        val (items, selected) = first(2, input)
        assertEquals(listOf(allowed, next), items)
        assertEquals(1, selected)
        assertEquals(4, input.size)
        assertEquals(listOf(allowed, next), fragment.rendered)
    }

    @Test fun nullableStartupIndexKeepsItsNativeMeaningAfterFiltering() {
        install()
        val allowed = video(Kind.ShortPlay)
        val (items, selected) = first(null, listOf(video(Kind.MotionComic), allowed))
        assertEquals(listOf(allowed), items)
        assertNull(selected)
    }

    @Test fun savedTagFilterIsAppliedToCachedMetadataBeforeFirstRender() {
        context.getSharedPreferences("kejiyu", 0).edit().putBoolean("block_feed_motion_comic", false)
            .putBoolean("block_feed_tags", true).putString("blocked_feed_tags", FeedTagPolicy.encode(listOf("都市"))).commit()
        install()
        val blocked = Video(SaasVideoData().apply {
            contentType = Kind.ShortPlay
            subTitleList = listOf(SecondaryInfo("都市", SecondaryInfoDataType.Genre))
        })
        val allowed = video(Kind.ShortPlay)
        assertEquals(listOf(allowed), first(0, listOf(blocked, allowed)).first)
        assertEquals(listOf(allowed), fragment.rendered)
    }

    @Test fun explicitlyEmptySavedTypeListDoesNotReenableDefaultBlockedTypes() {
        context.getSharedPreferences("kejiyu", 0).edit().putString("blocked_feed_video_types", "").commit()
        install()
        val input = listOf(video(Kind.MotionComic), video(Kind.ShortPlay))
        assertSame(input, first(0, input).first)
    }

    @Test fun allBlockedStartupBatchRendersNothingAndSchedulesOnlyOneNativeRefill() {
        val activity = Robolectric.buildActivity(android.app.Activity::class.java).setup().get()
        fragment.view = View(activity).apply { activity.setContentView(this) }
        install()
        val blocked = video(Kind.MotionComic)
        assertTrue(first(0, listOf(blocked)).first.isEmpty())
        assertTrue(fragment.rendered.isEmpty())
        first(0, listOf(blocked))
        install()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(350))
        assertEquals(1, fragment.loads)
        assertTrue(fragment.rendered.isEmpty())
        activity.finish()
    }

    @Test fun followupPageAlsoFiltersBeforeItsOriginalDispatch() {
        install()
        val allowed = video(Kind.ShortPlay)
        val target = VideoFeedTabFragmentImpl::class.java.getDeclaredMethod("Mi", List::class.java)
        var calls = 0
        invoke(target, fragment, listOf(listOf(video(Kind.MotionComic), allowed))) { args ->
            calls++
            @Suppress("UNCHECKED_CAST")
            val items = args[0] as List<Any?>
            fragment.Mi(items)
            null
        }
        assertEquals(1, calls)
        assertEquals(listOf(allowed), fragment.rendered)
    }

    @Test fun alreadyLoadedPreferencesAreNotReloadedOverLiveUserSwitches() {
        install()
        val blocked = video(Kind.MotionComic)
        val allowed = video(Kind.ShortPlay)
        assertEquals(listOf(allowed), first(0, listOf(blocked, allowed)).first)
        Hooks.gBlockMotionComicOn = false
        val input = listOf(blocked, allowed)
        assertSame(input, first(0, input).first)
    }

    @Test fun partialInstallFailureCanRetryWithoutReplacingSuccessfulHooks() {
        module.rejected.add("Mi")
        assertTrue(runCatching { install() }.isFailure)
        val first = module.hooks.entries.single()
        module.rejected.clear()
        install()
        assertEquals(4, module.hooks.size)
        assertSame(first.value, module.hooks[first.key])
    }

    @Test fun internationalBranchAlsoFiltersBeforeFirstRenderAndKeepsEarlyHooks() {
        Hooks.initPrefs(context)
        PugcFilter.install(module, javaClass.classLoader!!, "com.phoenix.read.oversea.gp")
        val original = module.hooks.toMap()
        val allowed = video(Kind.ShortPlay)
        assertEquals(listOf(allowed), first(0, listOf(video(Kind.MotionComic), allowed)).first)
        assertTrue(module.hooks.keys.any { it.name == "eh" })
        assertFalse(module.hooks.keys.any { it.name == "Mi" })
        PugcFilter.install(module, javaClass.classLoader!!, "com.phoenix.read.oversea.gp")
        for ((method, hook) in original) assertSame(method.name, hook, module.hooks[method])
    }

    @Test fun nativeEmptyOrUnknownMetadataItemsAreNotInventedAsBlockedContent() {
        install()
        val unknown = Any()
        val input = listOf(null, unknown, Video(SaasVideoData()))
        val (items, selected) = first(2, input)
        assertSame(input, items)
        assertEquals(2, selected)
        assertEquals(input, fragment.rendered)
    }

}
