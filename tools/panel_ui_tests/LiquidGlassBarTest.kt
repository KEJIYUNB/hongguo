package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.dragon.read.widget.BottomTabBarLayout
import com.dragon.read.widget.BottomTabFrameLayout
import com.dragon.read.widget.BottomTabScaleLayout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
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
class LiquidGlassBarTest {
    private lateinit var activity: Activity
    private lateinit var container: FrameLayout
    private lateinit var frame: BottomTabFrameLayout
    private lateinit var scale: BottomTabScaleLayout
    private lateinit var bar: BottomTabBarLayout
    private lateinit var frameBackground: ColorDrawable
    private lateinit var barBackground: ColorDrawable

    @Before fun setup() {
        ProgressPin.stop()
        ProgressPin.enabled = false
        LiquidGlassBar.restoreAll()
        LiquidGlassBar.enabled = true
        Hooks.gMasterOn = true
        Hooks.gBottomTabsIndividual = false
        Hooks.gHiddenBottomTabs = emptySet()
        activity = Robolectric.buildActivity(Activity::class.java).setup().visible().get()
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gCurrentActivity = activity
        frameBackground = ColorDrawable(Color.WHITE)
        barBackground = ColorDrawable(Color.BLACK)
        container = FrameLayout(activity)
        frame = BottomTabFrameLayout(activity).apply { background = frameBackground }
        scale = BottomTabScaleLayout(activity)
        bar = BottomTabBarLayout(activity).apply { background = barBackground }
        val inner = FrameLayout(activity)
        inner.addView(bar, FrameLayout.LayoutParams(-1, -1))
        scale.addView(inner, FrameLayout.LayoutParams(-1, 148))
        frame.addView(scale, FrameLayout.LayoutParams(-1, 148))
        container.addView(frame, FrameLayout.LayoutParams(-1, 148))
        activity.setContentView(container)
    }

    @After fun cleanup() {
        ProgressPin.stop()
        ProgressPin.enabled = false
        LiquidGlassBar.restoreAll()
        LiquidGlassBar.enabled = false
        Hooks.gBottomTabsIndividual = false
        Hooks.gHiddenBottomTabs = emptySet()
        Hooks.gCurrentActivity = null
        Hooks.gPkg = TargetNames.CN_PACKAGE
        Hooks.gTargetVersionCode = CnHost.CODE
    }

    private fun glassChild(): View? {
        for (index in 0 until container.childCount) {
            val child = container.getChildAt(index)
            if (child.tag == "KEJIYU_LIQUID_GLASS_BAR") return child
        }
        return null
    }

    @Test fun allMainPagesReleaseOnlyNativeBottomTabMarginAndRestore() {
        val root = FrameLayout(activity)
        val pages = FrameLayout(activity)
        Hooks.topNames[pages] = "dxn"
        val theatre = FrameLayout(activity)
        val mineRoot = FrameLayout(activity)
        val mineContent = FrameLayout(activity)
        val unrelated = FrameLayout(activity)
        val tabHeight = 148
        frame.layout(0, 652, 480, 800)
        pages.addView(theatre, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = tabHeight + 1 })
        mineRoot.addView(mineContent, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = tabHeight })
        pages.addView(mineRoot, FrameLayout.LayoutParams(-1, -1))
        pages.addView(unrelated, FrameLayout.LayoutParams(-1, 80).apply { bottomMargin = tabHeight })
        root.addView(pages, FrameLayout.LayoutParams(-1, -1))
        (container.parent as? ViewGroup)?.removeView(container)
        root.addView(container, FrameLayout.LayoutParams(-1, -1))
        activity.setContentView(root)
        LiquidGlassBar.sync(frame)
        assertEquals(0, (theatre.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        assertEquals(0, (mineContent.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        assertEquals(tabHeight, (unrelated.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        repeat(5) { LiquidGlassBar.sync(frame) }
        assertEquals(0, (theatre.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        (theatre.layoutParams as FrameLayout.LayoutParams).bottomMargin = tabHeight
        val latePage = FrameLayout(activity)
        pages.addView(latePage, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = tabHeight })
        LiquidGlassBar.sync(frame)
        assertEquals(0, (theatre.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        assertEquals(0, (latePage.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        LiquidGlassBar.enabled = false
        LiquidGlassBar.sync(frame)
        assertEquals(tabHeight, (theatre.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        assertEquals(tabHeight, (latePage.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        assertEquals(tabHeight, (mineContent.layoutParams as FrameLayout.LayoutParams).bottomMargin)
    }

    @Test fun overseaMineReachesWindowBottomAndRestoresWithNativeBar() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = 74332L
        val root = FrameLayout(activity)
        val pages = FrameLayout(activity)
        Hooks.topNames[root] = "root_layout"
        Hooks.topNames[pages] = "fragment_frame"
        val mine = FrameLayout(activity)
        val preview = FrameLayout(activity).apply { setPadding(0, 0, 0, 148) }
        Hooks.topNames[preview] = "fl_pre_play_container"
        val mineParams = FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 148 }
        pages.addView(mine, mineParams)
        root.addView(pages, FrameLayout.LayoutParams(-1, -1))
        root.addView(preview, FrameLayout.LayoutParams(-1, -1))
        (container.parent as ViewGroup).removeView(container)
        root.addView(container, FrameLayout.LayoutParams(-1, -2))
        activity.setContentView(root)
        fun layoutPage() {
            pages.measure(View.MeasureSpec.makeMeasureSpec(1264, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2780, View.MeasureSpec.EXACTLY))
            pages.layout(0, 0, 1264, 2780)
        }
        frame.layout(0, 0, 1264, 148)
        layoutPage()
        assertEquals(2632, mine.bottom)
        LiquidGlassBar.sync(frame)
        layoutPage()
        assertEquals(2780, mine.bottom)
        assertEquals(148, preview.paddingBottom)
        mineParams.bottomMargin = 148
        LiquidGlassBar.prepareFrame(glassChild() as LiquidGlassView)
        assertEquals(0, mineParams.bottomMargin)
        LiquidGlassBar.enabled = false
        LiquidGlassBar.sync(frame)
        layoutPage()
        assertEquals(2632, mine.bottom)
    }

    @Test fun overseaLateTheatreOnlyReclaimsTheMeasuredBarMargin() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = 74332L
        val root = FrameLayout(activity)
        val pages = FrameLayout(activity)
        Hooks.topNames[root] = "root_layout"
        Hooks.topNames[pages] = "fragment_frame"
        root.addView(pages, FrameLayout.LayoutParams(-1, -1))
        (container.parent as ViewGroup).removeView(container)
        root.addView(container, FrameLayout.LayoutParams(-1, -2))
        activity.setContentView(root)
        frame.layout(0, 0, 500, 96)
        LiquidGlassBar.sync(frame)
        val theatre = FrameLayout(activity)
        Hooks.topNames[theatre] = "video_mall_container"
        pages.addView(theatre, FrameLayout.LayoutParams(-1, -1))
        val content = FrameLayout(activity)
        Hooks.topNames[content] = "behavior_content_layout"
        val native = FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 96 }
        val other = FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 32 }
        val floating = FrameLayout.LayoutParams(-1, 70).apply { bottomMargin = 96 }
        theatre.addView(content, native)
        theatre.addView(View(activity), other)
        pages.addView(View(activity), floating)
        repeat(2) { LiquidGlassBar.prepareFrame(glassChild() as LiquidGlassView) }
        assertEquals(0, native.bottomMargin)
        assertEquals(32, other.bottomMargin)
        assertEquals(96, floating.bottomMargin)
        native.bottomMargin = 60
        LiquidGlassBar.sync(frame)
        LiquidGlassBar.restoreAll()
        assertEquals(60, native.bottomMargin)
    }

    @Test fun supportedForCnCurrentAndOversea74332() {
        assertTrue(LiquidGlassBar.supported())
        Hooks.gTargetVersionCode = 75117L
        assertFalse(LiquidGlassBar.supported())
        Hooks.gTargetVersionCode = CnHost.CODE
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        assertFalse(LiquidGlassBar.supported())
        Hooks.gTargetVersionCode = 74332L
        assertTrue(LiquidGlassBar.supported())
        Hooks.gTargetVersionCode = 74331L
        assertFalse(LiquidGlassBar.supported())
        Hooks.gPkg = TargetNames.CN_PACKAGE
        assertFalse(LiquidGlassBar.supported())
    }

    @Test fun syncRetriesPlacementAfterInitiallyZeroSizedContainer() {
        LiquidGlassBar.sync(frame)
        val glass=glassChild() as LiquidGlassView
        assertEquals(0,glass.layoutParams.width)
        container.layout(0,0,1080,1920)
        glass.layoutParams.width=0
        glass.layoutParams.height=0
        LiquidGlassBar.sync(frame)
        assertTrue(glass.layoutParams.width>0)
        assertTrue(glass.layoutParams.height>0)
    }

    @Test fun attachHidesNativeBarAndAddsFloatingGlassToContainer() {
        LiquidGlassBar.sync(frame)
        assertEquals(View.INVISIBLE, frame.visibility)
        assertEquals(1, frame.childCount)
        assertNotNull(glassChild())
        assertSame(frame, container.getChildAt(0))
        assertSame(frameBackground, frame.background)
        assertEquals(0, frameBackground.alpha)
        assertNull(bar.background)
        assertFalse(frame.getClipChildren())
    }

    @Test fun restoreBringsBackNativeBarAndRemovesGlass() {
        LiquidGlassBar.sync(frame)
        LiquidGlassBar.restoreAll()
        assertEquals(View.VISIBLE, frame.visibility)
        assertEquals(1, container.childCount)
        assertNull(glassChild())
        assertSame(frameBackground, frame.background)
        assertEquals(255, frameBackground.alpha)
        assertSame(barBackground, bar.background)
        assertTrue(frame.getClipChildren())
    }

    @Test fun disabledSyncRestoresNativeBar() {
        LiquidGlassBar.sync(frame)
        assertNotNull(glassChild())
        LiquidGlassBar.enabled = false
        LiquidGlassBar.sync(frame)
        assertNull(glassChild())
        assertEquals(View.VISIBLE, frame.visibility)
        assertSame(frameBackground, frame.background)
        assertEquals(255, frameBackground.alpha)
    }

    @Test fun wrongVersionDoesNotAttach() {
        Hooks.gTargetVersionCode = 75117L
        LiquidGlassBar.sync(frame)
        assertNull(glassChild())
        assertEquals(View.VISIBLE, frame.visibility)
        assertSame(frameBackground, frame.background)
    }

    @Test fun repeatedSyncKeepsSingleGlass() {
        LiquidGlassBar.sync(frame)
        LiquidGlassBar.sync(frame)
        LiquidGlassBar.sync(frame)
        assertEquals(2, container.childCount)
        assertNotNull(glassChild())
    }

    @Test fun barNestedInsideIntermediateContainerIsStillFound() {
        val inner = scale.getChildAt(0) as FrameLayout
        assertSame(bar, inner.getChildAt(0))
        LiquidGlassBar.sync(frame)
        assertNotNull(glassChild())
        assertNull(bar.background)
        assertSame(frameBackground, frame.background)
        assertEquals(0, frameBackground.alpha)
    }

    @Test fun unrelatedViewsAreIgnored() {
        val other = FrameLayout(activity)
        LiquidGlassBar.sync(other)
        LiquidGlassBar.sync(null)
        assertEquals(0, other.childCount)
        assertNull(glassChild())
        assertEquals(View.VISIBLE, frame.visibility)
    }

    @Test fun reclaimsReserveOnlyForEnabledSupportedHomePager() {
        val plain = FrameLayout(activity)
        assertFalse(LiquidGlassBar.reclaimsReserve(plain))
        LiquidGlassBar.enabled = false
        assertFalse(LiquidGlassBar.reclaimsReserve(plain))
        LiquidGlassBar.enabled = true
        Hooks.gTargetVersionCode = 75117L
        assertFalse(LiquidGlassBar.reclaimsReserve(plain))
    }

    @Test fun refreshReserveWithoutActivityKeepsGlass() {
        LiquidGlassBar.sync(frame)
        Hooks.gCurrentActivity = null
        LiquidGlassBar.refreshReserve()
        assertNotNull(glassChild())
        assertSame(frame, container.getChildAt(0))
    }

    private fun placeGlass(): LiquidGlassView {
        LiquidGlassBar.sync(frame)
        val specW = View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY)
        val specH = View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY)
        repeat(3) {
            container.measure(specW, specH)
            container.layout(0, 0, 1080, 1920)
        }
        val view = glassChild() as LiquidGlassView
        val lp = view.layoutParams
        view.measure(View.MeasureSpec.makeMeasureSpec(lp.width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(lp.height, View.MeasureSpec.EXACTLY))
        view.layout(0, 0, lp.width, lp.height)
        return view
    }

    @Test @Config(sdk=[34], shadows=[HistorySamplingShadow::class])
    fun hiddenBarPreparesShadersBeforeFirstPauseAndCancelsOnRelease() {
        val oldTabs=Hooks.gBottomTabsOn
        val oldPaused=Hooks.gVideoPaused
        try {
            Hooks.gBottomTabsOn=true
            Hooks.gVideoPaused=false
            populateTabs()
            val glass=placeGlass()
            assertEquals(View.INVISIBLE,glass.visibility)
            val main=org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            main.idleFor(java.time.Duration.ofMillis(500))
            assertTrue(org.robolectric.util.ReflectionHelpers.getField<Boolean>(glass,"shaderReady"))
            val page=org.robolectric.util.ReflectionHelpers.getField<Any>(glass,"page")
            Hooks.gVideoPaused=true
            LiquidGlassBar.prepareFrame(glass)
            assertSame(page,org.robolectric.util.ReflectionHelpers.getField<Any>(glass,"page"))
            LiquidGlassBar.restoreAll()
            Hooks.gVideoPaused=false
            val next=placeGlass()
            LiquidGlassBar.restoreAll()
            main.idleFor(java.time.Duration.ofMillis(500))
            assertFalse(org.robolectric.util.ReflectionHelpers.getField<Boolean>(next,"shaderAttempted"))
        } finally {
            Hooks.gBottomTabsOn=oldTabs
            Hooks.gVideoPaused=oldPaused
        }
    }

    @Test fun compactPanelUses56DpHeightAnd12DpFloatingGap() {
        val view = placeGlass()
        val density = view.resources.displayMetrics.density
        val overflow = view.layoutOverflowPx
        val lp = view.layoutParams as FrameLayout.LayoutParams
        assertEquals((56f * density).toInt() + 2 * overflow, lp.height)
        assertEquals((12f * density).toInt() - overflow, lp.bottomMargin)
        assertEquals(LiquidGlassBar.navigationWidth(1080, density) + 2 * overflow, lp.width)
        assertEquals(false, container.clipChildren)
        assertEquals(false, container.clipToPadding)
    }

    @Test fun restoringAlsoRestoresContainerClipping() {
        container.clipChildren = true
        container.clipToPadding = true
        placeGlass()
        LiquidGlassBar.restoreAll()
        assertTrue(container.clipChildren)
        assertTrue(container.clipToPadding)
    }

    @Test fun tapAndDragCommitHostTabOnlyAtRelease() {
        val view = placeGlass()
        view.setTabs(listOf(LiquidGlassTab(null, "首页", null), LiquidGlassTab(null, "我的", null)), 0)
        val overflow = view.layoutOverflowPx.toFloat()
        val width = view.width - 2f * overflow
        val y = view.height / 2f
        val x = overflow + width * 0.75f
        val clicks = ArrayList<Int>()
        view.onTabClick = { clicks.add(it) }
        fun event(action: Int, at: Float, time: Long) {
            android.view.MotionEvent.obtain(0L, time, action, at, y, 0).let {
                view.onTouchEvent(it)
                it.recycle()
            }
        }
        event(android.view.MotionEvent.ACTION_DOWN, x, 0L)
        assertTrue(clicks.isEmpty())
        event(android.view.MotionEvent.ACTION_UP, x, 16L)
        assertEquals(listOf(1), clicks)
        assertEquals(1, view.selectedIndex())
        view.setSelectedTab(1, false)
        event(android.view.MotionEvent.ACTION_DOWN, x, 32L)
        event(android.view.MotionEvent.ACTION_MOVE, overflow + width * 0.25f, 64L)
        assertEquals(listOf(1), clicks)
        event(android.view.MotionEvent.ACTION_UP, overflow + width * 0.25f, 80L)
        assertEquals(listOf(1, 0), clicks)
        assertEquals(0, view.selectedIndex())
    }

    @Test fun transparentOverflowDoesNotStealPageTouches() {
        val view = placeGlass()
        view.setTabs(listOf(LiquidGlassTab(null, "首页", null)), 0)
        val event = android.view.MotionEvent.obtain(0L, 0L, android.view.MotionEvent.ACTION_DOWN, 0f, 0f, 0)
        assertFalse(view.onTouchEvent(event))
        event.recycle()
    }

    @Test fun releasedViewDropsSnapshotAndAnimationResources() {
        val view = placeGlass()
        view.setTabs(listOf(LiquidGlassTab(null, "首页", null)), 0)
        val bitmap = android.graphics.Bitmap.createBitmap(10, 10, android.graphics.Bitmap.Config.ARGB_8888)
        val field = LiquidGlassView::class.java.getDeclaredField("snapshotBitmap").apply { isAccessible = true }
        field.set(view, bitmap)
        view.release()
        assertNull(field.get(view))
        val released = LiquidGlassView::class.java.getDeclaredField("released").apply { isAccessible = true }
        assertEquals(true, released.get(view))
    }

    @Test fun springSettlesAndStopRemovesFrameWork() {
        val spring = LiquidSpringAnim(1000f, 1f, 0.001f) {}
        spring.snapTo(0f)
        spring.animateTo(2f)
        assertTrue(spring.running)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofSeconds(2))
        assertEquals(2f, spring.value, 0.001f)
        assertFalse(spring.running)
        spring.animateTo(0f)
        spring.stop()
        assertFalse(spring.running)
    }

    @Test fun captureExclusionSkipsTheWholeGlassDraw() {
        val view = placeGlass()
        view.background = ColorDrawable(Color.RED)
        val bitmap = android.graphics.Bitmap.createBitmap(view.width, view.height, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = android.graphics.Canvas(bitmap)
        view.draw(canvas)
        assertEquals(Color.RED, bitmap.getPixel(view.width / 2, view.height / 2))
        bitmap.eraseColor(Color.TRANSPARENT)
        val field = LiquidGlassView::class.java.getDeclaredField("capturing").apply { isAccessible = true }
        field.setBoolean(view, true)
        try {
            view.draw(canvas)
            assertEquals(Color.TRANSPARENT, bitmap.getPixel(view.width / 2, view.height / 2))
        } finally {
            field.setBoolean(view, false)
        }
    }

    @Test fun springSnapCancelsPreviousTarget() {
        val spring = LiquidSpringAnim(1000f, 1f, 0.001f) {}
        spring.animateTo(3f)
        spring.snapTo(1f)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper())
            .idleFor(java.time.Duration.ofMillis(500))
        assertEquals(1f, spring.value, 0f)
        assertEquals(1f, spring.target, 0f)
        assertFalse(spring.running)
    }

    private fun populateTabs() {
        val types = com.dragon.read.rpc.model.BottomTabBarItemType.values()
        val titles = listOf("首页", "看剧", "商城", "福利", "我的")
        types.forEachIndexed { index, type -> bar.add(type, titles[index]) }
    }

    @Test fun currentKmpRendererKeepsNativeTitlesAfterGlassTakeover() {
        bar.kmp = true
        populateTabs()
        assertEquals(listOf("首页", "看剧", "商城", "福利", "我的"),
            LiquidGlassBar.readTabs(bar).map { it.title })
        LiquidGlassBar.sync(frame)
        val glass = glassChild() as LiquidGlassView
        assertEquals(5, glass.tabs().size)
        assertEquals(View.INVISIBLE, frame.visibility)
        repeat(3) { LiquidGlassBar.sync(frame) }
        assertEquals(listOf("首页", "看剧", "商城", "福利", "我的"), glass.tabs().map { it.title })
    }

    @Test fun glassUsesTheSameHiddenKeysAsNativeTabs() {
        populateTabs()
        Hooks.gBottomTabsIndividual = true
        Hooks.gHiddenBottomTabs = setOf("type:BookStore", "type:LuckyBenefit", "type:ShopMall")
        assertEquals(listOf("首页", "我的"), LiquidGlassBar.readTabs(bar).map { it.title })
        Hooks.gHiddenBottomTabs = setOf("type:VideoSeriesFeedTab")
        assertEquals(listOf("看剧", "商城", "福利", "我的"), LiquidGlassBar.readTabs(bar).map { it.title })
        Hooks.gBottomTabsIndividual = false
        assertEquals(5, LiquidGlassBar.readTabs(bar).size)
    }

    @Test fun duplicateHostEntriesProduceOneGlassTabPerType() {
        populateTabs()
        populateTabs()
        assertEquals(listOf("首页", "看剧", "商城", "福利", "我的"), LiquidGlassBar.readTabs(bar).map { it.title })
    }

    @Test fun locallyHiddenButtonsAreExcludedDespiteInvisibleAncestor() {
        populateTabs()
        frame.visibility = View.INVISIBLE
        bar.buttons[1].getView().visibility = View.GONE
        assertEquals(listOf("首页", "商城", "福利", "我的"), LiquidGlassBar.readTabs(bar).map { it.title })
    }

    @Test fun hidingAllClearsPreviouslyPopulatedGlassTabs() {
        populateTabs()
        LiquidGlassBar.sync(frame)
        val view = glassChild() as LiquidGlassView
        assertEquals(5, view.tabs().size)
        Hooks.gBottomTabsIndividual = true
        Hooks.gHiddenBottomTabs = com.dragon.read.rpc.model.BottomTabBarItemType.values().map { "type:${it.name}" }.toSet()
        LiquidGlassBar.sync(frame)
        assertTrue(view.tabs().isEmpty())
        Hooks.gHiddenBottomTabs = setOf("type:LuckyBenefit")
        LiquidGlassBar.sync(frame)
        assertEquals(listOf("首页", "看剧", "商城", "我的"), view.tabs().map { it.title })
    }

    @Test fun preDrawCaptureListenerIsRemovedOnRelease() {
        val view = placeGlass()
        val observer = LiquidGlassView::class.java.getDeclaredField("captureObserver").apply { isAccessible = true }
        assertNotNull(observer.get(view))
        view.release()
        assertNull(observer.get(view))
    }

    @Test fun repeatedCapturesHaveNoFiftyMillisecondThrottle() {
        val root = activity.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 1920)
        val view = placeGlass()
        val attach = org.robolectric.util.ReflectionHelpers.getField<Any>(view, "mAttachInfo")
        org.robolectric.util.ReflectionHelpers.setField(attach, "mWindowVisibility", View.VISIBLE)
        val snapshot = LiquidGlassView::class.java.getDeclaredField("snapshotBitmap").apply { isAccessible = true }
        view.requestBackdrop()
        val first = snapshot.get(view)
        assertNotNull("attached=${view.isAttachedToWindow} shown=${view.isShown} window=${view.windowVisibility} root=${view.rootView.width}x${view.rootView.height} view=${view.width}x${view.height}", first)
        view.requestBackdrop()
        val second = snapshot.get(view)
        assertNotNull(second)
        assertTrue(first !== second)
        view.requestBackdrop()
        assertSame(first, snapshot.get(view))
        view.requestBackdrop()
        assertSame(second, snapshot.get(view))
        LiquidGlassBar.sync(frame)
        assertSame(second, snapshot.get(view))
    }

    @Test fun customShoppingBagRendersBothNavigationColors() {
        val view = LiquidGlassView(activity)
        for (color in listOf(Color.GRAY, 0xFFFF6B52.toInt())) {
            val bitmap = android.graphics.Bitmap.createBitmap(120, 120, android.graphics.Bitmap.Config.ARGB_8888)
            val canvas = android.graphics.Canvas(bitmap)
            view.drawShopIcon(canvas, 60f, 60f, color)
            val recorded = org.robolectric.Shadows.shadowOf(canvas)
            assertEquals(1, recorded.roundRectPaintHistoryCount)
            assertEquals(1, recorded.arcPaintHistoryCount)
            assertEquals(color and 0x00FFFFFF, recorded.getDrawnRoundRect(0).paint.color and 0x00FFFFFF)
            assertEquals(color and 0x00FFFFFF, recorded.getDrawnArc(0).paint.color and 0x00FFFFFF)
            assertEquals(97, recorded.getDrawnRoundRect(0).paint.alpha)
            assertEquals(97, recorded.getDrawnArc(0).paint.alpha)
            bitmap.recycle()
        }
    }

    @Test fun startupDrawGuardReadsSavedPreferenceBeforeQueryCompletes() {
        val original = Hooks.gNames
        val prefs = activity.getSharedPreferences("kejiyu", 0)
        val info = android.content.pm.PackageInfo().apply {
            packageName = TargetNames.CN_PACKAGE
            longVersionCode = CnHost.CODE
        }
        org.robolectric.Shadows.shadowOf(activity.packageManager).installPackage(info)
        try {
            Hooks.gNames = original.copy(glassFrameClass = "")
            prefs.edit().putBoolean(LiquidGlassBar.PREF, true).commit()
            assertTrue(LiquidGlassBar.suppressesStartupDraw(frame))
            assertFalse(LiquidGlassBar.suppressesStartupDraw(container))
            prefs.edit().putBoolean(LiquidGlassBar.PREF, false).commit()
            assertFalse(LiquidGlassBar.suppressesStartupDraw(frame))
            prefs.edit().putBoolean(LiquidGlassBar.PREF, true).commit()
            Hooks.gNames = original.copy(glassNavigateMethod = "")
            assertTrue(LiquidGlassBar.suppressesStartupDraw(frame))
            Hooks.gNames = original
            LiquidGlassBar.enabled = false
            assertTrue(LiquidGlassBar.suppressesStartupDraw(frame))
            LiquidGlassBar.enabled = true
            assertFalse(LiquidGlassBar.suppressesStartupDraw(frame))
        } finally {
            LiquidGlassBar.enabled = true
            Hooks.gNames = original
            prefs.edit().remove(LiquidGlassBar.PREF).commit()
        }
    }

    private fun installOverseaFrame(version: Long = 74332L) {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = version
        Hooks.topNames[frame] = "bottom_bar_layout"
        val module = xyz.kejiyu.hongguo.MainHook()
        LiquidGlassBar.install(module, frame.javaClass.classLoader)
        val constructor = frame.javaClass.getDeclaredConstructor(android.content.Context::class.java, android.util.AttributeSet::class.java)
        val init = checkNotNull(module.constructors[constructor])
        container.removeView(frame)
        init.intercept(object : io.github.libxposed.api.XposedInterface.Chain {
            override val thisObject: Any = frame
            override val args: List<Any?> = listOf(activity, null)
            override fun proceed(): Any? = null
        })
        container.addView(frame, 0, FrameLayout.LayoutParams(-1, 148))
    }

    @Test fun overseaFirstFrameWaitsForQueryAndHandsOffWithoutFlashing() {
        val names = Hooks.gNames
        val prefs = activity.getSharedPreferences("kejiyu", 0)
        val info = android.content.pm.PackageInfo().apply {
            packageName = TargetNames.OVERSEA_PACKAGE
            longVersionCode = 74332L
        }
        org.robolectric.Shadows.shadowOf(activity.packageManager).installPackage(info)
        prefs.edit().putBoolean(LiquidGlassBar.PREF, true).commit()
        try {
            LiquidGlassBar.enabled = false
            Hooks.gNames = names.copy(glassNavigateMethod = "")
            installOverseaFrame(-1L)
            container.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(View.INVISIBLE, frame.visibility)
            assertNull(glassChild())
            Hooks.gTargetVersionCode = 74332L
            Hooks.gNames = names
            LiquidGlassBar.enabled = true
            frame.visibility = View.VISIBLE
            container.viewTreeObserver.dispatchOnPreDraw()
            assertNotNull(glassChild())
            assertEquals(View.INVISIBLE, frame.visibility)
            LiquidGlassBar.enabled = false
            LiquidGlassBar.restoreAll()
            assertEquals(View.VISIBLE, frame.visibility)
        } finally {
            Hooks.gNames = names
            prefs.edit().remove(LiquidGlassBar.PREF).commit()
        }
    }

    @Test fun overseaStartupTimeoutDoesNotLeaveNativeTabsHidden() {
        val names = Hooks.gNames
        val prefs = activity.getSharedPreferences("kejiyu", 0)
        prefs.edit().putBoolean(LiquidGlassBar.PREF, true).commit()
        try {
            Hooks.gNames = names.copy(glassNavigateMethod = "")
            installOverseaFrame()
            container.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(View.INVISIBLE, frame.visibility)
            org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(5, java.util.concurrent.TimeUnit.SECONDS)
            container.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(View.VISIBLE, frame.visibility)
            assertNull(glassChild())
        } finally {
            Hooks.gNames = names
            prefs.edit().remove(LiquidGlassBar.PREF).commit()
        }
    }

    @Test fun overseaStartupStopsOnDisableOrDetachWithoutWaitingForTimeout() {
        val names = Hooks.gNames
        try {
            Hooks.gNames = names.copy(glassNavigateMethod = "")
            installOverseaFrame()
            container.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(View.INVISIBLE, frame.visibility)
            container.removeView(frame)
            assertEquals(View.VISIBLE, frame.visibility)
            container.addView(frame)
            container.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(View.INVISIBLE, frame.visibility)
            LiquidGlassBar.enabled = false
            container.viewTreeObserver.dispatchOnPreDraw()
            assertEquals(View.VISIBLE, frame.visibility)
        } finally { Hooks.gNames = names }
    }

    @Test fun overseaStartupDoesNotTouchUnknownVersions() {
        installOverseaFrame(74333L)
        container.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(View.VISIBLE, frame.visibility)
        assertNull(glassChild())
    }

    @Test fun overseaNativeReshowIsStoppedBeforeBackdropSampling() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = 74332L
        assertFalse(LiquidGlassBar.blockOverseaReshow(frame))
        val glass = placeGlass()
        assertTrue(LiquidGlassBar.blockOverseaReshow(frame))
        assertFalse(LiquidGlassBar.blockOverseaReshow(scale))
        repeat(3) {
            frame.visibility = View.VISIBLE
            LiquidGlassBar.prepareFrame(glass)
            assertEquals(View.INVISIBLE, frame.visibility)
        }
        assertSame(glass, glassChild())
        LiquidGlassBar.restoreAll()
        assertFalse(LiquidGlassBar.blockOverseaReshow(frame))
        assertEquals(View.VISIBLE, frame.visibility)
    }

    @Test fun nativeDrawIsSuppressedOnlyWhileReplacementIsAttached() {
        assertFalse(LiquidGlassBar.suppressesNativeDraw(frame))
        placeGlass()
        assertTrue(LiquidGlassBar.suppressesNativeDraw(frame))
        LiquidGlassBar.restoreAll()
        assertFalse(LiquidGlassBar.suppressesNativeDraw(frame))
    }

    class DetachedIcons(context: android.content.Context) {
        @JvmField val normal = android.widget.ImageView(context)
        @JvmField val selected = android.widget.ImageView(context).apply { setImageDrawable(ColorDrawable(Color.BLUE)) }
        fun icon() = normal
    }

    @Test fun detachedSelectedIconIsUsedWhenNormalGetterIsEmpty() {
        assertNotNull(LiquidGlassBar.readIcon(DetachedIcons(activity), FrameLayout(activity)))
    }

    @Test fun mallPagePaddingIsReclaimedAndRestored() {
        val root = FrameLayout(activity)
        val pages = FrameLayout(activity)
        Hooks.topNames[pages] = "dxn"
        val mall = FrameLayout(activity)
        Hooks.topNames[mall] = "fwk"
        mall.setPadding(3, 4, 5, 148)
        val pageRoot = FrameLayout(activity)
        val pager = FrameLayout(activity)
        pager.addView(mall, FrameLayout.LayoutParams(-1, -1))
        pageRoot.addView(pager, FrameLayout.LayoutParams(-1, -1))
        pages.addView(pageRoot, FrameLayout.LayoutParams(-1, -1))
        root.addView(pages, FrameLayout.LayoutParams(-1, -1))
        (container.parent as? ViewGroup)?.removeView(container)
        root.addView(container, FrameLayout.LayoutParams(-1, -1))
        activity.setContentView(root)
        frame.layout(0, 652, 480, 800)
        LiquidGlassBar.sync(frame)
        assertEquals(0, mall.paddingBottom)
        assertEquals(3, mall.paddingLeft)
        LiquidGlassBar.restoreAll()
        assertEquals(148, mall.paddingBottom)
    }

    @Test fun iconCanBeFoundInsideButtonViewWithoutKGetter() {
        val button = FrameLayout(activity)
        val image = android.widget.ImageView(activity)
        image.setImageDrawable(ColorDrawable(Color.BLUE))
        button.addView(image)
        assertNotNull(LiquidGlassBar.readIcon(Any(), button))
    }

    @Test fun drawableWithoutConstantStateIsCopiedWithoutMutatingBounds() {
        val drawable = object : android.graphics.drawable.Drawable() {
            override fun draw(canvas: android.graphics.Canvas) {
                canvas.drawColor(Color.BLUE)
            }
            override fun setAlpha(alpha: Int) {}
            override fun setColorFilter(filter: android.graphics.ColorFilter?) {}
            override fun getOpacity(): Int = android.graphics.PixelFormat.OPAQUE
        }
        drawable.setBounds(1, 2, 30, 40)
        val image = android.widget.ImageView(activity)
        image.setImageDrawable(drawable)
        assertNotNull(LiquidGlassBar.readIcon(Any(), image))
        assertEquals(android.graphics.Rect(1, 2, 30, 40), drawable.bounds)
    }

    @Test fun asynchronouslyLoadedIconUpdatesWithoutResettingSelectedTab() {
        val view = placeGlass()
        view.setTabs(listOf(LiquidGlassTab(null, "首页", null), LiquidGlassTab(null, "商城", null)), 1)
        val icon = ColorDrawable(Color.BLUE)
        view.updateIcon(1, icon)
        assertSame(icon, view.tabs()[1].icon)
        assertEquals(1, view.selectedIndex())
    }

    @Test fun bottomMaskIsHiddenAndRestoredWithoutChangingItsSize() {
        val edge = com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout(activity)
        val mask = View(activity)
        Hooks.topNames[mask] = "aso"
        edge.addView(mask, FrameLayout.LayoutParams(400, 55))
        assertTrue(LiquidGlassBar.isBackdropMask(mask))
        LiquidGlassBar.syncBackdropMasks(edge)
        assertEquals(View.INVISIBLE, mask.visibility)
        assertEquals(55, mask.layoutParams.height)
        LiquidGlassBar.syncBackdropMasks(edge)
        LiquidGlassBar.restoreAll()
        assertEquals(View.VISIBLE, mask.visibility)
    }

    @Test fun sameMaskIdElsewhereDoesNotHideUnrelatedContent() {
        val other = FrameLayout(activity)
        val mask = View(activity)
        Hooks.topNames[mask] = "aso"
        other.addView(mask)
        LiquidGlassBar.syncBackdropMasks(other)
        assertEquals(View.VISIBLE, mask.visibility)
    }

    @Test fun overseaBottomMaskUsesItsOwnResourceNameAndRestores() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = 74332L
        val edge = com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout(activity)
        val mask = View(activity)
        Hooks.topNames[mask] = "bottom_tab_mask"
        edge.addView(mask, FrameLayout.LayoutParams(400, 165))
        val unrelated = View(activity)
        Hooks.topNames[unrelated] = "bottom_tab_mask"
        container.addView(unrelated)
        LiquidGlassBar.syncBackdropMasks(edge)
        LiquidGlassBar.syncBackdropMasks(container)
        assertEquals(View.INVISIBLE, mask.visibility)
        assertEquals(165, mask.layoutParams.height)
        assertEquals(View.VISIBLE, unrelated.visibility)
        LiquidGlassBar.restoreAll()
        assertEquals(View.VISIBLE, mask.visibility)
        Hooks.gTargetVersionCode = 74331L
        LiquidGlassBar.syncBackdropMasks(edge)
        assertEquals(View.VISIBLE, mask.visibility)
    }

    @Test fun overseaControlClearanceTracksGlassAndRestoresNativeMargin() {
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = 74332L
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 1080, 1920)
        placeGlass()
        val touch = com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView(activity)
        val pager = com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container(activity)
        val holder = com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout(activity)
        val controls = androidx.constraintlayout.widget.ConstraintLayout(activity)
        controls.id = View.generateViewId()
        Hooks.topNames[touch] = "touch_listen_view"
        Hooks.topNames[pager] = "view_pager_container"
        Hooks.topNames[controls] = "series_controller_content_new"
        container.addView(touch, FrameLayout.LayoutParams(-1, -1))
        touch.addView(pager, FrameLayout.LayoutParams(-1, -1))
        pager.addView(holder, FrameLayout.LayoutParams(-1, -1))
        holder.addView(controls, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 55 })
        pager.layout(0, 0, 1080, 1920)
        holder.layout(0, 0, 1080, 1920)
        Hooks.bottomFrameForTest = frame
        try {
            assertTrue(LiquidGlassBar.reclaimsReserve(pager))
            Hooks.syncHomeControlLayer(controls)
            val margin = (controls.layoutParams as FrameLayout.LayoutParams).bottomMargin
            assertTrue("controls must clear glass rather than retain 55px", margin > 55)
            repeat(5) { Hooks.syncHomeTabReserve(pager) }
            assertEquals(margin, (controls.layoutParams as FrameLayout.LayoutParams).bottomMargin)
            LiquidGlassBar.enabled = false
            Hooks.syncHomeTabReserve(pager)
            assertEquals(55, (controls.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        } finally {
            Hooks.forgetHomeControl(controls)
            Hooks.homeTabReserves.remove(pager)
            Hooks.bottomFrameForTest = null
        }
    }

    @Test fun recentsKeepsLastVisibleControlMarginThroughLateNativeCallbacks() {
        val root=activity.window.decorView
        val oldTabs=Hooks.gBottomTabsOn
        val oldPaused=Hooks.gVideoPaused
        val oldForeground=Hooks.gAppForeground
        val oldRestore=Hooks.gRestoreControlsOnPause
        Hooks.gBottomTabsOn=true
        Hooks.gRestoreControlsOnPause=true
        Hooks.gAppForeground=true
        Hooks.gVideoPaused=true
        Hooks.gPkg=TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode=74332L
        root.measure(View.MeasureSpec.makeMeasureSpec(1080,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920,View.MeasureSpec.EXACTLY))
        root.layout(0,0,1080,1920)
        val glass=placeGlass()
        glass.alpha=1f
        val touch=com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView(activity)
        val pager=com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container(activity)
        val holder=com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout(activity)
        val layer=androidx.constraintlayout.widget.ConstraintLayout(activity)
        layer.id=View.generateViewId()
        Hooks.topNames[touch]="touch_listen_view"
        Hooks.topNames[pager]="view_pager_container"
        Hooks.topNames[layer]="series_controller_content_new"
        container.addView(touch,FrameLayout.LayoutParams(-1,-1))
        touch.addView(pager,FrameLayout.LayoutParams(-1,-1))
        pager.addView(holder,FrameLayout.LayoutParams(-1,-1))
        val lp=FrameLayout.LayoutParams(-1,-1).apply { bottomMargin=55 }
        holder.addView(layer,lp)
        pager.layout(0,0,1080,1920)
        holder.layout(0,0,1080,1920)
        Hooks.bottomFrameForTest=frame
        try {
            Hooks.syncHomeControlLayer(layer)
            val first=lp.bottomMargin
            assertTrue(first>55)
            LiquidGlassBar.prepareFrame(glass)
            val before=IntArray(2)
            glass.getLocationInWindow(before)
            Hooks.gAppForeground=false
            Hooks.stopPlaybackViewport(activity)
            container.translationY=49f
            repeat(3) {
                LiquidGlassBar.prepareFrame(glass)
                val after=IntArray(2)
                glass.getLocationInWindow(after)
                assertEquals(before[1],after[1])
                Hooks.syncHomeTabReserve(pager,0)
                assertEquals("progress slipped underneath glass",first,lp.bottomMargin)
                lp.bottomMargin=61
                Hooks.syncHomeControlLayer(layer)
                assertEquals("late host margin moved retained controls",first,lp.bottomMargin)
            }
            container.translationY=0f
            Hooks.gAppForeground=true
            LiquidGlassBar.prepareFrame(glass)
            Hooks.syncHomeTabReserve(pager,0)
            assertEquals(first,lp.bottomMargin)
            Hooks.gVideoPaused=false
            Hooks.syncHomeTabReserve(pager,0)
            assertEquals(61,lp.bottomMargin)
        } finally {
            Hooks.forgetHomeControl(layer)
            Hooks.homeTabReserves.remove(pager)
            Hooks.bottomFrameForTest=null
            Hooks.gBottomTabsOn=oldTabs
            Hooks.gVideoPaused=oldPaused
            Hooks.gRestoreControlsOnPause=oldRestore
            Hooks.gAppForeground=oldForeground
        }
    }

    @Test fun overseaGlassKeepsSwipeProgressOnTheVideoPage() {
        val (list, progress) = progressScene()
        Hooks.gPkg = TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode = 74332L
        val owner = generateSequence(list.parent as? View) { it.parent as? View }
            .first { it.javaClass.name.endsWith("SingleViewPager2Container") }
        Hooks.topNames[owner] = "view_pager_container"
        Hooks.topNames[owner.parent as View] = "touch_listen_view"
        assertTrue(LiquidGlassBar.ownsPageProgress(list))
        ProgressPin.start(list)
        assertEquals(1f, progress.transitionAlpha, 0f)
        assertNull(org.robolectric.util.ReflectionHelpers.getField<Any?>(ProgressPin, "active"))
        LiquidGlassBar.enabled = false
        assertFalse(LiquidGlassBar.ownsPageProgress(list))
    }

    @Test fun videoSourceCropScalesToActualSurfaceBuffer() {
        val local = android.graphics.Rect(100, 50, 300, 150)
        assertEquals(android.graphics.Rect(200, 150, 600, 450),
            LiquidVideoBackdrop.sourceRect(local, 400, 200, 800, 600))
    }

    @Test fun cachedVideoPixelsAreDrawnOnlyDuringBackdropCapture() {
        val source = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        source.eraseColor(Color.GREEN)
        val surface = android.view.SurfaceView(activity)
        val backdrop = LiquidVideoBackdrop {}
        val frameClass = Class.forName("xyz.kejiyu.hongguo.hooks.LiquidVideoBackdrop\$Frame")
        val frame = frameClass.getDeclaredConstructor().apply { isAccessible = true }.newInstance()
        frameClass.getDeclaredField("bitmap").apply { isAccessible = true }.set(frame, source)
        frameClass.getDeclaredField("rect").apply { isAccessible = true }.set(frame, android.graphics.Rect(0, 0, 8, 8))
        val field = LiquidVideoBackdrop::class.java.getDeclaredField("frames").apply { isAccessible = true }
        @Suppress("UNCHECKED_CAST")
        val frames = field.get(backdrop) as MutableMap<android.view.SurfaceView, Any>
        frames[surface] = frame
        val module = xyz.kejiyu.hongguo.MainHook()
        LiquidVideoBackdrop.install(module)
        val method = android.view.SurfaceView::class.java.getDeclaredMethod("draw", android.graphics.Canvas::class.java)
        val hook = module.hooks[method]!!
        val output = android.graphics.Bitmap.createBitmap(8, 8, android.graphics.Bitmap.Config.ARGB_8888)
        var proceeded = false
        val chain = object : io.github.libxposed.api.XposedInterface.Chain {
            override val thisObject: Any = surface
            override val args: List<Any?> = listOf(android.graphics.Canvas(output))
            override fun proceed(): Any? { proceeded = true; return null }
        }
        hook.intercept(chain)
        assertTrue(proceeded)
        proceeded = false
        backdrop.drawInto { hook.intercept(chain) }
        assertFalse(proceeded)
        val drawing = org.robolectric.shadows.ShadowCanvas.visualize(chain.args[0] as android.graphics.Canvas)
        assertTrue(drawing, drawing.isNotEmpty())
        backdrop.release()
        assertFalse(backdrop.drawSurface(surface, android.graphics.Canvas(output)))
    }

    @Test fun placementWaitsForInsetsAndStableGeometryBeforeFirstDisplay() {
        val placement = LiquidGlassPlacement()
        assertFalse(placement.ready(listOf(100, 200), false))
        assertFalse(placement.ready(listOf(100, 200), false))
        assertFalse(placement.ready(listOf(100, 200), true))
        assertFalse(placement.ready(listOf(100, 206), true))
        assertTrue(placement.ready(listOf(100, 206), true))
        assertTrue(placement.ready(listOf(200, 400), true))
    }

    @Test fun controlsHaveOneClearanceAboveTheActualPanelNotItsOverflow() {
        val inset = LiquidGlassBar.clearanceInset(1920, 17, 1740, 12, 148)
        assertEquals(175, inset)
        assertEquals(1728, 1920 - 17 - inset)
        assertEquals(175, LiquidGlassBar.clearanceInset(1920, 17, 1740, 12, 148))
        assertEquals(200, LiquidGlassBar.clearanceInset(1920, 17, 1740, 12, 200))
    }

    @Test fun controlClearanceIsRemovedWhenGlassIsDisabled() {
        val root = activity.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 1920)
        placeGlass()
        val touch = com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView(activity)
        val pager = com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container(activity)
        Hooks.topNames[touch] = "jdb"
        Hooks.topNames[pager] = "l23"
        container.addView(touch, FrameLayout.LayoutParams(-1, -1))
        touch.addView(pager, FrameLayout.LayoutParams(-1, -1))
        val holder = FrameLayout(activity)
        pager.addView(holder, FrameLayout.LayoutParams(-1, -1))
        val layer = FrameLayout(activity)
        holder.addView(layer, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 17 })
        pager.layout(0, 0, 1080, 1920)
        holder.layout(0, 0, 1080, 1920)
        Hooks.homeControlInsets[layer] = Hooks.HomeControlInset(java.lang.ref.WeakReference(pager), 17)
        val raised = LiquidGlassBar.controlInset(layer, pager, 148)
        assertTrue(raised >= 148)
        assertTrue(1920 - 17 - raised <= 1920 - 84 * layer.resources.displayMetrics.density)
        LiquidGlassBar.enabled = false
        assertEquals(148, LiquidGlassBar.controlInset(layer, pager, 148))
        Hooks.homeControlInsets.remove(layer)
    }

    @Test fun repeatedReserveRefreshDoesNotAccumulateAndDisableRestoresMargins() {
        val root = activity.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 1920)
        placeGlass()
        val touch = com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView(activity)
        val pager = com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container(activity)
        val holder = com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout(activity)
        val controls = androidx.constraintlayout.widget.ConstraintLayout(activity)
        controls.id = View.generateViewId()
        Hooks.topNames[touch] = "jdb"
        Hooks.topNames[pager] = "l23"
        Hooks.topNames[controls] = "i5c"
        container.addView(touch, FrameLayout.LayoutParams(-1, -1))
        touch.addView(pager, FrameLayout.LayoutParams(-1, -1))
        pager.addView(holder, FrameLayout.LayoutParams(-1, -1))
        holder.addView(controls, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 17 })
        pager.layout(0, 0, 1080, 1920)
        holder.layout(0, 0, 1080, 1920)
        Hooks.bottomFrameForTest = frame
        try {
            Hooks.syncHomeControlLayer(controls)
            val first = (controls.layoutParams as FrameLayout.LayoutParams).bottomMargin
            assertTrue(first > 17)
            repeat(5) { Hooks.syncHomeTabReserve(pager) }
            assertEquals(first, (controls.layoutParams as FrameLayout.LayoutParams).bottomMargin)
            LiquidGlassBar.enabled = false
            Hooks.syncHomeTabReserve(pager)
            assertEquals(17, (controls.layoutParams as FrameLayout.LayoutParams).bottomMargin)
        } finally {
            Hooks.homeControlInsets.remove(controls)
            Hooks.homeTabReserves.remove(pager)
            Hooks.bottomFrameForTest = null
        }
    }

    @Test fun controlInsetDoesNotChaseTheMovingVideoPage() {
        val root = activity.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 1080, 1920)
        placeGlass()
        val touch = com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView(activity)
        val pager = com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container(activity)
        Hooks.topNames[touch] = "jdb"
        Hooks.topNames[pager] = "l23"
        container.addView(touch, FrameLayout.LayoutParams(-1, -1))
        touch.addView(pager, FrameLayout.LayoutParams(-1, -1))
        pager.layout(0, 0, 1080, 1920)
        val holder = FrameLayout(activity)
        pager.addView(holder, FrameLayout.LayoutParams(-1, -1))
        holder.layout(0, 0, 1080, 1920)
        val controls = FrameLayout(activity)
        holder.addView(controls, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 17 })
        Hooks.homeControlInsets[controls] = Hooks.HomeControlInset(java.lang.ref.WeakReference(pager), 17)
        try {
            val atRest = LiquidGlassBar.controlInset(controls, pager, 0)
            assertTrue(atRest > 0)
            for (offset in listOf(-1600f, -600f, 0f, 600f, 1600f)) {
                holder.translationY = offset
                assertEquals(atRest, LiquidGlassBar.controlInset(controls, pager, 0))
            }
            holder.translationY = 0f
            for (offset in listOf(-1600, -600, 0, 600, 1600)) {
                holder.layout(0, offset, 1080, offset + 1920)
                assertEquals(atRest, LiquidGlassBar.controlInset(controls, pager, 0))
            }
            pager.scrollTo(0, 500)
            assertEquals(atRest, LiquidGlassBar.controlInset(controls, pager, 0))
        } finally {
            Hooks.homeControlInsets.remove(controls)
        }
    }

    private fun progressScene(): Pair<ViewGroup, fixture.ProgressLayer> {
        val touch = com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView(activity)
        val owner = com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container(activity)
        Hooks.topNames[touch] = "jdb"
        Hooks.topNames[owner] = "l23"
        val pager = androidx.viewpager2.widget.ViewPager2(activity)
        val list = androidx.recyclerview.widget.RecyclerView(activity)
        val page = FrameLayout(activity)
        val progress = fixture.ProgressLayer(activity)
        progress.addView(fixture.Track(activity), 360, 12)
        container.addView(touch, FrameLayout.LayoutParams(360, 700))
        touch.addView(owner, FrameLayout.LayoutParams(360, 700))
        owner.addView(pager, FrameLayout.LayoutParams(360, 700))
        pager.addView(list, 360, 700)
        list.addView(page, 360, 700)
        page.addView(progress, FrameLayout.LayoutParams(360, 24).apply { topMargin = 120 })
        val root = activity.window.decorView
        root.measure(View.MeasureSpec.makeMeasureSpec(400, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(850, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 400, 850)
        pager.measure(View.MeasureSpec.makeMeasureSpec(360, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(700, View.MeasureSpec.EXACTLY))
        for (node in listOf(container, touch, owner, pager, list, page)) node.layout(0, 0, 360, 700)
        progress.layout(0, 120, 360, 144)
        Hooks.gNames = Hooks.Names("fixture.HolderBase")
        Hooks.gUiActive = true
        Hooks.gProgressOff = false
        ProgressPin.enabled = true
        return list to progress
    }

    @Test fun liquidGlassKeepsProgressOnItsPageEvenWhenPinPreferenceIsEnabled() {
        val (list, progress) = progressScene()
        assertTrue(LiquidGlassBar.ownsPageProgress(list))
        ProgressPin.start(list)
        assertEquals(1f, progress.transitionAlpha, 0f)
        assertNull(org.robolectric.util.ReflectionHelpers.getField<Any?>(ProgressPin, "active"))
        assertTrue(ProgressPin.enabled)
    }

    @Test fun enablingGlassReleasesExistingPinnedSnapshotAndRestoresNativeProgress() {
        val (list, progress) = progressScene()
        LiquidGlassBar.enabled = false
        assertTrue(Hooks.isInsideCurrentActivityDecor(list))
        assertTrue(progress.isShown)
        assertTrue("progress visible rect", progress.getGlobalVisibleRect(android.graphics.Rect()))
        assertTrue("list=${list.width}x${list.height}", list.width > 0)
        assertTrue("progress=${progress.width}x${progress.height}", progress.height > 0)
        ProgressPin.start(list)
        assertNotNull(org.robolectric.util.ReflectionHelpers.getField<Any?>(ProgressPin, "active"))
        assertEquals(0f, progress.transitionAlpha, 0f)
        LiquidGlassBar.enabled = true
        ProgressPin.start(list)
        assertNull(org.robolectric.util.ReflectionHelpers.getField<Any?>(ProgressPin, "active"))
        assertEquals(1f, progress.transitionAlpha, 0f)
        assertNull(org.robolectric.util.ReflectionHelpers.getField<Any?>(ProgressPin, "settledAnchor"))
        assertTrue(ProgressPin.enabled)
    }

    @Test fun navigationLeavesSpaceForSeriesButtonWithoutOverlap() {
        val density = activity.resources.displayMetrics.density
        for (widthDp in listOf(280, 320, 360, 400, 480)) {
            val width = (widthDp * density).toInt()
            val navWidth = LiquidGlassBar.navigationWidth(width, density)
            val navRight = width - (76f * density).toInt()
            val seriesLeft = width - (64f * density).toInt()
            assertTrue(navRight < seriesLeft)
            assertTrue(navRight - navWidth >= (16f * density).toInt() - 1)
        }
    }

    @Test fun longPressHidesGlassAndReleaseRestoresItWithoutChangingGeometry() {
        val glass = placeGlass()
        val width = glass.layoutParams.width
        val height = glass.layoutParams.height
        LiquidGlassBar.onSpeedSource("LONG_PRESS", before = true)
        assertEquals(View.INVISIBLE, glass.visibility)
        assertNull(LiquidGlassBar.seriesDockBounds(glass.rootView))
        LiquidGlassBar.sync(frame)
        LiquidGlassBar.prepareFrame(glass)
        assertEquals(View.INVISIBLE, glass.visibility)
        assertEquals(width, glass.layoutParams.width)
        assertEquals(height, glass.layoutParams.height)
        LiquidGlassBar.onSpeedSource("LONG_PRESS_RELEASE")
        assertEquals(View.VISIBLE, glass.visibility)
        assertFalse(LiquidGlassBar.speedChromeHidden())
    }

    @Test fun lockedSpeedAndPlayerRestoreDoNotLeaveGlassPermanentlyHidden() {
        val glass = placeGlass()
        LiquidGlassBar.onSpeedSource("SPEED_LOCK", before = true)
        assertTrue(LiquidGlassBar.speedChromeHidden())
        LiquidGlassBar.onSpeedSource("SPEED_LOCK")
        assertEquals(View.VISIBLE, glass.visibility)
        LiquidGlassBar.onSpeedSource("HORIZONTAL_DRAG", before = true)
        assertEquals(View.INVISIBLE, glass.visibility)
        LiquidGlassBar.onSpeedSource("PLAYER_RESTORE")
        assertEquals(View.VISIBLE, glass.visibility)
    }

    @Test fun incompleteQueryLeavesNativeNavigationUsable() {
        val original = Hooks.gNames
        try {
            Hooks.gNames = original.copy(glassNavigateMethod = "")
            LiquidGlassBar.sync(frame)
            assertEquals(View.VISIBLE, frame.visibility)
            assertNull(glassChild())
            Hooks.gNames = original
            LiquidGlassBar.sync(frame)
            assertNotNull(glassChild())
            Hooks.gNames = original.copy(glassSelectedField = "")
            LiquidGlassBar.sync(frame)
            assertEquals(View.VISIBLE, frame.visibility)
            assertNull(glassChild())
        } finally { Hooks.gNames = original }
    }
}
