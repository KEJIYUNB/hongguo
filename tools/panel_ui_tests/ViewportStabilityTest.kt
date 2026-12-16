package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.view.View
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
@Config(sdk = [29, 34], manifest = Config.NONE, shadows=[ViewportResourceShadow::class])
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

    @Before fun setup() {
        activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        content=FrameLayout(activity)
        activity.setContentView(content)
        Hooks.gCurrentActivity=activity
        Hooks.gPkg="com.phoenix.read"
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
        Hooks.topNames[tab]="apk"
        content.addView(pager,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=165})
        content.addView(tab,FrameLayout.LayoutParams(-1,148))
        Hooks.frameHolder=FrameHolder(pager,CommentVideoIdentity("series","vid",""))
        root=ExpandSeekBarDragFrameLayout(activity)
        pager.addView(root,FrameLayout.LayoutParams(-1,-1))
        video=RoundFrameLayout(activity)
        gesture=VideoGestureDetectLayout(activity)
        root.addView(video,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=120})
        root.addView(gesture,FrameLayout.LayoutParams(-1,-1).apply{bottomMargin=120})
        named(video,"ibx",0x7f020001)
        named(gesture,"e2p",0x7f020002)
        val layer=FrameLayout(activity)
        val slot=FrameLayout(activity)
        val body=FrameLayout(activity)
        val row=LinearLayout(activity)
        val container=FrameLayout(activity)
        catalog=FrameLayout(activity)
        named(layer,"i45",0x7f020003)
        named(slot,"hg",0x7f020004)
        named(row,"apl",0x7f020005)
        named(container,"ape",0x7f020006)
        named(catalog,"i8p",0x7f020007)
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
        Hooks.gAppForeground=true
        Hooks.gCurrentActivity=null
        activity.finish()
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
            Hooks.gTargetVersionCode=74964L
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
}

@Implements(Resources::class)
class ViewportResourceShadow:ShadowResources() {
    companion object {val names=HashMap<Int,String>()}
    @Implementation
    fun getResourceEntryName(id:Int):String=names[id]?:throw Resources.NotFoundException()
}
