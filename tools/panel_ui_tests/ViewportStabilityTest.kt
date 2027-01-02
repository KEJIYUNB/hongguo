package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
import android.view.WindowInsets
import android.graphics.Insets
import android.widget.RelativeLayout
import androidx.constraintlayout.widget.ConstraintLayout
import com.dragon.read.component.shortvideo.impl.v2.SingleViewPager2Container
import com.dragon.read.component.shortvideo.impl.view.ContainerTouchListenView
import android.view.ViewGroup
import android.view.Gravity
import android.view.SurfaceView
import android.widget.FrameLayout
import android.widget.LinearLayout
import com.dragon.read.component.shortvideo.impl.shortserieslayer.progressbarlayer.ExpandSeekBarDragFrameLayout
import com.dragon.read.component.shortvideo.impl.shortserieslayer.speed.VideoGestureDetectLayout
import com.dragon.read.component.shortvideo.impl.v2.view.holder.RoundFrameLayout
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowResources
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import android.content.res.Resources

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE, shadows=[ViewportResourceShadow::class, PauseRootInsetsShadow::class])
@ConscryptMode(ConscryptMode.Mode.OFF)
class ViewportStabilityTest {
    private lateinit var activity: Activity
    private lateinit var content: FrameLayout
    private lateinit var pager: FrameLayout
    private lateinit var tab: FrameLayout
    private lateinit var root: ExpandSeekBarDragFrameLayout
    private lateinit var video: RoundFrameLayout
    private lateinit var gesture: VideoGestureDetectLayout
    private lateinit var catalog: FrameLayout
    private lateinit var bodySlot: FrameLayout
    private lateinit var rowSlot: LinearLayout

    @Before fun setup() {
        activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        content=FrameLayout(activity)
        activity.setContentView(content)
        Hooks.gCurrentActivity=activity
        Hooks.gPkg="com.phoenix.read"
        Hooks.gTargetVersionCode=CnHost.CODE
        Hooks.gMasterOn=true
        Hooks.gBottomTabsOn=true
        Hooks.gAppForeground=true
        Hooks.gVideoPaused=false
        Hooks.gSavedViewStates.clear()
        Hooks.gPauseForcedStates.clear()
        Hooks.clearReserveForTest()
        Hooks.reserveGapForTest=0
        pager=FrameLayout(activity)
        tab=FrameLayout(activity)
        Hooks.topNames[tab]="apm"
        content.addView(pager,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=165})
        content.addView(tab,FrameLayout.LayoutParams(-1,148))
        Hooks.frameHolder=FrameHolder(pager,CommentVideoIdentity("series","vid",""))
        root=ExpandSeekBarDragFrameLayout(activity)
        pager.addView(root,FrameLayout.LayoutParams(-1,-1))
        video=RoundFrameLayout(activity)
        gesture=VideoGestureDetectLayout(activity)
        root.addView(video,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=120})
        root.addView(gesture,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=120})
        named(video,"idb",0x7f020001)
        named(gesture,"e2k",0x7f020002)
        val layer=FrameLayout(activity)
        val slot=FrameLayout(activity)
        val body=FrameLayout(activity)
        val row=LinearLayout(activity)
        val container=FrameLayout(activity)
        catalog=FrameLayout(activity)
        bodySlot=body
        rowSlot=row
        named(layer,"i5c",0x7f020003)
        named(slot,"hh",0x7f020004)
        named(row,"apn",0x7f020005)
        named(container,"apg",0x7f020006)
        named(catalog,"i_3",0x7f020007)
        root.addView(layer);layer.addView(slot);slot.addView(body);body.addView(row);row.addView(container);container.addView(catalog)
        catalog.visibility=View.GONE
    }

    private fun named(view:View,name:String,id:Int) {
        view.id=id
        ViewportResourceShadow.names[id]=name
    }
    private fun margin(view:View)=(view.layoutParams as ViewGroup.MarginLayoutParams).bottomMargin

    @After fun cleanup() {
        CnSeriesBottomReserve.restore()
        Hooks.clearReserveForTest()
        Hooks.gSavedViewStates.clear()
        Hooks.gPauseForcedStates.clear()
        Hooks.reserveGapForTest=0
        Hooks.frameHolder=null
        Hooks.bottomFrameForTest=null
        Hooks.gOriginalMainBottomHeightPx=0
        Hooks.gVideoScrolling.clear()
        Hooks.gNavBarOff=false
        PauseRootInsetsShadow.insets=WindowInsets.Builder().build()
        Hooks.gAppForeground=true
        Hooks.gCurrentActivity=null
        activity.finish()
    }

    private fun feed(native:Int):Pair<View,View> {
        video.addView(SurfaceView(activity),FrameLayout.LayoutParams(1264,711,Gravity.CENTER))
        content.removeView(pager)
        pager.removeView(root)
        val touch=ContainerTouchListenView(activity)
        pager=SingleViewPager2Container(activity)
        Hooks.topNames[touch]="jdb"
        Hooks.topNames[pager]="l23"
        Hooks.bottomFrameForTest=tab
        Hooks.gOriginalMainBottomHeightPx=148
        Hooks.gSavedViewStates[tab]=SavedViewState(View.VISIBLE,1f)
        Hooks.frameHolder=FrameHolder(root,CommentVideoIdentity("series","vid",""))
        content.addView(touch,FrameLayout.LayoutParams(-1,-1))
        touch.addView(pager,FrameLayout.LayoutParams(-1,-1).apply { bottomMargin=native })
        pager.addView(root,FrameLayout.LayoutParams(-1,-1))
        val controls=ConstraintLayout(activity).apply { id=View.generateViewId();Hooks.topNames[this]="i5c" }
        val overlay=RelativeLayout(activity).apply { id=View.generateViewId();Hooks.topNames[this]="i5b" }
        root.addView(overlay,FrameLayout.LayoutParams(-1,-1))
        root.addView(controls,FrameLayout.LayoutParams(-1,-1))
        val drag=FrameLayout(activity)
        val panel=ConstraintLayout(activity).apply { id=View.generateViewId();Hooks.topNames[this]="th" }
        for (name in listOf("j52","htw")) panel.addView(View(activity).apply { Hooks.topNames[this]=name })
        drag.addView(panel)
        overlay.addView(drag,RelativeLayout.LayoutParams(-1,-2).apply { addRule(RelativeLayout.ALIGN_PARENT_BOTTOM);bottomMargin=19 })
        rendererTop()
        tab.visibility=View.GONE
        Hooks.syncHomeControlLayer(controls)
        Hooks.syncHomeControlLayer(panel)
        rendererTop()
        return controls to drag
    }

    @Test fun nestedTabCallbacksAndPauseKeepTheSameProgressAnchor() {
        val (controls,_)=feed(17)
        assertEquals(165,margin(controls))
        for (id in listOf("g8x","b8")) {
            val child=FrameLayout(activity).apply { Hooks.topNames[this]=id }
            tab.addView(child)
            Hooks.updateHomeTabReserves(child)
            assertEquals(id,0,margin(pager))
            assertEquals(id,165,margin(controls))
        }
        Hooks.gVideoPaused=true
        tab.visibility=View.VISIBLE
        Hooks.updateHomeTabReserves(tab)
        assertEquals(165,margin(controls))
        assertEquals(0,margin(pager))
    }

    @Test fun dragPreviewRetainsItsOwnMarginAboveTheSameTabReserve() {
        val (controls,drag)=feed(165)
        assertEquals(165,margin(controls))
        assertEquals(184,margin(drag))
        val other=FrameLayout(activity)
        (drag.parent as ViewGroup).addView(other,RelativeLayout.LayoutParams(-1,-2).apply { addRule(RelativeLayout.ALIGN_PARENT_BOTTOM) })
        Hooks.syncHomeControlLayer(other)
        assertEquals(0,margin(other))
        repeat(3) { Hooks.syncHomeTabReserve(pager,180);Hooks.syncHomeControlLayer(controls) }
        assertEquals(199,margin(drag))
        Hooks.gBottomTabsOn=false
        Hooks.updateHomeTabReserves(tab)
        assertEquals(180,margin(pager))
        assertEquals(0,margin(controls))
        assertEquals(19,margin(drag))
    }

    @Test fun cn75164NestedBarEventsKeepTheEntireVideoAndOnlyInsetControls() {
        Hooks.gTargetVersionCode=75164L
        tab.layoutParams=FrameLayout.LayoutParams(-1,162)
        tab.layout(0,2526,1216,2688)
        val (controls,drag)=feed(181)
        val child=FrameLayout(activity)
        Hooks.topNames[child]="g8x"
        tab.addView(child)
        fun measureFeed() {
            content.measure(View.MeasureSpec.makeMeasureSpec(1216,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(2688,View.MeasureSpec.EXACTLY))
            content.layout(0,0,1216,2688)
        }
        measureFeed()
        Hooks.updateHomeTabReserves(child)
        measureFeed()
        assertEquals(162,tab.height)
        assertEquals(2688,pager.height)
        assertEquals(2688,root.height)
        assertEquals(2507,controls.height)
        assertEquals(200,margin(drag))
        Hooks.gOriginalMainBottomHeightPx=162
        Hooks.syncHomeTabReserve(pager,19)
        assertEquals(181,margin(controls))
        Hooks.frameHolder=null
        Hooks.gVideoScrolling[root]=true
        Hooks.updateHomeTabReserves(tab)
        assertEquals(0,margin(pager))
        Hooks.gBottomTabsOn=false
        Hooks.updateHomeTabReserves(tab)
        assertEquals(19,margin(pager))
        assertEquals(0,margin(controls))
        assertEquals(19,margin(drag))
    }

    @Test fun cn75164ReclaimsTheHiddenBarDuringAHolderGapOnlyOnTheBoundFeed() {
        Hooks.gTargetVersionCode=75164L
        val (controls,_)=feed(181)
        Hooks.frameHolder=null
        Hooks.gUiHiddenTargets[tab]=View.GONE
        try {
            Hooks.syncHomeTabReserve(pager,181)
            assertEquals(0,margin(pager))
            assertEquals(181,margin(controls))
            Hooks.gSavedViewStates[tab]=SavedViewState(View.GONE,1f)
            Hooks.syncHomeTabReserve(pager,181)
            assertEquals(181,margin(pager))
            Hooks.gSavedViewStates[tab]=SavedViewState(View.VISIBLE,1f)
            Hooks.topNames[pager]="unrelated"
            Hooks.syncHomeTabReserve(pager,181)
            assertEquals(181,margin(pager))
        } finally { Hooks.gUiHiddenTargets.remove(tab) }
    }

    @Test fun midSwipeWithoutAMajorityHolderDoesNotResizeThePage() {
        val (controls,drag)=feed(165)
        Hooks.frameHolder=null
        Hooks.gVideoScrolling[root]=true
        Hooks.updateHomeTabReserves(tab)
        assertEquals(0,margin(pager))
        assertEquals(165,margin(controls))
        assertEquals(184,margin(drag))
        Hooks.gVideoScrolling.clear()
        Hooks.updateHomeTabReserves(tab)
        assertEquals(165,margin(pager))
        assertEquals(19,margin(drag))
    }

    @Test fun dragDetachAndLateBindRestoreOnlyOwnedMargins() {
        val (controls,drag)=feed(165)
        val parent=drag.parent as ViewGroup
        parent.removeView(drag)
        assertEquals(19,margin(drag))
        assertFalse(Hooks.homeControlInsets.containsKey(drag))
        parent.addView(drag)
        Hooks.syncHomeControlLayer((drag as ViewGroup).getChildAt(0))
        assertEquals(184,margin(drag))
        assertEquals(165,margin(controls))
        Hooks.stopPlaybackViewport(null)
        assertEquals(19,margin(drag))
        assertEquals(0,margin(controls))
    }

    @Test fun hiddenNavigationKeepsOriginalGapAboveTabBarWithoutAddingNavInset() {
        val nav=Insets.of(0,0,0,48)
        val builder=WindowInsets.Builder()
        if (android.os.Build.VERSION.SDK_INT>=30) builder.setInsetsIgnoringVisibility(WindowInsets.Type.navigationBars(),nav)
        else builder.setStableInsets(nav)
        PauseRootInsetsShadow.insets=builder.build()
        Hooks.gNavBarOff=true
        val decor=activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(1264,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2780,View.MeasureSpec.EXACTLY))
        decor.layout(0,0,1264,2780)
        var node=content.parent as? View
        while (node is View && node !== decor) {
            node.layout(0,0,1264,2780)
            node=node.parent as? View
        }
        val (controls,drag)=feed(17)
        assertEquals(2780,pager.height)
        assertEquals(165,margin(controls))
        assertEquals(2615,controls.bottom)
        assertEquals(184,margin(drag))
        Hooks.gVideoPaused=true
        tab.visibility=View.VISIBLE
        Hooks.updateHomeTabReserves(tab)
        assertEquals(165,margin(controls))
        assertEquals(184,margin(drag))
        Hooks.gNavBarOff=false
        Hooks.updateHomeTabReserves(tab)
        assertEquals(165,margin(controls))
    }

    @Test fun recentTasksKeepTheReclaimedTabSpaceAcrossFocusLoss() {
        video.layoutParams=FrameLayout.LayoutParams(-1,-1)
        video.addView(SurfaceView(activity),FrameLayout.LayoutParams(1264,711,Gravity.CENTER))
        Hooks.gSavedViewStates[tab]=SavedViewState(View.VISIBLE,1f)
        tab.visibility=View.GONE
        Hooks.reserveForTest(pager,tab)
        val center=rendererTop()
        assertEquals(2780,pager.height)
        repeat(3) {
            Hooks.gAppForeground=false
            Hooks.stopPlaybackViewport(activity)
            assertEquals("onPause restored the hidden Tab margin",0,margin(pager))
            Hooks.frameHolder=null
            Hooks.updateHomeTabReserves(tab)
            assertEquals("late visibility callback reopened the bottom strip",0,margin(pager))
            assertEquals(center,rendererTop())
            assertEquals(2780,pager.height)
            Hooks.gAppForeground=true
            Hooks.frameHolder=FrameHolder(pager,CommentVideoIdentity("series","vid",""))
            Hooks.reserveForTest(pager,tab)
            assertEquals(center,rendererTop())
        }
        Hooks.frameHolder=null
        Hooks.updateHomeTabReserves(tab)
        assertEquals(165,margin(pager))
    }

    @Test fun retainedPagerReleasesLatestNativeMarginOnWindowChangeOrDisable() {
        Hooks.reserveForTest(pager,tab)
        Hooks.gAppForeground=false
        Hooks.stopPlaybackViewport(activity)
        Hooks.frameHolder=null
        Hooks.applyHomeTabReserve(pager,false,188,tab)
        assertEquals(0,margin(pager))
        Hooks.stopPlaybackViewport(null)
        assertEquals(188,margin(pager))
        assertTrue(Hooks.homeTabReserves.isEmpty())
        Hooks.gAppForeground=true
        Hooks.frameHolder=FrameHolder(pager,CommentVideoIdentity("series","vid",""))
        Hooks.reserveForTest(pager,tab)
        Hooks.gAppForeground=false
        Hooks.gMasterOn=false
        Hooks.stopPlaybackViewport(activity)
        assertEquals(188,margin(pager))
    }

    @Test fun whiteBackdropStaysUntilWindowHandoff() {
        val native=android.graphics.drawable.ColorDrawable(android.graphics.Color.BLACK)
        val previousColor=VideoBackgroundStore.color
        val previousEnabled=VideoBackgroundStore.enabled
        val previousVersion=Hooks.gTargetVersionCode
        try {
            Hooks.gTargetVersionCode=75232L
            Hooks.gBottomTabsOn=false
            video.background=native
            VideoBackgroundStore.setColor(null,android.graphics.Color.WHITE)
            VideoBackgroundStore.setEnabled(null,true)
            VideoBackground.applyRound(video)
            val applied=video.background
            assertEquals(android.graphics.Color.WHITE,(applied as android.graphics.drawable.ColorDrawable).color)
            Hooks.gAppForeground=false
            Hooks.stopPlaybackViewport(activity)
            assertSame(applied,video.background)
            Hooks.stopPlaybackViewport(null)
            assertSame(native,video.background)
        } finally {
            VideoBackground.restore()
            VideoBackgroundStore.setEnabled(null,previousEnabled)
            VideoBackgroundStore.setColor(null,previousColor)
            Hooks.gTargetVersionCode=previousVersion
        }
    }

    @Test fun backgroundDoesNotExpandAnUnclaimedPager() {
        Hooks.gAppForeground=false
        Hooks.frameHolder=null
        Hooks.reserveForTest(pager,tab)
        assertFalse(Hooks.keepPausedViewport(activity))
        assertEquals(165,margin(pager))
    }

    @Test fun mainPagerDoesNotShrinkWhenBottomBarReturnsOnPause() {
        tab.visibility=View.GONE
        Hooks.gSavedViewStates[tab]=SavedViewState(View.VISIBLE,1f)
        Hooks.reserveForTest(pager,tab)
        assertEquals(0,margin(pager))
        Hooks.gVideoPaused=true
        tab.visibility=View.VISIBLE
        Hooks.reserveForTest(pager,tab)
        assertEquals(0,margin(pager))
        Hooks.gVideoPaused=false
        tab.visibility=View.GONE
        Hooks.reserveForTest(pager,tab)
        assertEquals(0,margin(pager))
        Hooks.gBottomTabsOn=false
        Hooks.reserveForTest(pager,tab)
        assertEquals(165,margin(pager))
    }

    private fun rendererTop():Int {
        content.measure(View.MeasureSpec.makeMeasureSpec(1264,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2780,View.MeasureSpec.EXACTLY))
        content.layout(0,0,1264,2780)
        return video.getChildAt(0).top
    }

    @Test fun actualHomeRendererCenterNeverMovesAcrossPauseAndPlay() {
        video.layoutParams=FrameLayout.LayoutParams(-1,-1)
        video.addView(SurfaceView(activity),FrameLayout.LayoutParams(1264,711,Gravity.CENTER))
        Hooks.gSavedViewStates[tab]=SavedViewState(View.VISIBLE,1f)
        tab.visibility=View.GONE
        Hooks.reserveForTest(pager,tab)
        val playing=rendererTop()
        Hooks.gVideoPaused=true
        tab.visibility=View.VISIBLE
        Hooks.reserveForTest(pager,tab)
        val paused=rendererTop()
        Hooks.gVideoPaused=false
        tab.visibility=View.GONE
        Hooks.reserveForTest(pager,tab)
        assertEquals(playing,paused)
        assertEquals(playing,rendererTop())
        assertEquals(711,video.getChildAt(0).height)
    }

    @Test fun actualSeriesRendererCenterNeverMovesWhenCatalogReturns() {
        video.addView(SurfaceView(activity),FrameLayout.LayoutParams(1264,711,Gravity.CENTER))
        CnSeriesBottomReserve.sync(root,true,{})
        val playing=rendererTop()
        catalog.visibility=View.VISIBLE
        CnSeriesBottomReserve.sync(root,false,{},preserveViewport=true)
        assertEquals(playing,rendererTop())
        catalog.visibility=View.GONE
        CnSeriesBottomReserve.sync(root,true,{})
        assertEquals(playing,rendererTop())
    }

    @Test fun nativeGapCorrectionNoLongerResizesWholePager() {
        Hooks.gBottomTabsOn=false
        Hooks.reserveGapForTest=41
        Hooks.reserveForTest(pager,tab)
        assertEquals(165,margin(pager))
        Hooks.reserveGapForTest=0
        Hooks.gVideoPaused=true
        Hooks.reserveForTest(pager,tab)
        assertEquals(165,margin(pager))
    }

    @Test fun nativePagerUpdateDuringPauseKeepsStableViewportAndRestoresLatest() {
        Hooks.reserveForTest(pager,tab)
        (pager.layoutParams as FrameLayout.LayoutParams).bottomMargin=180
        Hooks.gVideoPaused=true
        Hooks.reserveForTest(pager,tab)
        assertEquals(0,margin(pager))
        Hooks.gMasterOn=false
        Hooks.reserveForTest(pager,tab)
        assertEquals(180,margin(pager))
    }

    @Test fun nonVideoMainPageAndNativeGoneBarKeepNativeReserve() {
        Hooks.frameHolder=null
        Hooks.reserveForTest(pager,tab)
        assertEquals(165,margin(pager))
        Hooks.frameHolder=FrameHolder(pager,CommentVideoIdentity("series","vid",""))
        tab.visibility=View.GONE
        Hooks.reserveForTest(pager,tab)
        assertEquals(165,margin(pager))
    }

    @Test fun seriesPlaybackAndPauseShareSameRendererMargin() {
        CnSeriesBottomReserve.sync(root,true,{})
        assertEquals(0,margin(video))
        assertEquals(0,margin(gesture))
        catalog.visibility=View.VISIBLE
        CnSeriesBottomReserve.sync(root,false,{},preserveViewport=true)
        assertEquals(0,margin(video))
        assertEquals(0,margin(gesture))
        CnSeriesBottomReserve.sync(root,false,{},preserveViewport=false)
        assertEquals(120,margin(video))
        assertEquals(120,margin(gesture))
    }

    @Test fun firstPausedBindUsesSameViewportAsNextPlay() {
        catalog.visibility=View.VISIBLE
        CnSeriesBottomReserve.sync(root,false,{},preserveViewport=true)
        assertEquals(0,margin(video))
        catalog.visibility=View.GONE
        CnSeriesBottomReserve.sync(root,true,{})
        assertEquals(0,margin(video))
    }

    @Test fun nativeSeriesMarginUpdateDuringPauseDoesNotResizeRenderer() {
        CnSeriesBottomReserve.sync(root,true,{})
        catalog.visibility=View.VISIBLE
        val native=FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=144}
        CnSeriesBottomReserve.onNativeLayoutParams(video,native,false,preserveViewport=true)
        video.layoutParams=native
        assertEquals(0,margin(video))
        CnSeriesBottomReserve.restore(root)
        assertEquals(144,margin(video))
    }

    @Test fun operationShellWithOnlyHiddenButtonsStillExpandsVideo() {
        val operations=FrameLayout(activity)
        named(operations,"apo",0x7f020008)
        operations.addView(View(activity).apply{visibility=View.GONE})
        bodySlot.addView(operations)
        catalog.visibility=View.GONE
        CnSeriesBottomReserve.sync(root,true,{})
        assertEquals(0,margin(video))
        assertEquals(0,margin(gesture))
    }

    @Test fun visibleOperationButtonKeepsReserve() {
        val operations=FrameLayout(activity)
        named(operations,"apo",0x7f020009)
        operations.addView(View(activity))
        bodySlot.addView(operations)
        catalog.visibility=View.GONE
        CnSeriesBottomReserve.sync(root,true,{})
        assertEquals(120,margin(video))
    }

    @Test fun hiddenRowInsideHiddenCatalogStillExpandsVideo() {
        rowSlot.visibility=View.GONE
        catalog.visibility=View.GONE
        CnSeriesBottomReserve.sync(root,true,{})
        assertEquals(0,margin(video))
    }

    @Test fun missingCatalogContractDoesNotExpandUnrelatedVideo() {
        val layer=root.getChildAt(2)
        root.removeView(layer)
        CnSeriesBottomReserve.sync(root,false,{},preserveViewport=true)
        assertEquals(120,margin(video))
        assertEquals(120,margin(gesture))
    }

    @Test fun switchingNativeParentEndsReserveOwnership() {
        CnSeriesBottomReserve.sync(root,true,{})
        root.removeView(video)
        content.addView(video,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=77})
        CnSeriesBottomReserve.restore(root)
        assertEquals(77,margin(video))
    }

    private fun fillLayer(slotChild:Boolean,nativeProgress:Boolean):ConstraintLayout {
        val layer=ConstraintLayout(activity)
        content.addView(layer,FrameLayout.LayoutParams(-1,-1))
        val guide=View(activity)
        named(guide,"bottom_guide_line",0x7f0200a1)
        layer.addView(guide,FrameLayout.LayoutParams(-1,-2))
        val slot=View(activity)
        named(slot,"i2g",0x7f0200a2)
        layer.addView(slot,FrameLayout.LayoutParams(-1,8))
        var id=0x7f0200b0
        for(name in listOf("bottom_interact_container","single_entrance_container","watch_complete_container","book_container","bottom_relate_series_container")) {
            val block=FrameLayout(activity)
            named(block,name,id++)
            block.visibility=View.GONE
            layer.addView(block,FrameLayout.LayoutParams(-1,-2))
        }
        val below=FrameLayout(activity)
        named(below,"hh",0x7f0200c0)
        layer.addView(below,FrameLayout.LayoutParams(-1,-2))
        if(slotChild) below.addView(View(activity))
        val bar=View(activity)
        named(bar,"i_s",0x7f0200c1)
        layer.addView(bar,FrameLayout.LayoutParams(-1,40))
        if(nativeProgress) bar.layout(0,0,100,40)
        return layer
    }

    @Test fun belowGuideIsEmptyWhenSlotAndProgressShowNothing() {
        assertFalse(CnSeriesBottomReserve.belowGuideVisible(fillLayer(slotChild=false,nativeProgress=false)))
    }

    @Test fun belowGuideReportsVisibleCatalogContent() {
        assertTrue(CnSeriesBottomReserve.belowGuideVisible(fillLayer(slotChild=true,nativeProgress=false)))
    }

    @Test fun belowGuideReportsVisibleProgressBar() {
        assertTrue(CnSeriesBottomReserve.belowGuideVisible(fillLayer(slotChild=false,nativeProgress=true)))
    }
}

@Implements(Resources::class)
class ViewportResourceShadow:ShadowResources() {
    companion object {val names=HashMap<Int,String>()}
    @Implementation
    fun getResourceEntryName(id:Int):String=names[id]?:throw Resources.NotFoundException()
}
