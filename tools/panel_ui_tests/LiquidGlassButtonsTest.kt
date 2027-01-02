package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.TextView
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class LiquidGlassButtonsTest {
    lateinit var activity: Activity
    lateinit var root: FrameLayout
    @Before fun setup() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        root = FrameLayout(activity)
        activity.setContentView(root)
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gMasterOn = true
        Hooks.gCurrentActivity = activity
        LiquidGlassBar.restoreAll()
        LiquidGlassBar.enabled = true
    }
    @After fun cleanup() {
        LiquidGlassBar.enabled = false
        LiquidGlassButtons.refresh()
        LiquidGlassBar.restoreAll()
        Hooks.gCurrentActivity = null
        activity.finish()
    }
    private fun entry(): FrameLayout {
        val view = FrameLayout(activity).apply { isClickable = true }
        view.addView(TextView(activity).apply { text = "观看完整短剧 · 全98集" })
        root.addView(view, FrameLayout.LayoutParams(300, 44))
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 400, 900)
        root.layout(0, 0, 400, 900)
        val density = activity.resources.displayMetrics.density
        view.layout(0, 100, (300 * density).toInt(), 100 + (44 * density).toInt())
        return view
    }
    @Test fun allInteractionAndSearchButtonsRemainNativeWithOriginalState() {
        for (id in listOf("frw", "fid", "ckg", "i8k", "f3_", "dv4", "search")) {
            val view = ImageView(activity).apply {
                isClickable = true
                setImageDrawable(ColorDrawable(Color.WHITE))
                background = ColorDrawable(Color.BLUE)
                transitionAlpha = 0.8f
            }
            Hooks.topNames[view] = id
            root.addView(view, FrameLayout.LayoutParams(48, 48))
            view.layout(0, 0, 48, 48)
            val background = view.background
            LiquidGlassButtons.scan(root)
            assertFalse(LiquidGlassButtons.candidate(view))
            assertNull(LiquidGlassButtons.replacementFor(view))
            assertSame(background, view.background)
            assertEquals(0.8f, view.transitionAlpha, 0f)
        }
    }
    @Test fun onlySeriesEntryGetsReplacementAndCloseRestoresOriginal() {
        val view = entry()
        val original = ColorDrawable(Color.BLUE)
        view.background = original
        LiquidGlassButtons.scan(root)
        assertTrue(LiquidGlassButtons.candidate(view))
        assertNotNull(LiquidGlassButtons.replacementFor(view))
        assertSame(original, view.background)
        LiquidGlassBar.enabled = false
        LiquidGlassButtons.refresh()
        assertNull(LiquidGlassButtons.replacementFor(view))
        assertSame(original, view.background)
    }
    @Test fun ordinaryTextDescriptionsAreNeverGlassCandidates() {
        val text = TextView(activity).apply { text = "作品介绍"; isClickable = true }
        text.layout(0, 0, 200, 50)
        assertFalse(LiquidGlassButtons.candidate(text))
        val row = entry()
        (row.getChildAt(0) as TextView).text = "热评：一段介绍"
        assertFalse(LiquidGlassButtons.candidate(row))
    }
    @Test fun seriesReplacementStillDelegatesExactlyOneClick() {
        val view = entry()
        var clicks = 0
        view.setOnClickListener { clicks++ }
        LiquidGlassButtons.scan(root)
        LiquidGlassButtons.replacementFor(view)!!.performClick()
        assertEquals(1, clicks)
    }
    @Test fun oneBarSwitchStillControlsTheSeriesGlassEffect() {
        LiquidGlassBar.enabled = false
        assertFalse(LiquidGlassButtons.enabled)
        LiquidGlassBar.enabled = true
        assertTrue(LiquidGlassButtons.enabled)
    }
    @Test @Config(qualifiers = "w400dp-h900dp") fun overseaInfoReclaimsCatalogSpaceWithoutMovingCountsOrIcons() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = 74332L
        val frame = com.dragon.read.widget.BottomTabFrameLayout(activity)
        val scale = com.dragon.read.widget.BottomTabScaleLayout(activity)
        val bar = com.dragon.read.widget.BottomTabBarLayout(activity)
        val inner = FrameLayout(activity)
        inner.addView(bar, FrameLayout.LayoutParams(-1, -1))
        scale.addView(inner, FrameLayout.LayoutParams(-1, 148))
        frame.addView(scale, FrameLayout.LayoutParams(-1, 148))
        root.addView(frame, FrameLayout.LayoutParams(-1, 148))
        val controls = FrameLayout(activity)
        Hooks.topNames[controls] = "series_controller_content_new"
        root.addView(controls, FrameLayout.LayoutParams(-1, -1))
        val source = entry()
        root.removeView(source)
        controls.addView(source, FrameLayout.LayoutParams(300, 44))
        Hooks.topNames[source] = "bottom_relate_series_container"
        (source.getChildAt(0) as TextView).text = "漫剧 · 我是一个系统 · 全98集"
        val info = FrameLayout(activity)
        Hooks.topNames[info] = "series_info_panel"
        val text = TextView(activity).apply { this.text = "作品介绍" }
        info.addView(text, FrameLayout.LayoutParams(240, 40))
        controls.addView(info, FrameLayout.LayoutParams(300, 80))
        val progress = FrameLayout(activity)
        Hooks.topNames[progress] = "short_series_seek_bar_view"
        controls.addView(progress, FrameLayout.LayoutParams(400, 20))
        val right = FrameLayout(activity)
        Hooks.topNames[right] = "right_interact_container"
        right.addView(TextView(activity).apply { this.text = "195" })
        controls.addView(right, FrameLayout.LayoutParams(48, 240))
        LiquidGlassBar.sync(frame)
        val decor = activity.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 400, 900)
        }
        root.findViewWithTag<LiquidGlassView>("KEJIYU_LIQUID_GLASS_BAR")!!.alpha = 1f
        controls.layout(0, 0, 400, 800)
        source.layout(0, 650, 300, 694)
        info.layout(0, 500, 300, 580)
        text.layout(0, 0, 240, 40)
        progress.layout(0, 750, 400, 770)
        right.layout(340, 400, 388, 640)
        LiquidGlassButtons.scan(root)
        assertNotNull(LiquidGlassButtons.replacementFor(source))
        val stage = decor.findViewWithTag<FrameLayout>("KEJIYU_GLASS_BUTTON_STAGE")!!
        stage.layout(0, 0, 400, 900)
        LiquidGlassButtons.scan(root)
        assertEquals(44f, info.translationY, 0.1f)
        repeat(4) { LiquidGlassButtons.scan(root) }
        assertEquals(44f, info.translationY, 0.1f)
        assertEquals(0f, right.translationY, 0f)
        assertEquals("195", (right.getChildAt(0) as TextView).text.toString())
        progress.layout(0, 620, 400, 640)
        LiquidGlassButtons.scan(root)
        assertEquals(32f, info.translationY, 0.1f)
        source.visibility = View.GONE
        LiquidGlassButtons.scan(root)
        assertEquals(0f, info.translationY, 0.1f)
        source.visibility = View.VISIBLE
        info.translationY = 7f
        progress.layout(0, 750, 400, 770)
        LiquidGlassButtons.scan(root)
        assertEquals(51f, info.translationY, 0.1f)
        LiquidGlassBar.enabled = false
        LiquidGlassButtons.refresh()
        assertEquals(7f, info.translationY, 0.1f)
    }

    @Test fun infoSpaceAndTranslucentShaderRemainBounded() {
        assertEquals(44f, LiquidGlassButtons.reclaimedInfoOffset(44f, 90f), 0f)
        assertEquals(0f, LiquidGlassButtons.reclaimedInfoOffset(44f, -4f), 0f)
        assertTrue(LiquidGlassButtons.translucentPanel().contains("* mask * 0.60, mask * 0.60"))
    }
    @Test fun feedCatalogTitleWithEpisodeCountGetsSeriesReplacementAndNativeClick() {
        val view = entry()
        Hooks.topNames[view] = "bottom_relate_series_container"
        Hooks.topNames[root] = CnHost.CONTROLS
        (view.getChildAt(0) as TextView).text = "漫剧 · 凡人修仙：我一块灵石涨一年修为 · 全157集"
        var clicks = 0
        view.setOnClickListener { clicks++ }
        assertTrue(LiquidGlassButtons.candidate(view))
        LiquidGlassButtons.scan(root)
        val replacement = LiquidGlassButtons.replacementFor(view)
        assertNotNull(replacement)
        replacement!!.performClick()
        assertEquals(1, clicks)
        LiquidGlassBar.enabled = false
        LiquidGlassButtons.refresh()
        assertNull(LiquidGlassButtons.replacementFor(view))
        assertEquals(1f, view.transitionAlpha, 0f)
    }

    @Test fun episodeCountInOrdinaryDescriptionIsNotASeriesEntry() {
        val view = entry()
        (view.getChildAt(0) as TextView).text = "漫剧 · 凡人修仙 · 全157集"
        assertFalse(LiquidGlassButtons.candidate(view))
        Hooks.topNames[view] = "bottom_relate_series_container"
        Hooks.topNames[root] = "unrelated_container"
        assertFalse(LiquidGlassButtons.candidate(view))
    }

    @Test fun feedCatalogHidesNativeRowOnlyWithAVisibleDockAndRestoresAfterSpeedHold() {
        val frame = com.dragon.read.widget.BottomTabFrameLayout(activity)
        val scale = com.dragon.read.widget.BottomTabScaleLayout(activity)
        val bar = com.dragon.read.widget.BottomTabBarLayout(activity)
        val inner = FrameLayout(activity)
        inner.addView(bar, FrameLayout.LayoutParams(-1, -1))
        scale.addView(inner, FrameLayout.LayoutParams(-1, 148))
        frame.addView(scale, FrameLayout.LayoutParams(-1, 148))
        root.addView(frame, FrameLayout.LayoutParams(-1, 148))
        val source = entry()
        Hooks.topNames[source] = "bottom_relate_series_container"
        Hooks.topNames[root] = CnHost.CONTROLS
        (source.getChildAt(0) as TextView).text = "漫剧 · 凡人修仙 · 全157集"
        LiquidGlassButtons.scan(root)
        val waiting = LiquidGlassButtons.replacementFor(source)!!
        assertEquals(View.INVISIBLE, waiting.visibility)
        assertEquals(1f, source.transitionAlpha, 0f)
        LiquidGlassBar.sync(frame)
        val decor = activity.window.decorView
        repeat(3) {
            decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
            decor.layout(0, 0, 1080, 1920)
        }
        val glass = root.findViewWithTag<LiquidGlassView>("KEJIYU_LIQUID_GLASS_BAR")!!
        glass.alpha = 1f
        LiquidGlassButtons.scan(root)
        val replacement = LiquidGlassButtons.replacementFor(source)!!
        val dock = LiquidGlassBar.seriesDockBounds(decor)!!
        val location = IntArray(2)
        replacement.getLocationInWindow(location)
        assertTrue(replacement.isShown)
        assertEquals(dock.left, location[0])
        assertEquals(dock.top, location[1])
        assertEquals(dock.width(), replacement.width)
        assertEquals(dock.height(), replacement.height)
        assertEquals(0f, source.transitionAlpha, 0f)
        LiquidGlassBar.onSpeedSource("LONG_PRESS", before = true)
        LiquidGlassButtons.scan(root)
        assertEquals(View.INVISIBLE, replacement.visibility)
        LiquidGlassBar.onSpeedSource("LONG_PRESS_RELEASE", before = false)
        LiquidGlassButtons.scan(root)
        assertEquals(View.VISIBLE, replacement.visibility)
        assertEquals(0f, source.transitionAlpha, 0f)
        LiquidGlassBar.enabled = false
        LiquidGlassButtons.refresh()
        assertEquals(1f, source.transitionAlpha, 0f)
    }

    @Test @Config(qualifiers="w400dp-h900dp") fun recentsKeepsPausedGlassAndCatalogUntilRealResume() {
        val oldTabs=Hooks.gBottomTabsOn
        val oldPause=Hooks.gRestoreControlsOnPause
        val oldPaused=Hooks.gVideoPaused
        val oldForeground=Hooks.gAppForeground
        try {
            Hooks.gAppForeground=true
            Hooks.gBottomTabsOn=true
            Hooks.gRestoreControlsOnPause=true
            Hooks.gVideoPaused=true
            Hooks.gPkg=TargetNames.OVERSEA_PACKAGE
            Hooks.gTargetVersionCode=74332L
            val frame=com.dragon.read.widget.BottomTabFrameLayout(activity)
            val bar=com.dragon.read.widget.BottomTabBarLayout(activity)
            bar.add(com.dragon.read.rpc.model.BottomTabBarItemType.MyProfile,"我的")
            frame.addView(bar,FrameLayout.LayoutParams(-1,50))
            root.addView(frame,FrameLayout.LayoutParams(-1,50))
            val source=entry()
            LiquidGlassBar.sync(frame)
            val decor=activity.window.decorView
            repeat(3) {
                decor.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,400,900)
            }
            val glass=root.findViewWithTag<LiquidGlassView>("KEJIYU_LIQUID_GLASS_BAR")!!
            glass.alpha=1f
            LiquidGlassButtons.scan(root)
            val button=checkNotNull(LiquidGlassButtons.replacementFor(source))
            assertTrue(button.isShown)
            assertEquals(0f,source.transitionAlpha,0f)
            Hooks.gAppForeground=false
            Hooks.stopPlaybackViewport(activity)
            LiquidGlassBar.onSpeedSource("PLAYER_RESTORE")
            source.transitionAlpha=1f
            source.translationY=2000f
            repeat(2) {
                LiquidGlassBar.prepareFrame(glass)
                LiquidGlassButtons.scan(root)
                decor.viewTreeObserver.dispatchOnPreDraw()
            }
            assertTrue("glass hidden on pause",glass.isShown)
            assertTrue("episode button reverted",button.isShown)
            assertEquals(0f,source.transitionAlpha,0f)
            assertTrue(Hooks.keepPausedViewport(activity))
            Hooks.gAppForeground=true
            LiquidGlassButtons.scan(root)
            assertEquals(View.INVISIBLE,button.visibility)
            assertEquals(1f,source.transitionAlpha,0f)
            source.translationY=0f
            LiquidGlassButtons.scan(root)
            assertTrue(button.isShown)
            assertEquals(0f,source.transitionAlpha,0f)
            Hooks.gVideoPaused=false
            LiquidGlassBar.prepareFrame(glass)
            assertFalse(glass.isShown)
        } finally {
            Hooks.gAppForeground=oldForeground
            Hooks.gBottomTabsOn=oldTabs
            Hooks.gRestoreControlsOnPause=oldPause
            Hooks.gVideoPaused=oldPaused
            Hooks.gPkg=TargetNames.CN_PACKAGE
            Hooks.gTargetVersionCode=CnHost.CODE
        }
    }

    @Test @Config(qualifiers="w400dp-h900dp") fun firstPauseUsesOneBackgroundPassForBarAndEpisodeLens() {
        val oldTabs=Hooks.gBottomTabsOn
        val oldForeground=Hooks.gAppForeground
        val oldPaused=Hooks.gVideoPaused
        val oldRestore=Hooks.gRestoreControlsOnPause
        try {
            Hooks.gAppForeground=true
            Hooks.gBottomTabsOn=true
            Hooks.gRestoreControlsOnPause=true
            Hooks.gVideoPaused=false
            val frame=com.dragon.read.widget.BottomTabFrameLayout(activity)
            val bar=com.dragon.read.widget.BottomTabBarLayout(activity)
            bar.add(com.dragon.read.rpc.model.BottomTabBarItemType.MyProfile,"我的")
            frame.addView(bar,FrameLayout.LayoutParams(-1,50))
            root.addView(frame,FrameLayout.LayoutParams(-1,50))
            val source=entry()
            var draws=0
            val counter=object:View(activity) {
                override fun draw(canvas:android.graphics.Canvas) { draws++ }
            }
            root.addView(counter,0,FrameLayout.LayoutParams(-1,-1))
            val decor=activity.window.decorView
            LiquidGlassBar.sync(frame)
            LiquidGlassButtons.scan(root)
            repeat(3) {
                decor.measure(View.MeasureSpec.makeMeasureSpec(400,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(900,View.MeasureSpec.EXACTLY))
                decor.layout(0,0,400,900)
            }
            val glass=root.findViewWithTag<LiquidGlassView>("KEJIYU_LIQUID_GLASS_BAR")!!
            val info=org.robolectric.util.ReflectionHelpers.getField<Any>(glass,"mAttachInfo")
            org.robolectric.util.ReflectionHelpers.setField(info,"mWindowVisibility",View.VISIBLE)
            Hooks.gVideoPaused=true
            glass.alpha=1f
            LiquidGlassBar.prepareFrame(glass)
            LiquidGlassButtons.scan(root)
            val button=checkNotNull(LiquidGlassButtons.replacementFor(source))
            assertTrue(button.isShown)
            repeat(3) {
                draws=0
                decor.viewTreeObserver.dispatchOnPreDraw()
                assertEquals("two independent captures in a single frame",1,draws)
            }
            Hooks.gAppForeground=false
            draws=0
            decor.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(0,draws)
        } finally {
            Hooks.gBottomTabsOn=oldTabs
            Hooks.gAppForeground=oldForeground
            Hooks.gVideoPaused=oldPaused
            Hooks.gRestoreControlsOnPause=oldRestore
        }
    }

    @Test fun catalogContainerWithoutNativeActionIsNotReplaced() {
        val source = entry()
        Hooks.topNames[source] = "bottom_relate_series_container"
        Hooks.topNames[root] = CnHost.CONTROLS
        (source.getChildAt(0) as TextView).text = "漫剧 · 凡人修仙 · 全157集"
        source.isClickable = false
        assertFalse(LiquidGlassButtons.candidate(source))
        LiquidGlassButtons.scan(root)
        assertNull(LiquidGlassButtons.replacementFor(source))
        assertEquals(1f, source.transitionAlpha, 0f)
    }

    @Test fun catalogContainerDelegatesToItsClickableChildAfterNativeRebinding() {
        val source = entry()
        Hooks.topNames[source] = "bottom_relate_series_container"
        Hooks.topNames[root] = CnHost.CONTROLS
        source.isClickable = false
        val text = source.getChildAt(0) as TextView
        text.text = "漫剧 · 凡人修仙 · 全157集"
        var first = 0
        var second = 0
        text.setOnClickListener { first++ }
        LiquidGlassButtons.scan(root)
        val replacement = LiquidGlassButtons.replacementFor(source)!!
        replacement.performClick()
        assertEquals(1, first)
        text.setOnClickListener { second++ }
        replacement.performClick()
        assertEquals(1, first)
        assertEquals(1, second)
    }

}
