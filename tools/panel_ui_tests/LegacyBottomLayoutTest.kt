package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.RelativeLayout
import androidx.viewpager2.widget.ViewPager2
import com.dragon.read.component.biz.impl.bookmall.widge.PageEdgeOverTouchLayout
import com.dragon.read.component.shortvideo.impl.v2.widget.PullToRefreshDetectLayout
import com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout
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
class LegacyBottomLayoutTest {
    private lateinit var activity: Activity
    private lateinit var host: PageEdgeOverTouchLayout
    private lateinit var pager: FrameLayout
    private lateinit var page: ExpandSeekBarDragFrameLayout
    private lateinit var controls: RelativeLayout
    private lateinit var bar: View
    private lateinit var tab: FrameLayout
    private lateinit var mask: View

    @Before fun setup() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gCurrentActivity = activity
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 63599L
        Hooks.gNames = Hooks.Names("fixture.HolderBase", hostUiFamily = "native_views")
        Hooks.gMasterOn = true
        Hooks.gBottomTabsOn = true
        Hooks.gAppForeground = true
        Hooks.gVideoPaused = false
        Hooks.gProgressOff = false
        Hooks.gControlOn = false
        Hooks.gVideoScrolling.clear()
        Hooks.gForcedShortMaskVisibility.clear()
        Hooks.gUiActive = true
        ProgressPin.enabled = true
        Hooks.clearReserveForTest()
        host = PageEdgeOverTouchLayout(activity)
        activity.setContentView(host)
        val pull = PullToRefreshDetectLayout(activity)
        host.addView(pull, FrameLayout.LayoutParams(-1, -1))
        pager = FrameLayout(activity).apply { name(this, "gyq") }
        pull.addView(pager, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 165 })
        val nativePager = ViewPager2(activity).apply { name(this, "l9") }
        pager.addView(nativePager, FrameLayout.LayoutParams(-1, -1))
        val list = androidx.recyclerview.widget.RecyclerView(activity)
        nativePager.addView(list, FrameLayout.LayoutParams(-1, -1))
        page = ExpandSeekBarDragFrameLayout(activity)
        list.addView(page, FrameLayout.LayoutParams(-1, -1))
        controls = RelativeLayout(activity).apply { name(this, "f2p") }
        page.addView(controls, FrameLayout.LayoutParams(-1, -1))
        bar = View(activity)
        controls.addView(bar, RelativeLayout.LayoutParams(-1, 48).apply {
            addRule(RelativeLayout.ALIGN_PARENT_BOTTOM)
            bottomMargin = -24
        })
        mask = View(activity).apply { name(this, "adv") }
        host.addView(mask, FrameLayout.LayoutParams(-1, 183, Gravity.BOTTOM))
        tab = FrameLayout(activity).apply { name(this, "ac6") }
        host.addView(tab, FrameLayout.LayoutParams(-1, 150, Gravity.BOTTOM))
        Hooks.bottomFrameForTest = tab
        Hooks.frameHolder = FrameHolder(page, CommentVideoIdentity("series", "vid", ""))
        measure()
    }

    private fun name(view: View, value: String) {
        view.id = View.generateViewId()
        Hooks.topNames[view] = value
    }

    private fun measure() {
        host.measure(View.MeasureSpec.makeMeasureSpec(1264, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2780, View.MeasureSpec.EXACTLY))
        host.layout(0, 0, 1264, 2780)
    }

    private fun y(view: View): Int {
        val point = IntArray(2)
        view.getLocationInWindow(point)
        return point[1]
    }

    private fun margin(view: View) = (view.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin

    @After fun cleanup() {
        LegacySwipeViewport.stop()
        ProgressPin.stop()
        ProgressPin.enabled = false
        Hooks.gControlOn = false
        Hooks.gBottomTabsOn = false
        Hooks.gVideoScrolling.clear()
        Hooks.gForcedShortMaskVisibility.clear()
        Hooks.updateHomeTabReserves(tab)
        Hooks.forgetHomeControl(controls)
        Hooks.clearReserveForTest()
        Hooks.bottomFrameForTest = null
        Hooks.frameHolder = null
        Hooks.gSavedViewStates.clear()
        Hooks.gPauseForcedStates.clear()
        Hooks.gNames = Hooks.Names("fixture.HolderBase")
        Hooks.gTargetVersionCode = 75232L
        Hooks.gCurrentActivity = null
    }

    @Test fun legacyUsesNativePagerAndSameControlCompensationAsNewHost() {
        val before = y(bar)
        assertTrue(Hooks.isAdaptedHomePager(pager))
        assertTrue(Hooks.inCnHomeFeed(bar))
        Hooks.syncHomeControlLayer(controls)
        measure()
        assertEquals(0, margin(pager))
        assertEquals(165, margin(controls))
        assertEquals(before, y(bar))
        assertEquals(2780, pager.height)
        assertEquals(2615, controls.height)
    }

    @Test fun legacySwipeLeavesNativeProgressVisibleWithoutBitmapPin() {
        val nativePager = pager.getChildAt(0) as ViewGroup
        val list = nativePager.getChildAt(0) as ViewGroup
        val basic = fixture.Track(activity)
        val derived = fixture.LegacyTrack(activity)
        controls.addView(basic, RelativeLayout.LayoutParams(1144, 40).apply { topMargin = 50 })
        controls.addView(derived, RelativeLayout.LayoutParams(1264, 48).apply { topMargin = 110 })
        Hooks.syncHomeControlLayer(controls)
        measure()
        ProgressPin.start(list)
        val active = ProgressPin::class.java.getDeclaredField("active").apply { isAccessible = true }.get(ProgressPin)
        assertNull(active)
        assertEquals(1f, basic.transitionAlpha, 0f)
        assertEquals(1f, derived.transitionAlpha, 0f)
    }

    @Test fun legacyMaskIsAdvInPageEdgeAndNotAnUnrelatedCompressedId() {
        assertTrue(Hooks.isNativeVideoFeedBottomMask(mask))
        name(mask, "arx")
        assertFalse(Hooks.isNativeVideoFeedBottomMask(mask))
        name(mask, "adv")
        host.removeView(mask)
        FrameLayout(activity).addView(mask)
        assertFalse(Hooks.isNativeVideoFeedBottomMask(mask))
    }

    @Test fun repeatedPlayingAndPausedRefreshDoesNotMoveProgress() {
        val before = y(bar)
        repeat(8) {
            Hooks.gVideoPaused = it % 2 == 0
            Hooks.syncHomeControlLayer(controls)
            measure()
            assertEquals(before, y(bar))
            assertEquals(165, margin(controls))
            assertEquals(0, margin(pager))
        }
    }

    @Test fun updatedHostMarginIsRecordedWithoutAccumulatingOffset() {
        Hooks.syncHomeControlLayer(controls)
        Hooks.syncHomeTabReserve(pager, 195)
        measure()
        assertEquals(195, margin(controls))
        Hooks.syncHomeControlLayer(controls)
        measure()
        assertEquals(195, margin(controls))
        Hooks.gBottomTabsOn = false
        Hooks.updateHomeTabReserves(tab)
        measure()
        assertEquals(195, margin(pager))
        assertEquals(0, margin(controls))
    }

    @Test fun closingWholeBarSwitchRestoresTheOwnedMargins() {
        val before = y(bar)
        Hooks.syncHomeControlLayer(controls)
        measure()
        Hooks.gBottomTabsOn = false
        Hooks.updateHomeTabReserves(tab)
        measure()
        assertEquals(165, margin(pager))
        assertEquals(0, margin(controls))
        assertEquals(before, y(bar))
    }

    @Test fun standalonePlayerAndOtherEditPageAreNotHomePager() {
        host.removeAllViews()
        val outside = FrameLayout(activity)
        activity.setContentView(outside)
        val pull = PullToRefreshDetectLayout(activity)
        outside.addView(pull)
        val sameId = FrameLayout(activity).apply { name(this, "gyq") }
        pull.addView(sameId)
        sameId.addView(ViewPager2(activity).apply { name(this, "l9") })
        assertFalse(Hooks.isAdaptedHomePager(sameId))
        assertFalse(Hooks.inCnHomeFeed(sameId))
    }

    @Test fun bothNativeOuterAndInnerReservesAreCompensated() {
        val screen = FrameLayout(activity)
        activity.setContentView(screen)
        val outer = FrameLayout(activity).apply { name(this, "gyr") }
        screen.addView(outer, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 150 })
        val custom = com.dragon.read.widget.viewpager.CustomScrollViewPager(activity)
        outer.addView(custom, FrameLayout.LayoutParams(-1, -1))
        custom.addView(host, FrameLayout.LayoutParams(-1, -1))
        host.removeView(tab)
        screen.addView(tab, FrameLayout.LayoutParams(-1, 150, Gravity.BOTTOM))
        fun layout() {
            screen.measure(View.MeasureSpec.makeMeasureSpec(1264, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2780, View.MeasureSpec.EXACTLY))
            screen.layout(0, 0, 1264, 2780)
        }
        layout()
        val before = y(bar)
        assertTrue(Hooks.isAdaptedHomePager(outer))
        Hooks.syncHomeControlLayer(controls)
        layout()
        assertEquals(0, margin(outer))
        assertEquals(0, margin(pager))
        assertEquals(315, margin(controls))
        assertEquals(before, y(bar))
        Hooks.gBottomTabsOn = false
        Hooks.updateHomeTabReserves(tab)
        layout()
        assertEquals(150, margin(outer))
        assertEquals(165, margin(pager))
        assertEquals(0, margin(controls))
        assertEquals(before, y(bar))
    }

    @Test fun coordinatorOuterReserveAlsoCompensatesControls() {
        val screen = FrameLayout(activity)
        activity.setContentView(screen)
        val outer = FrameLayout(activity).apply { name(this, "a4q") }
        screen.addView(outer, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 150 })
        val coordinator = FrameLayout(activity).apply { name(this, "ddm") }
        outer.addView(coordinator, FrameLayout.LayoutParams(-1, -1))
        val content = FrameLayout(activity).apply { name(this, "gyr") }
        coordinator.addView(content, FrameLayout.LayoutParams(-1, -1))
        val custom = com.dragon.read.widget.viewpager.CustomScrollViewPager(activity)
        content.addView(custom, FrameLayout.LayoutParams(-1, -1))
        custom.addView(host, FrameLayout.LayoutParams(-1, -1))
        host.removeView(tab)
        screen.addView(tab, FrameLayout.LayoutParams(-1, 150, Gravity.BOTTOM))
        fun layout() {
            screen.measure(View.MeasureSpec.makeMeasureSpec(1264, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2780, View.MeasureSpec.EXACTLY))
            screen.layout(0, 0, 1264, 2780)
        }
        layout()
        val before = y(bar)
        assertTrue(Hooks.isAdaptedHomePager(outer))
        Hooks.syncHomeControlLayer(controls)
        layout()
        assertEquals(0, margin(outer))
        assertEquals(0, margin(pager))
        assertEquals(315, margin(controls))
        assertEquals(before, y(bar))
        Hooks.syncHomeTabReserve(outer, 180)
        layout()
        assertEquals(345, margin(controls))
        Hooks.gMasterOn = false
        Hooks.updateHomeTabReserves(tab)
        layout()
        assertEquals(180, margin(outer))
        assertEquals(165, margin(pager))
        assertEquals(0, margin(controls))
    }

    @Test fun liveAnonymousMainPagerWrapperUsesTheSameReservePath() {
        val screen = FrameLayout(activity).apply { name(this, "cd3") }
        activity.setContentView(screen)
        val outer = FrameLayout(activity)
        screen.addView(outer, FrameLayout.LayoutParams(-1, -1).apply { bottomMargin = 150 })
        val custom = com.dragon.read.widget.viewpager.CustomScrollViewPager(activity).apply { name(this, "a_a") }
        outer.addView(custom, FrameLayout.LayoutParams(-1, -1))
        custom.addView(host, FrameLayout.LayoutParams(-1, -1))
        host.removeView(tab)
        screen.addView(tab, FrameLayout.LayoutParams(-1, 150, Gravity.BOTTOM))
        fun layout() {
            screen.measure(View.MeasureSpec.makeMeasureSpec(1264, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2780, View.MeasureSpec.EXACTLY))
            screen.layout(0, 0, 1264, 2780)
        }
        layout()
        val before = y(bar)
        assertTrue(Hooks.isAdaptedHomePager(outer))
        Hooks.syncHomeControlLayer(controls)
        layout()
        assertEquals(0, margin(outer))
        assertEquals(315, margin(controls))
        assertEquals(before, y(bar))
        name(screen, "unrelated")
        assertFalse(Hooks.isAdaptedHomePager(outer))
    }

    private fun swipeList(): ViewGroup = (pager.getChildAt(0) as ViewGroup).getChildAt(0) as ViewGroup

    private fun addGradient(layer: RelativeLayout = controls): ViewGroup {
        val wrapper = com.dragon.read.component.shortvideo.impl.shortserieslayer.c.a(activity)
        layer.addView(wrapper, RelativeLayout.LayoutParams(-1, 833).apply { addRule(RelativeLayout.ALIGN_PARENT_BOTTOM) })
        val gradient = androidx.constraintlayout.widget.ConstraintLayout(activity)
        name(gradient, "f5u")
        gradient.background = android.graphics.drawable.GradientDrawable()
        wrapper.addView(gradient, FrameLayout.LayoutParams(-1, -1))
        return gradient
    }

    @Test fun legacyGradientIsIndependentOfHiddenTabBackdropAndOtherWidgets() {
        val gradient = addGradient()
        val cover = View(activity).apply { name(this, "bpc") }
        controls.addView(cover)
        mask.visibility = View.GONE
        Hooks.syncHomeControlLayer(controls)
        Hooks.syncShortVideoMasks()
        assertEquals(View.INVISIBLE, gradient.visibility)
        assertEquals(View.VISIBLE, (gradient.parent as View).visibility)
        assertEquals(View.VISIBLE, cover.visibility)
        assertEquals(View.VISIBLE, bar.visibility)
        Hooks.gBottomTabsOn = false
        Hooks.syncShortVideoMasks()
        assertEquals(View.VISIBLE, gradient.visibility)
    }

    @Test fun nativeVisibilityContentAndScopeAreRespected() {
        val gradient = addGradient()
        Hooks.syncShortVideoMasks(bar)
        assertEquals(View.VISIBLE, gradient.visibility)
        gradient.visibility = View.GONE
        Hooks.syncShortVideoMasks()
        assertEquals(View.GONE, gradient.visibility)
        gradient.visibility = View.VISIBLE
        gradient.addView(View(activity))
        Hooks.syncShortVideoMasks()
        assertEquals(View.VISIBLE, gradient.visibility)
        gradient.removeAllViews()
        Hooks.syncShortVideoMasks(gradient)
        assertEquals(View.INVISIBLE, gradient.visibility)
        gradient.visibility = View.GONE
        Hooks.gMasterOn = false
        Hooks.syncShortVideoMasks()
        assertEquals(View.GONE, gradient.visibility)
    }

    @Test fun bindingNextPageBeforeItsHolderIsRegisteredDoesNotRestoreTheReserve() {
        Hooks.syncHomeControlLayer(controls)
        measure()
        val list = swipeList()
        val incoming = ExpandSeekBarDragFrameLayout(activity)
        val nextLayer = RelativeLayout(activity).apply { name(this, "f2p") }
        incoming.addView(nextLayer, FrameLayout.LayoutParams(-1, -1))
        val shade = addGradient(nextLayer)
        Hooks.frameHolder = null
        Hooks.gVideoScrolling[list] = true
        list.addView(incoming, FrameLayout.LayoutParams(-1, -1))
        Hooks.syncHomeControlLayer(nextLayer)
        measure()
        assertEquals(0, margin(pager))
        assertEquals(165, margin(controls))
        assertEquals(165, margin(nextLayer))
        assertEquals(View.INVISIBLE, shade.visibility)
        Hooks.gBottomTabsOn = false
        Hooks.updateHomeTabReserves(tab)
        measure()
        assertEquals(165, margin(pager))
        assertEquals(0, margin(nextLayer))
    }

    @Test fun draggingClipsReclaimedBandAndRestoresOnSettle() {
        Hooks.syncHomeControlLayer(controls)
        measure()
        val list = swipeList()
        val original = android.graphics.Rect(5, 7, 1200, 2770)
        list.clipBounds = original
        val before = y(bar)
        LegacySwipeViewport.update(list, 1)
        assertEquals(android.graphics.Rect(5, 7, 1200, 2615), list.clipBounds)
        LegacySwipeViewport.update(list, 2)
        assertEquals(android.graphics.Rect(5, 7, 1200, 2615), list.clipBounds)
        assertEquals(before, y(bar))
        assertEquals(0, margin(pager))
        assertEquals(165, margin(controls))
        LegacySwipeViewport.update(list, 0)
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(original, list.clipBounds)
        assertEquals(before, y(bar))
        list.clipBounds = null
        LegacySwipeViewport.update(list, 1)
        assertEquals(android.graphics.Rect(0, 0, 1264, 2615), list.clipBounds)
    }

    private fun displacedPage(offset: Int): View {
        Hooks.syncHomeControlLayer(controls)
        val next = ExpandSeekBarDragFrameLayout(activity)
        swipeList().addView(next, FrameLayout.LayoutParams(-1, -1))
        measure()
        page.offsetTopAndBottom(-offset)
        next.offsetTopAndBottom(page.bottom)
        return next
    }

    private fun settle() {
        LegacySwipeViewport.update(swipeList(), 0)
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
    }

    @Test fun idleMatchingDeviceOffsetRealignsOnlyTheSelectedPage() {
        val next = displacedPage(165)
        assertEquals(2615, next.top)
        settle()
        assertEquals(0, page.top)
        assertEquals(2780, next.top)
        assertEquals(165, margin(controls))
        settle()
        assertEquals(1, (swipeList() as androidx.recyclerview.widget.RecyclerView).shifts)
    }

    @Test fun actualResizeDuringSwipeDoesNotChangeReserveOrExposeNextPageAtIdle() {
        val next = displacedPage(165)
        val list = swipeList() as androidx.recyclerview.widget.RecyclerView
        list.state = 1
        LegacySwipeViewport.update(list, 1)
        Hooks.frameHolder = null
        Hooks.gVideoScrolling[list] = true
        Hooks.syncHomeTabReserve(pager)
        assertEquals(0, margin(pager))
        list.state = 2
        LegacySwipeViewport.update(list, 2)
        assertEquals(-165, page.top)
        Hooks.gVideoScrolling.clear()
        list.state = 0
        Hooks.frameHolder = FrameHolder(page, CommentVideoIdentity("series", "vid", ""))
        settle()
        assertEquals(2780, next.top)
    }

    @Test fun unrelatedDisplacementAndNativeClipAreNotTakenOver() {
        displacedPage(78)
        val list = swipeList()
        val original = android.graphics.Rect(4, 5, 1230, 2690)
        list.clipBounds = original
        settle()
        assertEquals(-78, page.top)
        assertEquals(original, list.clipBounds)
    }

    @Test fun staleWindowOrDisabledSwitchCannotRealign() {
        displacedPage(165)
        val list = swipeList()
        LegacySwipeViewport.update(list, 0)
        Hooks.gBottomTabsOn = false
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(-165, page.top)
        Hooks.gBottomTabsOn = true
        LegacySwipeViewport.update(list, 0)
        Hooks.gCurrentActivity = null
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(-165, page.top)
        Hooks.gCurrentActivity = activity
    }

    @Test fun noRealignmentDuringNativeOperations() {
        displacedPage(165)
        val list = swipeList() as androidx.recyclerview.widget.RecyclerView
        val owner = pager.getChildAt(0) as ViewPager2
        owner.currentItem = 4
        settle()
        assertEquals(-165, page.top)
        owner.currentItem = 3
        owner.orientation = 0
        settle()
        assertEquals(-165, page.top)
        owner.orientation = 1
        list.pending = true
        settle()
        assertEquals(-165, page.top)
        list.pending = false
        Hooks.gCommentDialogShowing = true
        settle()
        Hooks.gCommentDialogShowing = false
        assertEquals(-165, page.top)
        list.state = 2
        settle()
        assertEquals(-165, page.top)
        list.state = 0
        Hooks.gTargetVersionCode = 75232L
        settle()
        assertEquals(-165, page.top)
    }

    @Test fun updatedNativeInsetReplacesPreviousDistance() {
        val next = displacedPage(195)
        Hooks.syncHomeTabReserve(pager, 195)
        settle()
        assertEquals(0, page.top)
        assertEquals(2780, next.top)
        assertEquals(195, margin(controls))
    }

    @Test fun wrongControlLayerAndUnknownVersionDoNotInheritLegacyIds() {
        name(controls, "f3b")
        Hooks.syncHomeControlLayer(controls)
        assertEquals(165, margin(pager))
        assertEquals(0, margin(controls))
        Hooks.gTargetVersionCode = 63598L
        assertFalse(Hooks.isAdaptedHomePager(pager))
        assertFalse(Hooks.isNativeVideoFeedBottomMask(mask))
    }

    @Test fun dormantNativeGoneTabDoesNotCausePagerExpansion() {
        tab.visibility = View.GONE
        Hooks.syncHomeControlLayer(controls)
        measure()
        assertEquals(165, margin(pager))
        assertEquals(0, margin(controls))
    }

    @Test fun detachedPageRestoresOwnControlInset() {
        Hooks.syncHomeControlLayer(controls)
        measure()
        page.removeView(controls)
        assertEquals(0, margin(controls))
        assertFalse(Hooks.homeControlInsets.containsKey(controls))
    }

    @Test fun legacyPauseReleasesBottomHideAndSwipeHold() {
        Hooks.gRestoreControlsOnPause = true
        Hooks.syncHomeControlLayer(controls)
        measure()
        assertTrue(Hooks.bottomTabsHidden())
        Hooks.gVideoScrolling[swipeList()] = true
        assertTrue(LegacySwipeViewport.keepExpanded(pager, tab))
        Hooks.gVideoPaused = true
        assertFalse(Hooks.bottomTabsHidden())
        assertFalse(LegacySwipeViewport.keepExpanded(pager, tab))
        Hooks.gVideoPaused = false
        Hooks.gVideoScrolling.clear()
        assertTrue(Hooks.bottomTabsHidden())
    }

    @Test fun settleAlignmentReleasesReserveHoldInTheSameFrame() {
        val next = displacedPage(165)
        val list = swipeList() as androidx.recyclerview.widget.RecyclerView
        Hooks.frameHolder = null
        Hooks.gVideoScrolling[list] = true
        LegacySwipeViewport.update(list, 1)
        Hooks.syncHomeTabReserve(pager)
        assertEquals(0, margin(pager))
        Hooks.gVideoScrolling.clear()
        list.state = 0
        Hooks.frameHolder = FrameHolder(page, CommentVideoIdentity("series", "vid", ""))
        LegacySwipeViewport.update(list, 0)
        activity.window.decorView.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(0, page.top)
        assertEquals(2780, next.top)
        Hooks.frameHolder = null
        Hooks.updateHomeTabReserves(tab)
        assertEquals(165, margin(pager))
    }
}
