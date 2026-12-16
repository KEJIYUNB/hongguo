package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.dragon.read.component.biz.impl.bookshelf.minetab.BookshelfHistoryMineTabKMPFragment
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

    @Before fun setup() {
        HistoryEditLayout.stop()
        activity=Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.actionBar?.hide()
        Hooks.gPkg="com.phoenix.read"
        Hooks.gTargetVersionCode=74964L
        Hooks.gMasterOn=true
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
        Hooks.gCurrentActivity=null
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1,TimeUnit.SECONDS)
        activity.finish()
    }

    private fun geometry(top:Int=120,panelHeight:Int=2247,frameTop:Int=2632) {
        val decor=activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(1264,View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2780,View.MeasureSpec.EXACTLY))
        decor.layout(0,0,1264,2780)
        var ancestor=content.parent as? View
        while(ancestor!==decor) {
            val current=ancestor?:break
            current.layout(0,0,1264,2780)
            ancestor=current.parent as? View
        }
        content.layout(0,0,1264,2780)
        panel.layout(0,top,1264,top+panelHeight)
        page.layout(0,0,1264,panelHeight)
        frame.layout(0,frameTop,1264,2780)
        bar.layout(0,0,1264,148)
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
        assertTrue(module.hooks.keys.all { it.name in setOf("emit","onDestroyView","onInvisible","onDetach") })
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

    @Test fun unsupportedHostDoesNotInstallAnyHistoryHook() {
        Hooks.gPkg="com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode=74333L
        val other=MainHook()
        HistoryEditLayout.install(other,emitter.javaClass.classLoader)
        assertTrue(other.hooks.isEmpty())
    }
}
