package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.animation.ValueAnimator
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.dragon.read.kmp.historytab.EditState
import com.dragon.read.widget.ConfirmDialogBuilder
import org.robolectric.util.ReflectionHelpers
import org.robolectric.shadows.ShadowChoreographer
import java.time.Duration
import com.dragon.read.widget.BottomTabBarLayout
import com.dragon.read.component.biz.impl.bookshelf.minetab.BookshelfHistoryMineTabKMPFragment
import com.dragon.read.component.biz.impl.bookshelf.minetab.BookshelfHistoryMineTabFragment
import com.dragon.read.component.biz.impl.mine.widget.HongguoMineMainLayout
import com.dragon.read.compose.TreeLifecycleComposeContainer
import com.dragon.read.widget.BottomTabFrameLayout
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import java.util.concurrent.TimeUnit
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadow.api.Shadow
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(sdk=[29,34],manifest=Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class HistoryEditLayoutTest {
    private lateinit var activity:Activity
    private lateinit var content:FrameLayout
    private lateinit var panel:HongguoMineMainLayout
    private lateinit var page:FrameLayout
    private lateinit var frame:BottomTabFrameLayout
    private lateinit var bar:TreeLifecycleComposeContainer
    private lateinit var fragment:BookshelfHistoryMineTabKMPFragment
    private lateinit var emitter:BookshelfHistoryMineTabKMPFragment.`observeEditState$1$a`
    private lateinit var module:MainHook
    private lateinit var emit:Method
    private var emitted=0
    private var screenWidth=1264

    @Before fun setup() {
        HistoryEditLayout.stop()
        ConfirmDialogBuilder.shown=null
        durationScale(1f)
        activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.actionBar?.hide()
        Hooks.gPkg="com.phoenix.read"
        Hooks.gTargetVersionCode=75232L
        Hooks.gMasterOn=true
        Hooks.gAppForeground=true
        Hooks.gBottomTabsOn=false
        Hooks.gCurrentActivity=activity
        content=FrameLayout(activity)
        activity.setContentView(content)
        panel=HongguoMineMainLayout(activity)
        content.addView(panel,FrameLayout.LayoutParams(-1,-1))
        page=FrameLayout(activity)
        panel.addView(page,FrameLayout.LayoutParams(-1,-1))
        frame=BottomTabFrameLayout(activity)
        content.addView(frame,FrameLayout.LayoutParams(-1,148,Gravity.BOTTOM))
        bar=TreeLifecycleComposeContainer(activity)
        frame.addView(bar,FrameLayout.LayoutParams(-1,148,Gravity.BOTTOM))
        fragment=BookshelfHistoryMineTabKMPFragment(page)
        fragment.bottom=bar
        fragment.title=TreeLifecycleComposeContainer(activity).also {
            content.addView(it,FrameLayout.LayoutParams(-1,100,Gravity.TOP))
        }
        emitter=BookshelfHistoryMineTabKMPFragment.`observeEditState$1$a`(fragment)
        module=MainHook()
        HistoryEditLayout.install(module,emitter.javaClass.classLoader)
        emit=module.hooks.keys.single {it.name=="emit"}
        geometry()
    }

    @After fun cleanup() {
        HistoryEditLayout.stop()
        Hooks.gAppForeground=true
        LiquidGlassBar.restoreAll()
        LiquidGlassBar.enabled=false
        Hooks.gCurrentActivity=null
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.SECONDS)
        ConfirmDialogBuilder.shown=null
        activity.finish()
    }

    private fun geometry(top:Int=120,panelHeight:Int=2247,frameTop:Int=2632,window:Int=2780) {
        val decor=activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(screenWidth,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(window,View.MeasureSpec.EXACTLY))
        decor.layout(0,0,screenWidth,window)
        var ancestor=content.parent as? View
        while(ancestor!==decor) {
            val current=ancestor?:break
            current.layout(0,0,screenWidth,window)
            ancestor=current.parent as? View
        }
        content.layout(0,0,screenWidth,window)
        panel.layout(0,top,screenWidth,top+panelHeight)
        page.layout(0,0,screenWidth,panelHeight)
        frame.layout(0,frameTop,screenWidth,window)
        bar.layout(0,0,screenWidth,148)
    }

    private fun call(editing:Boolean,original:()->Any?={emitted++;editing}):Any? = module.hooks.getValue(emit)
        .intercept(object:XposedInterface.Chain {
            override val thisObject:Any=emitter
            override val args:List<Any?> = listOf(editing,null)
            override fun proceed():Any?=original()
        })

    private fun settle() {
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
        geometry(top=120,panelHeight=2392)
        content.viewTreeObserver.dispatchOnGlobalLayout()
    }
    private fun height()=panel.layoutParams.height

    private fun lifecycle(name:String) {
        val method=module.hooks.keys.single {it.name==name && it.declaringClass.isInstance(fragment)}
        module.hooks.getValue(method).intercept(object:XposedInterface.Chain {
            override val thisObject:Any=fragment
            override val args:List<Any?> = emptyList()
            override fun proceed()=Unit
        })
    }

    private fun mountGlass():LiquidGlassView {
        LiquidGlassBar.enabled=true
        val tabs=BottomTabBarLayout(activity)
        tabs.add(com.dragon.read.rpc.model.BottomTabBarItemType.MyProfile,"我的")
        frame.addView(tabs,FrameLayout.LayoutParams(-1,148))
        LiquidGlassBar.sync(frame)
        return checkNotNull(content.findViewWithTag("KEJIYU_LIQUID_GLASS_BAR"))
    }

    private fun durationScale(value:Float) {
        ReflectionHelpers.callStaticMethod<Unit>(ValueAnimator::class.java,"setDurationScale",
            ReflectionHelpers.ClassParameter.from(Float::class.javaPrimitiveType!!,value))
    }

    private fun drawFrame() {
        repeat(3) {
            geometry()
            content.viewTreeObserver.dispatchOnPreDraw()
        }
    }

    private fun select(vararg ids:String) {
        fragment.model.F.current=EditState(ids.toSet())
        drawFrame()
    }

    private fun trash()=content.findViewWithTag<View>("KEJIYU_HISTORY_GLASS_TRASH")

    private fun edit():LiquidGlassView {
        val glass=mountGlass()
        call(true)
        repeat(3) { drawFrame() }
        glass.alpha=1f
        drawFrame()
        return glass
    }

    private fun advance(ms:Long=1200) {
        val main=Shadows.shadowOf(Looper.getMainLooper())
        if (ShadowChoreographer.isPaused()) {
            repeat((ms/16).toInt()) { main.idleFor(16,TimeUnit.MILLISECONDS) }
        } else main.idleFor(ms,TimeUnit.MILLISECONDS)
        drawFrame()
    }

    @Test fun editingShowsOnlySelectedTrashBesideGlass() {
        val glass=edit()
        assertNull(content.findViewWithTag<View>("KEJIYU_HISTORY_EDIT_DELETE"))
        assertNull(trash())
        select("one")
        advance()
        val button=checkNotNull(trash())
        assertTrue(button.isClickable && button.isFocusable)
        assertTrue(button.width>=48*activity.resources.displayMetrics.density)
        assertTrue(button.x>glass.x+(button as HistoryTrashView).shape.panel.right)
        assertTrue(button.x+button.width<=content.width)
        assertEquals(glass.y+glass.height/2f,button.y+button.height/2f,1f)
        assertEquals(View.VISIBLE,glass.visibility)
        assertEquals(View.INVISIBLE,frame.visibility)
        select("one","two")
        assertSame(button,trash())
        assertTrue(button.contentDescription.toString().contains("2"))
        assertEquals(0,fragment.model.reads)
        select()
        assertFalse(button.isClickable)
        advance()
        assertNull(trash())
        assertEquals(0,fragment.model.deletes)
    }

    @Test fun selectionMotionIsContinuousAndReversible() {
        screenWidth=320
        ShadowChoreographer.setPaused(true)
        ShadowChoreographer.setFrameDelay(Duration.ofMillis(16))
        edit()
        select("one")
        val button=checkNotNull(trash())
        val start=button.x
        advance(96)
        assertTrue("start=$start mid=${button.x} alpha=${button.alpha}",button.x>start)
        assertFalse("start=$start x=${button.x} alpha=${button.alpha}",button.isClickable)
        val mid=button.x
        select()
        assertEquals(mid,button.x,1f)
        advance(64)
        select("two")
        assertSame(button,trash())
        advance()
        assertTrue(button.x>mid)
        assertTrue("x=${button.x}, alpha=${button.alpha}, mid=$mid",button.isClickable)
        select()
        advance(96)
        assertSame(button,trash())
        assertFalse(button.isClickable)
        advance()
        assertNull(trash())
    }

    @Test fun backgroundKeepsSelectionAndTeardownRemovesTrash() {
        edit()
        select("a")
        advance()
        val button=checkNotNull(trash())
        repeat(2) {
            Hooks.gAppForeground=false
            lifecycle("onInvisible")
            Hooks.gAppForeground=true
            lifecycle("onVisible")
            drawFrame()
            assertSame(button,trash())
        }
        lifecycle("onDestroyView")
        lifecycle("onVisible")
        drawFrame()
        assertNull(trash())
    }

    @Test fun leavingMineRestoresThePanelAndReturningReusesEditState() {
        edit()
        select("a")
        settle()
        assertEquals(2660,height())
        panel.visibility=View.GONE
        lifecycle("onInvisible")
        assertNull(trash())
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
        panel.visibility=View.VISIBLE
        lifecycle("onVisible")
        drawFrame()
        assertNotNull(trash())
        HistoryEditLayout.stop()
        lifecycle("onVisible")
        drawFrame()
        assertNull(trash())
    }

    @Test fun trashClickRequiresCurrentSelectionAndConfirmation() {
        edit()
        select("a")
        advance()
        val button=checkNotNull(trash())
        button.performClick()
        val first=checkNotNull(ConfirmDialogBuilder.shown)
        assertEquals(0,fragment.model.deletes)
        first.onNegative()
        assertEquals(0,fragment.model.deletes)
        button.performClick()
        val stale=checkNotNull(ConfirmDialogBuilder.shown)
        select("b")
        stale.onConfirm()
        assertEquals(0,fragment.model.deletes)
        button.performClick()
        val current=checkNotNull(ConfirmDialogBuilder.shown)
        current.onConfirm()
        current.onConfirm()
        assertEquals(1,fragment.model.deletes)
        call(false)
        advance()
        assertNull(trash())
    }

    @Test fun zeroMotionAndBusySelectionNeverLeaveAHitTarget() {
        durationScale(0f)
        try {
            edit()
            select("a")
            drawFrame()
            assertTrue(checkNotNull(trash()).isClickable)
            fragment.model.F.current=EditState(setOf("a"),true)
            drawFrame()
            assertNull(trash())
            select("b")
            assertNotNull(trash())
            LiquidGlassBar.restoreAll()
            assertNull(trash())
        } finally { durationScale(1f) }
    }

    @Test @Config(qualifiers="xxhdpi") fun dockRoutesRealTouchesOnlyInsideGlassCircle() {
        val glass=edit()
        select("one")
        advance()
        val button=checkNotNull(trash())
        val shape=(button as HistoryTrashView).shape
        val right=glass.x+shape.panel.right
        assertEquals(right+22f*activity.resources.displayMetrics.density,button.x,1.5f)
        assertTrue(button.x+button.width<content.width)
        val t=android.os.SystemClock.uptimeMillis()
        fun event(action:Int,x:Float,y:Float):Boolean {
            val e=android.view.MotionEvent.obtain(t,t+action,action,x,y,0)
            return try { content.dispatchTouchEvent(e) } finally { e.recycle() }
        }
        event(android.view.MotionEvent.ACTION_DOWN,button.x+1f,button.y+1f)
        event(android.view.MotionEvent.ACTION_UP,button.x+1f,button.y+1f)
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        assertNull(ConfirmDialogBuilder.shown)
        val x=button.x+button.width/2f
        val y=button.y+button.height/2f
        assertTrue(event(android.view.MotionEvent.ACTION_DOWN,x,y))
        assertTrue(event(android.view.MotionEvent.ACTION_UP,x,y))
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        checkNotNull(ConfirmDialogBuilder.shown).onNegative()
        assertEquals(0,fragment.model.deletes)
    }

    @Test fun rapidTapsOnlyShowOneDialogAndEditExitInvalidatesIt() {
        edit()
        select("a")
        advance()
        val button=checkNotNull(trash())
        button.performClick()
        val first=checkNotNull(ConfirmDialogBuilder.shown)
        button.performClick()
        assertSame(first,ConfirmDialogBuilder.shown)
        call(false)
        assertFalse(button.performClick())
        first.onConfirm()
        assertEquals(0,fragment.model.deletes)
        advance()
        assertNull(trash())
    }

    @Test fun nativeEditStateAndPageRemovalDisableActionBeforeNextEmit() {
        edit()
        select("a")
        advance()
        val button=checkNotNull(trash())
        fragment.model.F.current=EditState(setOf("a"),a=false)
        button.performClick()
        assertNull(ConfirmDialogBuilder.shown)
        advance()
        assertNull(trash())
        select("b")
        advance()
        panel.removeView(page)
        drawFrame()
        assertNull(trash())
    }

    @Test fun trashLensHasNoTintLayerOverTheSampledPage() {
        val glass=edit()
        select("a")
        advance()
        val button=checkNotNull(trash())
        val output=android.graphics.Bitmap.createBitmap(button.width,button.height,android.graphics.Bitmap.Config.ARGB_8888)
        val backdrop=android.graphics.Bitmap.createBitmap(64,64,android.graphics.Bitmap.Config.ARGB_8888)
        val field=LiquidGlassView::class.java.getDeclaredField("snapshotBitmap").apply { isAccessible=true }
        val previous=field.get(glass)
        try {
            val fills=mutableListOf<Pair<android.graphics.Shader?,Int>>()
            val outlines=mutableListOf<Int>()
            val canvas=object:android.graphics.Canvas(output) {
                override fun drawPath(path:android.graphics.Path,paint:android.graphics.Paint) {
                    if (paint.style==android.graphics.Paint.Style.FILL) fills.add(paint.shader to paint.color)
                    else outlines.add(paint.color)
                    super.drawPath(path,paint)
                }
            }
            field.set(glass,backdrop)
            button.draw(canvas)
            assertTrue(fills.isNotEmpty())
            assertTrue(fills.first().first is android.graphics.BitmapShader)
            val draw=Shadows.shadowOf(canvas)
            assertEquals(0,draw.circlePaintHistoryCount)
            assertEquals(0xFFFFFF,outlines.first() and 0xFFFFFF)
            assertEquals(2,draw.roundRectPaintHistoryCount)
            fills.clear()
            field.set(glass,null)
            button.draw(canvas)
            val (shader,color)=fills.first()
            assertNull(shader)
            assertEquals(0xFFFFFF,color and 0xFFFFFF)
            assertTrue(android.graphics.Color.alpha(color) in 1..100)
        } finally {
            field.set(glass,previous)
            output.recycle()
            backdrop.recycle()
        }
    }

    @Test fun trashDrawsGlassAndIconButNeverEntersItsOwnBackdrop() {
        val glass=edit()
        select("a")
        advance()
        val button=checkNotNull(trash())
        val bitmap=android.graphics.Bitmap.createBitmap(button.width,button.height,android.graphics.Bitmap.Config.ARGB_8888)
        val canvas=android.graphics.Canvas(bitmap)
        val field=LiquidGlassView::class.java.getDeclaredField("capturing").apply { isAccessible=true }
        field.setBoolean(glass,true)
        try { button.draw(canvas) } finally { field.setBoolean(glass,false) }
        val recorded=Shadows.shadowOf(canvas)
        assertEquals(0,recorded.roundRectPaintHistoryCount)
        assertEquals(0,recorded.arcPaintHistoryCount)
        button.draw(canvas)
        assertEquals(2,recorded.roundRectPaintHistoryCount)
        assertEquals(0,recorded.arcPaintHistoryCount)
        bitmap.recycle()
    }

    @Test fun nativeModeKeepsOriginalDeleteSlotAndNoExtraButton() {
        call(true)
        select("one")
        assertEquals(View.VISIBLE,frame.visibility)
        assertEquals(View.VISIBLE,bar.visibility)
        assertNull(trash())
        assertNull(content.findViewWithTag<View>("KEJIYU_HISTORY_EDIT_DELETE"))
    }

    private fun historyGrid():android.widget.ScrollView {
        mountGlass()
        panel.removeView(page)
        val pager=FrameLayout(activity)
        Hooks.topNames[pager]="gcg"
        panel.addView(pager,FrameLayout.LayoutParams(-1,-1).apply { topMargin=137 })
        pager.addView(page,FrameLayout.LayoutParams(-1,-1))
        page.isNestedScrollingEnabled=true
        val header=FrameLayout(activity)
        Hooks.topNames[header]="gfu"
        val title=checkNotNull(fragment.title)
        content.removeView(title)
        content.addView(header,FrameLayout.LayoutParams(-1,314))
        header.addView(title,FrameLayout.LayoutParams(-1,-1))
        val grid=android.widget.ScrollView(activity)
        grid.addView(View(activity).apply { minimumHeight=5200 },FrameLayout.LayoutParams(-1,-2))
        page.addView(grid,FrameLayout.LayoutParams(-1,-1).apply { topMargin=120 })
        return grid
    }

    private fun layoutHistory(top:Int,window:Int=2780) {
        panel.translationY=(top-538).toFloat()
        repeat(3) {
            geometry(top=538,panelHeight=if(height()>0) height() else window-14,frameTop=window-148,window=window)
            panel.measure(View.MeasureSpec.makeMeasureSpec(screenWidth,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(panel.height,View.MeasureSpec.EXACTLY))
            panel.layout(0,538,screenWidth,538+panel.measuredHeight)
            val group=page.parent as ViewGroup
            page.layout(0,0,group.width,group.height)
            content.viewTreeObserver.dispatchOnPreDraw()
        }
    }

    @Test @Config(qualifiers="xxhdpi") fun repeatedScrollKeepsFirstRowBelowTitleAndLastRowAtBottom() {
        val grid=historyGrid()
        call(true)
        val xy=IntArray(2)
        for (top in listOf(-107,-145,-237,-317,-317,-145,-107)) {
            layoutHistory(top)
            grid.scrollTo(0,grid.getChildAt(0).height)
            assertTrue("grid=${grid.height}, child=${grid.getChildAt(0).height}",grid.scrollY>0)
            grid.scrollTo(0,0)
            grid.getLocationInWindow(xy)
            assertEquals("panelTop=$top",314,xy[1])
            assertEquals(0,grid.scrollY)
            assertEquals(2780,xy[1]+grid.height)
            assertEquals((top-538).toFloat(),panel.translationY,0f)
        }
        call(false)
        assertEquals(0,page.paddingTop)
        assertTrue(page.isNestedScrollingEnabled)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test @Config(qualifiers="xxhdpi") fun onlyEditingGridStopsForwardingScrollAndRestoresHostPadding() {
        val grid=historyGrid()
        page.setPadding(5,7,9,0)
        call(true)
        layoutHistory(-317,2247)
        assertFalse(page.isNestedScrollingEnabled)
        val xy=IntArray(2)
        grid.getLocationInWindow(xy)
        assertEquals(314,xy[1])
        assertEquals(2247,xy[1]+grid.height)
        lifecycle("onInvisible")
        lifecycle("onVisible")
        layoutHistory(-317)
        grid.getLocationInWindow(xy)
        assertEquals(314,xy[1])
        assertEquals(2780,xy[1]+grid.height)
        lifecycle("onDestroyView")
        assertEquals(7,page.paddingTop)
        assertEquals(5,page.paddingLeft)
        assertEquals(9,page.paddingRight)
        assertTrue(page.isNestedScrollingEnabled)
    }

    @Test @Config(qualifiers="xxhdpi") fun changedTitleAndGlassSwitchKeepScrollPositionAndNativeState() {
        val grid=historyGrid()
        page.isNestedScrollingEnabled=false
        page.setPadding(0,6,0,0)
        call(true)
        layoutHistory(-107)
        grid.scrollTo(0,415)
        val title=fragment.title!!.parent as FrameLayout
        title.layoutParams=FrameLayout.LayoutParams(-1,352)
        layoutHistory(-107)
        val xy=IntArray(2)
        grid.getLocationInWindow(xy)
        assertEquals(352,xy[1])
        assertEquals(415,grid.scrollY)
        assertEquals(2780,xy[1]+grid.height)
        LiquidGlassBar.enabled=false
        content.viewTreeObserver.dispatchOnPreDraw()
        assertEquals(6,page.paddingTop)
        assertFalse(page.isNestedScrollingEnabled)
        LiquidGlassBar.enabled=true
        layoutHistory(-107)
        page.setPadding(0,17,0,0)
        call(false)
        assertEquals(17,page.paddingTop)
        assertFalse(page.isNestedScrollingEnabled)
    }

    @Test @Config(qualifiers="xxhdpi") fun firstEditDrawDoesNotWaitForResumeOrSettleTimer() {
        mountGlass()
        geometry(top=538,panelHeight=2766)
        panel.translationY=-645f
        call(true)
        assertTrue(content.viewTreeObserver.dispatchOnPreDraw())
        assertEquals(2887,height())
        assertFalse(content.viewTreeObserver.dispatchOnPreDraw())
        call(false)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test @Config(qualifiers="xxhdpi") fun translatedHistoryFillsRealWindowAcrossResize() {
        mountGlass()
        panel.translationY=-855.1f
        call(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
        for (window in listOf(2247,2780,2247)) {
            geometry(top=538,panelHeight=window-14,frameTop=window-148,window=window)
            content.viewTreeObserver.dispatchOnGlobalLayout()
            assertEquals(window+317,height())
            content.measure(View.MeasureSpec.makeMeasureSpec(1264,View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(window,View.MeasureSpec.EXACTLY))
            content.layout(0,0,1264,window)
            panel.offsetTopAndBottom(538-panel.top)
            val origin=IntArray(2)
            page.getLocationInWindow(origin)
            assertEquals(window,origin[1]+page.height)
            content.viewTreeObserver.dispatchOnGlobalLayout()
            assertEquals(window+317,height())
            assertEquals(-855.1f,panel.translationY,0f)
        }
        call(false)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test @Config(qualifiers="xxhdpi") fun translationWithoutLayoutAndResizeDoNotLeaveAGap() {
        mountGlass()
        call(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
        geometry(top=538,panelHeight=2766)
        panel.translationY=-645f
        content.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(2887,height())
        panel.translationY=-855f
        assertFalse(content.viewTreeObserver.dispatchOnPreDraw())
        assertEquals(3097,height())
        lifecycle("onInvisible")
        assertEquals(3097,height())
        lifecycle("onVisible")
        call(false)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun glassEditingReclaimsHiddenNativeBottomBarSpace() {
        LiquidGlassBar.enabled=true
        try {
            geometry(top=120,panelHeight=2392)
            frame.visibility=View.INVISIBLE
            call(true)
            settle()
            assertEquals(2660,height())
        } finally {
            LiquidGlassBar.enabled=false
        }
    }

    @Test fun reversesBottomGapWithoutMovingNativeTitleOrDeleteBar() = verifyGapCorrection()

    private fun verifyGapCorrection() {
        geometry(top=120,panelHeight=2392)
        val originalTop=panel.top
        call(true)
        settle()
        assertEquals(2512,height())
        assertEquals(originalTop,panel.top)
        assertEquals(0f,panel.translationY,0f)
        assertSame(frame,bar.parent)
        assertEquals(148,bar.layoutParams.height)
        assertEquals(1,emitted)
    }

    @Test fun noGapKeepsMatchParentUnchanged() {
        geometry(top=120,panelHeight=2512)
        call(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
        geometry(top=120,panelHeight=2512)
        content.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun exitRestoresOriginalHeightAndKeepsCallbackResult() {
        geometry(top=120,panelHeight=2392)
        assertEquals(true,call(true))
        settle()
        assertEquals(2512,height())
        assertEquals(false,call(false))
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
        assertEquals(2,emitted)
    }

    @Test fun originalEmitExceptionDoesNotStartCorrection() {
        try {call(true){throw IllegalStateException("native")};fail()}catch(expected:IllegalStateException) {}
        settle()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun quickExitCancelsPendingGeometryChange() {
        call(true)
        call(false)
        settle()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun nativeHeightChangeRemainsOwnedByNativeAfterClose() {
        geometry(top=120,panelHeight=2392)
        call(true)
        settle()
        panel.layoutParams=FrameLayout.LayoutParams(-1,2600)
        call(false)
        assertEquals(2600,height())
    }

    @Test fun currentWindowMismatchCannotChangeOldPage() {
        geometry(top=120,panelHeight=2392)
        call(true)
        Hooks.gCurrentActivity=null
        settle()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun masterOffRestoresOnlyAppliedHeight() {
        geometry(top=120,panelHeight=2392)
        call(true)
        settle()
        Hooks.gMasterOn=false
        content.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun nonBottomComposeSlotIsRejected() {
        (bar.layoutParams as FrameLayout.LayoutParams).gravity=Gravity.TOP
        call(true)
        settle()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun hiddenNativeActionBarDoesNotTriggerCorrection() {
        bar.visibility=View.GONE
        call(true)
        settle()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
        assertEquals(View.GONE,bar.visibility)
    }

    @Test fun excessiveGapIsRejectedInsteadOfExpandingUnrelatedLayout() {
        geometry(top=120,panelHeight=500)
        call(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
        geometry(top=120,panelHeight=500)
        content.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun oldFragmentLifecycleCancelsPendingWork() {
        call(true)
        val method=module.hooks.keys.single {it.name=="onDestroyView"}
        var callbacks=0
        module.hooks.getValue(method).intercept(object:XposedInterface.Chain {
            override val thisObject:Any=fragment
            override val args:List<Any?> = emptyList()
            override fun proceed():Any?{callbacks++;return Unit}
        })
        settle()
        assertEquals(1,callbacks)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun nativeUpwardTranslationGapIsFilledWithoutCancelingNativeMotion() {
        panel.translationY=-120f
        geometry(top=120,panelHeight=2512)
        call(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
        geometry(top=120,panelHeight=2512)
        content.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(2632,height())
        assertEquals(-120f,panel.translationY,0f)
        val origin=IntArray(2)
        panel.getLocationInWindow(origin)
        assertEquals(frame.top,origin[1]+height())
        call(false)
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
        assertEquals(-120f,panel.translationY,0f)
    }

    @Test fun existingBottomReserveIsNotAddedAgain() {
        geometry(top=0,panelHeight=2632)
        call(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(400,TimeUnit.MILLISECONDS)
        geometry(top=0,panelHeight=2632)
        content.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(ViewGroup.LayoutParams.MATCH_PARENT,height())
    }

    @Test fun nativeDeleteClickHandlerIsNotHooked() {
        assertTrue(module.hooks.keys.all { it.name in setOf("emit","onDestroyView","onInvisible","onVisible","onDetach") })
        assertFalse(module.hooks.keys.any {it.name.contains("delete",true)||it.name.contains("click",true)})
    }

    @Test fun nativeHeightUpdateBeforeFirstCorrectionRestoresLatestValue() {
        call(true)
        panel.layoutParams=FrameLayout.LayoutParams(-1,2450)
        settle()
        assertEquals(2512,height())
        call(false)
        assertEquals(2450,height())
    }

    @Test fun anotherLayoutAfterResizeDoesNotAccumulateHeight() {
        call(true)
        settle()
        repeat(10) {
            geometry(top=120,panelHeight=2512)
            content.viewTreeObserver.dispatchOnGlobalLayout()
        }
        assertEquals(2512,height())
        assertEquals(0f,panel.translationY,0f)
    }

    @Test fun internationalEditOnlyFillsConfirmedGapAndRestores() {
        Hooks.gPkg="com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode=74332L
        module=MainHook()
        HistoryEditLayout.install(module,emitter.javaClass.classLoader)
        assertTrue(module.hooks.keys.any { it.name=="emit" })
        emit=module.hooks.keys.single { it.name=="emit" }
        val original=height()
        verifyGapCorrection()
        call(false)
        assertEquals(original,height())
    }

    private fun international() {
        Hooks.gPkg=TargetNames.OVERSEA_PACKAGE
        Hooks.gTargetVersionCode=74332L
        module=MainHook()
        HistoryEditLayout.install(module,emitter.javaClass.classLoader)
        emit=module.hooks.keys.single { it.name=="emit" }
    }

    @Test fun internationalSelectionUsesOnlyCurrentPageAndConfirmedItems() {
        international()
        edit()
        val model=fragment.overseas
        select("unrelated")
        assertNull(trash())
        model.E.current=EditState(setOf("a","b"))
        drawFrame()
        advance()
        val button=checkNotNull(trash())
        assertEquals("删除已选的 2 条历史记录",button.contentDescription)
        button.performClick()
        checkNotNull(ConfirmDialogBuilder.shown).onNegative()
        button.performClick()
        val stale=checkNotNull(ConfirmDialogBuilder.shown)
        model.E.current=EditState(setOf("a","c"))
        stale.onConfirm()
        assertEquals(0,model.deletes)
        button.performClick()
        val dialog=checkNotNull(ConfirmDialogBuilder.shown)
        dialog.onConfirm()
        dialog.onConfirm()
        assertEquals(1,model.deletes)
        assertEquals(0,fragment.model.deletes)
        model.E.current=EditState(setOf("a"),c=true)
        drawFrame()
        assertFalse(button.performClick())
        advance()
        assertNull(trash())
        model.E.current=EditState(setOf("b"))
        drawFrame()
        advance()
        assertNotNull(trash())
        call(false)
        advance()
        assertNull(trash())
    }

    @Test @Config(qualifiers="xxhdpi") fun internationalGridAlignsAcrossResizeAndReturnsToNative() {
        international()
        val grid=historyGrid()
        Hooks.topNames[page.parent as View]="mine_scroll_view_pager"
        Hooks.topNames[checkNotNull(fragment.title).parent as View]="multi_tab_header_container"
        call(true)
        val position=IntArray(2)
        for (window in listOf(2247,2780)) {
            layoutHistory(-317,window)
            grid.getLocationInWindow(position)
            assertEquals(314,position[1])
            assertEquals(window,position[1]+grid.height)
            assertFalse(page.isNestedScrollingEnabled)
        }
        panel.visibility=View.GONE
        lifecycle("onInvisible")
        assertTrue(page.isNestedScrollingEnabled)
        panel.visibility=View.VISIBLE
        lifecycle("onVisible")
        layoutHistory(-317)
        assertFalse(page.isNestedScrollingEnabled)
        lifecycle("onDestroyView")
        assertTrue(page.isNestedScrollingEnabled)
        assertEquals(0,page.paddingTop)
        assertEquals(-1,height())
    }

    @Test @Config(qualifiers="xxhdpi") fun internationalViewHistoryUsesNativeSelectionAndOnlyOpensOriginalAction() {
        international()
        val grid=historyGrid()
        Hooks.topNames[page.parent as View]="mine_scroll_view_pager"
        val header=checkNotNull(fragment.title).parent as FrameLayout
        val count=android.widget.TextView(activity).apply { text="已选择 0 个" }
        Hooks.topNames[count]="tv_select_count"
        header.addView(count)
        val finish=View(activity)
        Hooks.topNames[finish]="tv_finish"
        header.addView(finish)
        val filter=View(activity)
        Hooks.topNames[filter]="top_action_container"
        page.addView(filter,FrameLayout.LayoutParams(-1,125))
        (grid.layoutParams as FrameLayout.LayoutParams).topMargin=125
        val nativeBar=FrameLayout(activity)
        frame.addView(nativeBar,FrameLayout.LayoutParams(-1,-1))
        val row=FrameLayout(activity)
        Hooks.topNames[row]="ll_bottom"
        nativeBar.addView(row)
        val delete=View(activity)
        Hooks.topNames[delete]="layout_delete"
        row.addView(delete)
        var prompts=0
        delete.setOnClickListener { prompts++ }
        delete.isEnabled=false
        val history=BookshelfHistoryMineTabFragment(page,header,nativeBar)
        fun event(name:String) {
            val method=module.hooks.keys.single { it.name==name && it.declaringClass.isInstance(history) }
            module.hooks.getValue(method).intercept(object:XposedInterface.Chain {
                override val thisObject:Any=history
                override val args:List<Any?> = emptyList()
                override fun proceed()=Unit
            })
        }
        event("ph")
        layoutHistory(-317)
        val xy=IntArray(2)
        grid.getLocationInWindow(xy)
        assertEquals(314,xy[1])
        assertEquals(2780,xy[1]+grid.height)
        assertNull(trash())
        count.text="已选择 12 个"
        delete.isEnabled=true
        layoutHistory(-317)
        advance()
        val button=checkNotNull(trash())
        assertEquals("删除已选的 12 条历史记录",button.contentDescription)
        assertEquals(0,prompts)
        button.performClick()
        assertEquals(1,prompts)
        assertNull(ConfirmDialogBuilder.shown)
        delete.isEnabled=false
        button.performClick()
        assertEquals(1,prompts)
        count.text="已选择 0 个"
        drawFrame()
        advance()
        assertNull(trash())
        count.text="已选择 1 个"
        delete.isEnabled=true
        drawFrame()
        advance()
        assertNotNull(trash())
        panel.visibility=View.GONE
        event("onInvisible")
        assertNull(trash())
        panel.visibility=View.VISIBLE
        event("onVisible")
        drawFrame()
        advance()
        val rebound=checkNotNull(trash())
        event("qh")
        rebound.performClick()
        assertEquals(1,prompts)
        advance()
        assertNull(trash())
        assertEquals(-1,height())
        assertEquals(0,page.paddingTop)
        assertTrue(page.isNestedScrollingEnabled)
    }

    @Test fun unsupportedHostDoesNotInstallAnyHistoryHook() {
        Hooks.gPkg="com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode=74333L
        val other=MainHook()
        HistoryEditLayout.install(other,emitter.javaClass.classLoader)
        assertTrue(other.hooks.isEmpty())
    }
    @Test fun historyDeleteUsesTheBottomBarAsItsSharedSurfaceOwner() {
        val glass = edit()
        select("one")
        val button = checkNotNull(trash()) as HistoryTrashView
        assertSame(button, org.robolectric.util.ReflectionHelpers.getField<Any?>(glass, "historyDock"))
        button.dispose()
        assertNull(org.robolectric.util.ReflectionHelpers.getField<Any?>(glass, "historyDock"))
    }

    @Test fun fissionShapeCompactsTheMotherWhileKeepingTheWholeGroupCentered() {
        val shape = HistoryDockShape(1f)
        val base = android.graphics.RectF(40f, 40f, 352f, 96f)
        shape.update(base, 26f, 0f)
        assertEquals(base, shape.panel)
        assertEquals(base.right - base.height() * 0.5f, shape.bud.centerX(), 0f)
        for (i in 1..40) {
            val p = i / 40f
            shape.update(base, 26f, p)
            assertEquals(base.height(), shape.panel.height(), 0f)
            assertEquals(base.centerY(), shape.panel.centerY(), 0f)
            assertEquals(base.centerX(), (shape.panel.left + maxOf(shape.panel.right, shape.bud.right)) * 0.5f, 0.001f)
            assertEquals(52f, shape.bud.width(), 0.001f)
            assertEquals(52f, shape.bud.height(), 0.001f)
        }
        assertEquals(304f, shape.panel.width(), 0.001f)
        assertEquals(0f, shape.neckHalf, 0f)
        assertEquals(22f, shape.bud.left - shape.panel.right, 0.001f)
        shape.update(base, 26f, 0f)
        assertEquals(base, shape.panel)
    }

    @Test fun retractingReusesTheSameSurfaceAndReversesWithoutAVisibleJump() {
        val glass = edit()
        select("one")
        val button = checkNotNull(trash()) as HistoryTrashView
        val motion = ReflectionHelpers.getField<LiquidSpringAnim>(button, "motion")
        motion.snapTo(0.5f)
        val before = button.x
        val shape = ReflectionHelpers.getField<HistoryDockShape>(button, "shape")
        val panelEdge = shape.panel.right
        val alpha = button.alpha
        button.present(0)
        assertFalse(button.isClickable)
        assertEquals(before, button.x, 0f)
        assertEquals(panelEdge, shape.panel.right, 0f)
        assertEquals(alpha, button.alpha, 0f)
        button.present(1)
        assertEquals(before, button.x, 0f)
        assertSame(button, ReflectionHelpers.getField<Any?>(glass, "historyDock"))
        assertSame(button, trash())
        motion.snapTo(1f)
        select()
        advance()
        assertNull(trash())
        assertNull(ReflectionHelpers.getField<Any?>(glass, "historyDock"))
    }

    @Test fun motherSurfaceIsDrawnOnceByTheDockAndNeverCapturedInItsBackdrop() {
        val glass = edit()
        select("one")
        val button = checkNotNull(trash())
        val fills = mutableListOf<android.graphics.RectF>()
        val bitmap = android.graphics.Bitmap.createBitmap(1080, 300, android.graphics.Bitmap.Config.ARGB_8888)
        val canvas = object: android.graphics.Canvas(bitmap) {
            override fun drawPath(path:android.graphics.Path, paint:android.graphics.Paint) {
                if (paint.style == android.graphics.Paint.Style.FILL) {
                    fills.add(android.graphics.RectF().also { path.computeBounds(it, true) })
                }
                super.drawPath(path, paint)
            }
        }
        glass.draw(canvas)
        assertTrue(fills.isEmpty())
        button.draw(canvas)
        assertTrue(fills.isNotEmpty())
        fills.clear()
        ReflectionHelpers.setField(glass, "capturing", true)
        try {
            glass.draw(canvas)
            button.draw(canvas)
            assertTrue(fills.isEmpty())
        } finally {
            ReflectionHelpers.setField(glass, "capturing", false)
            bitmap.recycle()
        }
    }

    @Test fun zeroMotionDisposesTheSharedSurfaceAndRestoresTheNormalBottomBar() {
        durationScale(0f)
        try {
            val glass = edit()
            select("one")
            val button = checkNotNull(trash())
            assertTrue(button.isClickable)
            assertSame(button, ReflectionHelpers.getField<Any?>(glass, "historyDock"))
            select()
            assertNull(trash())
            assertNull(ReflectionHelpers.getField<Any?>(glass, "historyDock"))
            select("two")
            assertNotNull(trash())
            LiquidGlassBar.restoreAll()
            assertNull(trash())
            assertNull(ReflectionHelpers.getField<Any?>(glass, "historyDock"))
        } finally { durationScale(1f) }
    }

    @Test fun sideOrbMotionCompactsTheMotherWithoutVerticalSqueezing() {
        val shape = HistoryDockShape(1f)
        val base = android.graphics.RectF(40f, 40f, 352f, 96f)
        shape.update(base, 26f, 0.5f)
        assertEquals(base.height(), shape.panel.height(), 0f)
        assertEquals(base.centerY(), shape.panel.centerY(), 0f)
        assertTrue(shape.panel.width() < base.width() - 3f)
        assertEquals(52f, shape.bud.width(), 0.001f)
        assertEquals(52f, shape.bud.height(), 0.001f)
    }

    @Test @Config(sdk=[34], qualifiers="xxhdpi", shadows=[HistorySamplingShadow::class])
    fun historyLensSamplesThePageAtTheMovedTabThroughoutSplitAndReturn() {
        val glass=edit()
        select("one")
        advance()
        val dock=checkNotNull(trash()) as HistoryTrashView
        val output=Bitmap.createBitmap(1264,600,Bitmap.Config.ARGB_8888)
        val canvas=object:Canvas(output) {
            var accelerated=false
            override fun isHardwareAccelerated()=accelerated
        }
        canvas.accelerated=true
        val image=Bitmap.createBitmap(632,300,Bitmap.Config.ARGB_8888)
        ReflectionHelpers.setField(glass,"snapshotBitmap",image)
        ReflectionHelpers.setField(glass,"snapshotOriginX",91f)
        ReflectionHelpers.setField(glass,"snapshotOriginY",67f)
        ReflectionHelpers.setField(glass,"captureScale",0.5f)
        val base=android.graphics.RectF()
        glass.historyPanelBounds(base)
        fun checkSampling(panel:android.graphics.RectF) {
            val combined=Shadow.extract<HistorySamplingShadow>(ReflectionHelpers.getField<RuntimeShader>(glass,"combined"))
            val page=combined.child("uPage")
            val blur=combined.child("uPanel").child("uLens").child("content").child("uSource")
            assertSame(page,blur.child("uSource"))
            for (f in listOf(0.08f,0.5f,0.83f,0.96f)) {
                val x=base.left+base.width()*f
                val y=base.top+base.height()*0.37f
                val sample=page.sample(x,y)
                assertEquals("x at fraction=$f panel=$panel",(91f+panel.left+panel.width()*f)*0.5f,sample.first,0.002f)
                assertEquals("y at fraction=$f panel=$panel",(67f+panel.top+panel.height()*0.37f)*0.5f,sample.second,0.002f)
            }
        }
        try {
            for (count in listOf(3,4)) {
                glass.setTabs(List(count) { LiquidGlassTab(null,"Tab $it", null) },count-1)
                for (progress in listOf(0f,0.3f,0.75f,1f,0.55f,0.9f,0f)) {
                    dock.shape.update(base,dock.side*0.5f,progress)
                    if (progress==0.55f) dock.shape.translate(13f)
                    glass.drawHistorySurface(canvas,dock.shape)
                    glass.drawHistoryForeground(canvas,dock.shape)
                    checkSampling(dock.shape.panel)
                }
            }
            dock.dispose()
            glass.draw(canvas)
            checkSampling(base)
        } finally {
            ReflectionHelpers.setField(glass,"snapshotBitmap", null)
            image.recycle()
            output.recycle()
        }
    }

    @Test fun compactTabTouchMapsBackToTheSameNativeTabAndRejectsTheNeck() {
        val glass = edit()
        select("one")
        advance()
        val button = checkNotNull(trash()) as HistoryTrashView
        val panel = button.shape.panel
        val t = android.os.SystemClock.uptimeMillis()
        val selected = mutableListOf<Int>()
        glass.setTabs(listOf(LiquidGlassTab(null, "首页", null), LiquidGlassTab(null, "剧场", null),
            LiquidGlassTab(null, "商城", null), LiquidGlassTab(null, "我的", null)), 0)
        val setter = glass.javaClass.methods.single { it.name == "setOnTabSelected" }
        val callback = java.lang.reflect.Proxy.newProxyInstance(glass.javaClass.classLoader,
            arrayOf(setter.parameterTypes.single())) { _, method, args ->
            when (method.name) {
                "invoke", "a" -> { selected.add(args!!.single() as Int); Unit }
                "toString" -> "HistoryTabSelectionRecorder"
                "hashCode" -> System.identityHashCode(selected)
                "equals" -> false
                else -> null
            }
        }
        setter.invoke(glass, callback)
        val padding = 4f * activity.resources.displayMetrics.density * panel.width() /
            (glass.width - glass.layoutOverflowPx * 2)
        val hitX = panel.left + padding + (panel.width() - padding * 2f) * 0.625f
        fun send(action: Int, x: Float, y: Float): Boolean {
            val event = android.view.MotionEvent.obtain(t, t + action, action, x, y, 0)
            return try { glass.onTouchEvent(event) } finally { event.recycle() }
        }
        assertTrue(send(android.view.MotionEvent.ACTION_DOWN, hitX, panel.centerY()))
        assertTrue(send(android.view.MotionEvent.ACTION_UP, hitX, panel.centerY()))
        assertFalse(send(android.view.MotionEvent.ACTION_DOWN, panel.right + 9f * activity.resources.displayMetrics.density,
            panel.centerY()))
        assertEquals(listOf(2), selected)
        assertEquals(2, glass.currentIndex)
        assertNull(ConfirmDialogBuilder.shown)
    }

    @Test fun compactMotherKeepsMinimumNavigationWidthOnNarrowScreens() {
        val shape = HistoryDockShape(1f)
        for (width in listOf(180f, 216f, 280f, 312f)) {
            val base = android.graphics.RectF(40f, 40f, 40f + width, 96f)
            shape.update(base, 26f, 1f)
            assertTrue(shape.panel.width() >= minOf(width, 200f))
            assertTrue(shape.panel.width() <= width)
        }
    }

    @Test fun compactContourCacheDoesNotAccumulateWindowClampingShift() {
        val shape = HistoryDockShape(1f)
        val base = android.graphics.RectF(40f, 40f, 352f, 96f)
        shape.update(base, 26f, 0.5f)
        val left = shape.panel.left
        repeat(10) {
            shape.translate(7f)
            shape.update(base, 26f, 0.5f)
            assertEquals(left, shape.panel.left, 0.001f)
        }
        shape.update(base, 26f, 1f)
        assertEquals(304f, shape.panel.width(), 0.001f)
    }

    @Test fun selectedHistoryLeavesRoomForAllFourTabsAndMovesTrashFurtherRight() {
        val shape = HistoryDockShape(1f)
        val base = android.graphics.RectF(40f, 40f, 352f, 96f)
        shape.update(base, 26f, 1f)
        assertEquals(304f, shape.panel.width(), 0.001f)
        assertEquals(22f, shape.bud.left - shape.panel.right, 0.001f)
        assertTrue((shape.panel.width() - 8f) / 4f >= 60f)
        assertTrue(shape.bud.centerX() > 323f + 20f)
        assertEquals(52f, shape.bud.width(), 0.001f)
        assertEquals(56f, shape.panel.height(), 0.001f)
    }

    @Test fun historySpacingRemainsInsideWindowAcrossPhoneWidthsAndMotionFrames() {
        for (width in listOf(280, 320, 360, 400, 420, 480, 600)) {
            screenWidth = width
            val glass = edit()
            select("one")
            val button = checkNotNull(trash()) as HistoryTrashView
            val motion = ReflectionHelpers.getField<LiquidSpringAnim>(button, "motion")
            for (i in 0..20) {
                motion.snapTo(i / 20f)
                val bounds = button.shape
                assertTrue("width=$width frame=$i left", glass.x + bounds.panel.left >= 7f)
                assertTrue("width=$width frame=$i right", glass.x + maxOf(bounds.panel.right, bounds.bud.right) <= width - 7f)
            }
            assertTrue(button.shape.panel.width() >= minOf(
                glass.width - glass.layoutOverflowPx * 2f, 200f))
            assertEquals(22f, button.shape.bud.left - button.shape.panel.right, 0.01f)
            select()
            advance()
            assertNull(trash())
            LiquidGlassBar.restoreAll()
        }
    }

}

@Implements(className="android.graphics.RuntimeShader",minSdk=33,callThroughByDefault=false)
class HistorySamplingShadow {
    private val children=mutableMapOf<String,Shader>()
    private val values=mutableMapOf<String,Pair<Float,Float>>()

    @Implementation fun __constructor__(source:String) = Unit
    @Implementation fun setInputShader(name:String,shader:Shader) { children[name]=shader }
    @Implementation fun setFloatUniform(name:String,x:Float) { values[name]=x to x }
    @Implementation fun setFloatUniform(name:String,x:Float,y:Float) { values[name]=x to y }
    @Implementation fun setFloatUniform(name:String,x:Float,y:Float,z:Float,w:Float) = Unit

    fun child(name:String):HistorySamplingShadow=Shadow.extract(children.getValue(name))

    fun sample(x:Float,y:Float):Pair<Float,Float> {
        val (ox,oy)=values.getValue("uOrigin")
        val (sx,sy)=values.getValue("uScale")
        if ("uContent" in children) return (x+ox)*sx to (y+oy)*sy
        val (px,py)=values.getValue("uPivot")
        return child("uSource").sample(ox+(x-px)*sx,oy+(y-py)*sy)
    }
}
