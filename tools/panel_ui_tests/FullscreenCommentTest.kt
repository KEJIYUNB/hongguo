package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.SystemClock
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Switch
import com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData
import com.dragon.read.component.shortvideo.impl.fullscreen.ShortSeriesLandActivity
import com.dragon.read.component.shortvideo.impl.fullscreen.s1 as i
import io.github.libxposed.api.XposedInterface
import java.time.Duration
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
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class FullscreenCommentTest {
    private lateinit var controller: org.robolectric.android.controller.ActivityController<ShortSeriesLandActivity>
    private lateinit var activity: ShortSeriesLandActivity
    private lateinit var module: MainHook
    private lateinit var page: FrameLayout
    private lateinit var holder: i
    private lateinit var nativeButton: j65.e
    private lateinit var pager: androidx.recyclerview.widget.RecyclerView

    @Before fun setup() {
        controller = Robolectric.buildActivity(ShortSeriesLandActivity::class.java).setup().visible()
        activity = controller.get()
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 75232L
        com.dragon.read.component.shortvideo.impl.fullscreen.u0.state.a = false
        Hooks.gMasterOn = true
        Hooks.gDoubleTapCommentOn = true
        Hooks.gDoubleTapFullscreenOn = true
        Hooks.gRightControlGesture = false
        Hooks.knownRight.clear()
        Hooks.gCommentDialogShowing = false
        Hooks.gCurrentActivity = activity
        Hooks.gCommentDialogClosedAt = 0L
        Hooks.gCommentOpenInFlight.set(false)
        pager = androidx.recyclerview.widget.RecyclerView(activity)
        page = FrameLayout(activity)
        pager.addView(page, FrameLayout.LayoutParams(-1, -1))
        activity.setContentView(pager)
        activity.window.decorView.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY))
        activity.window.decorView.layout(0, 0, 1000, 600)
        pager.layout(0, 0, 1000, 600)
        page.layout(0, 0, 1000, 600)
        controller.windowFocusChanged(true)
        com.dragon.read.widget.dialog.h.reset()
        holder = i(page)
        holder.renderer.layout(0, 0, 1000, 600)
        holder.k = SaasVideoData("series", "current", "")
        (holder.i as pv4.a).g = object : o05.d { override fun getVideoData() = holder.k }
        nativeButton = j65.e(activity, (holder.i as pv4.a).a, holder, (holder.i as pv4.a).g)
        page.addView(nativeButton, FrameLayout.LayoutParams(60, 60))
        nativeButton.layout(0, 0, 60, 60)
        nativeButton.d.layout(0, 0, 60, 60)
        helper().curRightView = nativeButton
        module = MainHook()
        helper().nativeDispatcher = { method, owner, args, original ->
            val hook = module.hooks[method]
            if (hook == null) original() else hook.intercept(object : XposedInterface.Chain {
                override val thisObject = owner
                override val args = args
                override fun proceed(): Any? = original()
            })
        }
        FullscreenComment.install(module, i::class.java.classLoader)
        callback("onBind", holder, listOf(Any(), 0))
    }

    @After fun teardown() {
        callback("release", holder)
        runCatching { helper().commentDialog?.dismiss() }
        org.robolectric.shadows.ShadowDialog.getLatestDialog()?.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        Hooks.gDoubleTapCommentOn = false
        Hooks.gDoubleTapFullscreenOn = false
        Hooks.gRightControlGesture = false
        Hooks.gCommentDialogShowing = false
        Hooks.gCurrentActivity = null
        activity.finish()
    }

    private fun callback(name: String, owner: Any, args: List<Any?> = emptyList()) {
        val method = module.hooks.keys.single { it.name == name }
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = owner
            override val args = args
            override fun proceed(): Any? = null
        })
    }

    private fun helper(): com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper =
        (holder.i as pv4.a).a.helper as com.dragon.read.component.shortvideo.impl.rightview.comment.CommentDialogHelper

    @Test fun oldBroadcastOnlyRouteReturnsNormallyButDoesNotShowComments() {
        holder.G(android.os.Bundle(), "show_comment_dialog")
        assertEquals("show_comment_dialog", holder.event)
        assertNull(helper().commentDialog)
        assertEquals(0, helper().calls)
        assertTrue(FullscreenComment.open())
        assertTrue(helper().commentDialog?.isShowing == true)
        assertEquals(1, helper().calls)
    }

    @Test fun nativeDisabledCommentDoesNotPretendDialogIsVisible() {
        helper().disabled = true
        assertTrue(FullscreenComment.open())
        assertEquals(1, helper().calls)
        assertNull(helper().commentDialog)
        assertFalse(Hooks.gCommentDialogShowing)
    }

    @Test fun oldWindowHelperOrMissingServiceCannotOpenCurrentVideo() {
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        helper().activity = other
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
        other.finish()
        (holder.i as pv4.a).a.helper = null
        assertFalse(FullscreenComment.open())
    }

    @Test fun nativeCurrentHolderDispatchesOnceWithoutPortraitFallback() {
        assertEquals(5, module.hooks.size)
        val rect = android.graphics.Rect()
        assertTrue("attached", page.isAttachedToWindow)
        assertTrue("shown", page.isShown)
        assertTrue("focus", activity.hasWindowFocus())
        assertTrue("size ${page.width}x${page.height}", page.width > 0 && page.height > 0)
        assertSame("root", activity.window.decorView, page.rootView)
        assertTrue("rect", page.getGlobalVisibleRect(rect))
        assertNotNull("identity", CommentTargetPolicy.boundIdentity(holder))
        assertNotNull("target rect=$rect", FullscreenComment.snapshot())
        assertTrue(FullscreenComment.open())
        assertEquals(1, holder.calls)
        assertEquals("", holder.event)
        assertTrue(Hooks.gCommentDialogShowing)
        assertTrue(helper().commentDialog?.isShowing == true)
        assertTrue(helper().landscape)
        assertSame(holder.k, helper().lastData)
        assertFalse(FullscreenComment.open())
        assertEquals(1, holder.calls)
    }

    @Test fun extensionRequiresAllThreeSwitchesAndLeavesPortraitIndependent() {
        for (master in listOf(false, true)) for (parent in listOf(false, true)) for (child in listOf(false, true)) {
            Hooks.gMasterOn = master
            Hooks.gDoubleTapCommentOn = parent
            Hooks.gDoubleTapFullscreenOn = child
            assertEquals(master && parent && child, Hooks.doubleTapCommentEnabledForCurrentPage())
            if (!master || !parent || !child) assertFalse(FullscreenComment.open())
        }
        Hooks.gCurrentActivity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gMasterOn = true
        Hooks.gDoubleTapCommentOn = true
        Hooks.gDoubleTapFullscreenOn = false
        assertTrue(Hooks.doubleTapCommentEnabledForCurrentPage())
        assertFalse(FullscreenComment.open())
        Hooks.gCurrentActivity?.finish()
    }

    @Test fun staleProviderAndMissingRegistryAreRejected() {
        (holder.i as pv4.a).g = object : o05.d { override fun getVideoData() = SaasVideoData("series", "old", "") }
        assertFalse(FullscreenComment.open())
        holder.i = null
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
    }

    @Test fun videoRebindInvalidatesFirstTapSnapshotEvenSameHolder() {
        val target = FullscreenComment.snapshot()
        assertTrue(FullscreenComment.isCurrent(target))
        holder.k.vid = "rebound"
        assertFalse(FullscreenComment.isCurrent(target))
        val current = FullscreenComment.snapshot()
        assertEquals("rebound", current?.identity?.vid)
    }

    @Test fun scrollingHiddenPageAndUnfocusedActivityDoNotOpen() {
        pager.state = 1
        assertNull(FullscreenComment.snapshot())
        assertFalse(FullscreenComment.open())
        pager.state = 0
        page.visibility = View.GONE
        assertNull(FullscreenComment.snapshot())
        page.visibility = View.VISIBLE
        controller.windowFocusChanged(false)
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
    }

    @Test fun multipleEquallyVisiblePagesAndReleasedHolderAreRejected() {
        val secondPage = FrameLayout(activity)
        pager.addView(secondPage, FrameLayout.LayoutParams(-1, -1))
        secondPage.layout(page.left, page.top, page.right, page.bottom)
        val second = i(secondPage)
        second.k = SaasVideoData("series", "next", "")
        callback("onBind", second, listOf(Any(), 1))
        assertNull(FullscreenComment.snapshot())
        callback("release", second)
        assertNotNull(FullscreenComment.snapshot())
        callback("release", holder)
        assertNull(FullscreenComment.snapshot())
        callback("onAppear", holder)
        assertNotNull(FullscreenComment.snapshot())
    }

    @Test fun rightControlsAndExistingCommentDialogKeepNativeBehavior() {
        Hooks.gRightControlGesture = true
        assertFalse(FullscreenComment.open())
        Hooks.gRightControlGesture = false
        Hooks.gCommentDialogShowing = true
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
    }

    @Test fun nativeRequestFailureDoesNotStickInFlightOrOpenOtherPage() {
        holder.fail = true
        try { assertFalse(FullscreenComment.open()) } catch (error: AssertionError) {
            assertTrue(error.message.orEmpty().contains("全屏当前视频评论请求失败"))
        }
        assertFalse(Hooks.gCommentOpenInFlight.get())
        assertEquals(1, holder.calls)
    }

    private fun touch(module: MainHook, action: Int, down: Long, time: Long, x: Float = Float.NaN, original: (() -> Unit)? = null) {
        val rect = android.graphics.Rect()
        page.getGlobalVisibleRect(rect)
        val event = android.view.MotionEvent.obtain(down, time, action,
            if (x.isNaN()) rect.centerX().toFloat() else x, rect.centerY().toFloat(), 0)
        val dispatch = module.hooks.keys.single { it.name == "dispatchTouchEvent" }
        module.hooks.getValue(dispatch).intercept(object : XposedInterface.Chain {
            override val thisObject = activity
            override val args = listOf(event)
            override fun proceed(): Any? { original?.invoke(); return true }
        })
        event.recycle()
    }

    @Test fun swipeHitTestsOnlyOnceAndForwardsEveryEvent() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        Hooks.touchChecks = 0
        var delivered = 0
        touch(gesture, 0, now, now, 200f) { delivered++ }
        repeat(32) { touch(gesture, 2, now, now + it + 1, 450f) { delivered++ } }
        touch(gesture, 1, now, now + 40, 450f) { delivered++ }
        assertEquals(34, delivered)
        assertEquals(1, Hooks.touchChecks)
        assertEquals(0, holder.calls)
    }

    @Test fun actualGlobalGestureOpensFullscreenOnlyWhenExtensionEnabled() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        Hooks.gDoubleTapFullscreenOn = false
        touch(gesture, 0, now, now)
        touch(gesture, 1, now, now + 20)
        touch(gesture, 0, now + 100, now + 100)
        touch(gesture, 1, now + 100, now + 120)
        assertEquals(0, holder.calls)
        Hooks.gDoubleTapFullscreenOn = true
        touch(gesture, 0, now + 1000, now + 1000)
        touch(gesture, 1, now + 1000, now + 1020)
        touch(gesture, 0, now + 1100, now + 1100)
        touch(gesture, 1, now + 1100, now + 1120)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, holder.calls)
    }

    @Test fun actualGlobalGestureRejectsRebindSwipeAndLongPress() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        touch(gesture, 0, now, now)
        touch(gesture, 1, now, now + 20)
        holder.k.vid = "changed-between-taps"
        touch(gesture, 0, now + 100, now + 100)
        touch(gesture, 1, now + 100, now + 120)
        assertEquals(0, holder.calls)
        touch(gesture, 0, now + 1000, now + 1000)
        touch(gesture, 2, now + 1000, now + 1010, 800f)
        touch(gesture, 1, now + 1000, now + 1020, 800f)
        touch(gesture, 0, now + 1100, now + 1100, 800f)
        touch(gesture, 1, now + 1100, now + 1800, 800f)
        assertEquals(0, holder.calls)
    }

    @Test fun screenLockAndNativeBlockingLayerPreserveOriginalGesture() {
        com.dragon.read.component.shortvideo.impl.fullscreen.u0.state.a = true
        assertTrue(FullscreenComment.nativeGestureBlocked())
        assertNull(FullscreenComment.snapshot())
        assertFalse(FullscreenComment.open())
        com.dragon.read.component.shortvideo.impl.fullscreen.u0.state.a = false
        holder.blocked = true
        assertTrue(FullscreenComment.nativeGestureBlocked())
        assertNull(FullscreenComment.snapshot())
        holder.blocked = false
        assertFalse(FullscreenComment.nativeGestureBlocked())
        assertNotNull(FullscreenComment.snapshot())
    }

    @Test fun fullscreenRequestRejectsDetachedOldWindowAndChangedRegistry() {
        val snapshot = FullscreenComment.snapshot()
        assertNotNull(snapshot)
        pager.removeView(page)
        assertFalse(FullscreenComment.isCurrent(snapshot))
        assertFalse(FullscreenComment.open())
        pager.addView(page, FrameLayout.LayoutParams(-1, -1))
        page.layout(0, 0, 1000, 600)
        holder.i = object : fy4.a {}
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
    }

    @Test fun actualGlobalGestureDoesNotOpenFromControlsMultitouchOrLockedScreen() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        val button = View(activity)
        page.addView(button, FrameLayout.LayoutParams(-1, -1))
        button.layout(0, 0, 1000, 600)
        Hooks.knownRight.add(page)
        touch(gesture, 0, now, now)
        touch(gesture, 1, now, now + 20)
        touch(gesture, 0, now + 100, now + 100)
        touch(gesture, 1, now + 100, now + 120)
        assertEquals(0, holder.calls)
        Hooks.knownRight.clear()
        touch(gesture, 0, now + 1000, now + 1000)
        touch(gesture, 5, now + 1000, now + 1010)
        touch(gesture, 1, now + 1000, now + 1020)
        touch(gesture, 0, now + 1100, now + 1100)
        touch(gesture, 1, now + 1100, now + 1120)
        assertEquals(0, holder.calls)
        com.dragon.read.component.shortvideo.impl.fullscreen.u0.state.a = true
        touch(gesture, 0, now + 2000, now + 2000)
        touch(gesture, 1, now + 2000, now + 2020)
        touch(gesture, 0, now + 2100, now + 2100)
        touch(gesture, 1, now + 2100, now + 2120)
        assertEquals(0, holder.calls)
    }

    @Test fun helperBoundToAnotherBusinessContextIsRejected() {
        helper().bizContext = kv4.b(activity)
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
    }

    @Test fun requestUsesLatestProviderAndRendersNewVideoAfterRebind() {
        val initial = FullscreenComment.snapshot()
        holder.k = SaasVideoData("series", "new-episode", "")
        assertFalse(FullscreenComment.isCurrent(initial))
        assertTrue(FullscreenComment.open())
        assertSame(holder.k, helper().lastData)
        assertEquals("new-episode", helper().lastData?.vid)
        assertTrue(helper().commentDialog?.isShowing == true)
    }

    @Test fun unrelatedHelperImplementationCannotUseConcreteNativeFields() {
        (holder.i as pv4.a).a.helper = object : com.dragon.read.component.shortvideo.impl.rightview.comment.ICommentDialogHelperApi {
            override fun isCommentDialogShowing() = false
        }
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
    }

    @Test fun nativeClickShrinksVideoAndDismissRestoresThroughNativeCallbacks() {
        assertEquals(1f, holder.renderer.scaleX, 0f)
        assertTrue(FullscreenComment.open())
        assertEquals(1, nativeButton.nativeClicks)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, nativeButton.showCallbacks)
        assertTrue(nativeButton.scaleNotified)
        assertEquals(0.6f, holder.renderer.scaleX, 0f)
        helper().commentDialog!!.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, nativeButton.dismissCallbacks)
        assertEquals(1f, holder.renderer.scaleX, 0f)
    }

    @Test fun oldLowLevelRequestShowsDialogButMissesNativeResizeLifecycle() {
        helper().show(holder.k, true)
        assertTrue(helper().commentDialog!!.isShowing)
        assertEquals(1f, holder.renderer.scaleX, 0f)
        assertEquals(0, nativeButton.showCallbacks)
        helper().commentDialog!!.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(FullscreenComment.open())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0.6f, holder.renderer.scaleX, 0f)
        assertEquals(1, nativeButton.showCallbacks)
    }

    @Test fun hiddenCommentButtonStillUsesItsNativeEntryWithoutChangingVisibility() {
        nativeButton.visibility = View.GONE
        nativeButton.d.visibility = View.GONE
        assertTrue(FullscreenComment.open())
        assertEquals(1, nativeButton.nativeClicks)
        assertEquals(View.GONE, nativeButton.visibility)
        assertEquals(View.GONE, nativeButton.d.visibility)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0.6f, holder.renderer.scaleX, 0f)
    }

    @Test fun missingSelectedNativeButtonIsRejectedAndUnselectedDuplicatesAreIgnored() {
        page.removeView(nativeButton)
        assertFalse(FullscreenComment.open())
        page.addView(nativeButton)
        val other = j65.e(activity, (holder.i as pv4.a).a, holder, (holder.i as pv4.a).g)
        page.addView(other)
        assertTrue(FullscreenComment.open())
        assertEquals(1, holder.calls)
        assertEquals(1, nativeButton.nativeClicks)
        assertEquals(0, other.nativeClicks)
    }

    @Test fun staleNativeButtonOwnerProviderOrDisabledButtonCannotOpenComments() {
        nativeButton.e = object:o05.d {override fun getVideoData()=holder.k}
        assertFalse(FullscreenComment.open())
        nativeButton.e = (holder.i as pv4.a).g
        nativeButton.d.isEnabled = false
        assertFalse(FullscreenComment.open())
        assertEquals(0, holder.calls)
    }

    @Test fun nativeResizeKeepsVideoAspectRatioAndLeavesCommentPageFullSize() {
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val width = page.width
        val height = page.height
        assertTrue(FullscreenComment.open())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val renderer = holder.renderer
        assertEquals(renderer.scaleX, renderer.scaleY, 0f)
        assertEquals(-width * 0.2f, renderer.translationX, 0.01f)
        assertEquals(1f, page.scaleX, 0f)
        assertEquals(1f, page.scaleY, 0f)
        assertEquals(width, page.width)
        assertEquals(height, page.height)
        assertEquals(1f, nativeButton.scaleX, 0f)
        assertEquals(0.6f, renderer.scaleX, 0.0001f)
        assertEquals(listOf("prepare", "show", "progress"), holder.resizeEvents)
    }

    @Test fun disabledNativeCommentsDoNotLeaveVideoShrunk() {
        helper().disabled = true
        assertTrue(FullscreenComment.open())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1f, holder.renderer.scaleX, 0f)
        assertEquals(1f, holder.renderer.scaleY, 0f)
        assertEquals(0f, holder.renderer.translationX, 0f)
        assertTrue(holder.resizeEvents.isEmpty())
        assertNull(helper().commentDialog)
    }

    @Test fun repeatedOpenAndCloseRestoresBothAxesAndNativeTranslation() {
        repeat(3) {
            assertTrue(FullscreenComment.open())
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertEquals(0.6f, holder.renderer.scaleX, 0.0001f)
            assertEquals(0.6f, holder.renderer.scaleY, 0.0001f)
            helper().commentDialog!!.dismiss()
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            Hooks.gCommentDialogShowing = false
            Hooks.gCommentDialogClosedAt = SystemClock.uptimeMillis()
            assertEquals(1f, holder.renderer.scaleX, 0f)
            assertEquals(1f, holder.renderer.scaleY, 0f)
            assertEquals(0f, holder.renderer.translationX, 0f)
            assertEquals(1f, page.scaleX, 0f)
            assertEquals(1f, nativeButton.scaleX, 0f)
        }
        assertEquals(3, nativeButton.nativeClicks)
        assertEquals(3, nativeButton.dismissCallbacks)
        assertEquals("dismiss", holder.resizeEvents.last())
    }

    private fun selectModern(): com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView {
        val controls = FrameLayout(activity)
        page.addView(controls, FrameLayout.LayoutParams(120, 80))
        controls.layout(0, 0, 120, 80)
        val active = com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView(
            controls, holder, (holder.i as pv4.a).a, (holder.i as pv4.a).g, holder.k)
        val button = (active.n as com.dragon.read.component.shortvideo.impl.rightview.ShortSeriesRightView.CommentHandle).view
        controls.addView(button, FrameLayout.LayoutParams(60, 60))
        button.layout(0, 0, 60, 60)
        button.action = { j65.e.b(nativeButton, nativeButton.d) }
        helper().curRightView = active
        return active
    }

    @Test fun selectedModernControlIsUsedInsteadOfAttachedLegacyCommentWithEmptyData() {
        val active = selectModern()
        assertTrue(FullscreenComment.open())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertSame(active, helper().curRightView)
        assertEquals(listOf("native-comment-1", "native-comment-2"), helper().listedComments)
        assertEquals(0, helper().viewModel!!.editorCalls)
        assertEquals(1, helper().calls)
        assertEquals(0.6f, holder.renderer.scaleX, 0.0001f)
    }

    @Test fun unselectedLegacyPresenceCannotSubstituteForMissingNativeSelection() {
        helper().curRightView = null
        assertFalse(FullscreenComment.open())
        assertEquals(0, nativeButton.nativeClicks)
        assertEquals(0, helper().calls)
    }

    @Test fun selectedModernOwnerProviderAndVideoMustMatchCurrentPage() {
        val active = selectModern()
        active.r = SaasVideoData("series", "stale-control", "")
        assertFalse(FullscreenComment.open())
        active.r = holder.k
        active.w = object : o05.d { override fun getVideoData() = holder.k }
        assertFalse(FullscreenComment.open())
        active.w = (holder.i as pv4.a).g
        active.f = kv4.b(activity)
        assertFalse(FullscreenComment.open())
        assertEquals(0, helper().calls)
    }

    @Test fun moduleEmptyListDoesNotAutoEditButManualCommentInputRemainsAvailable() {
        assertTrue(FullscreenComment.open())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertTrue(helper().listedComments.isEmpty())
        val viewModel = helper().viewModel!!
        assertEquals(0, viewModel.editorCalls)
        assertTrue(viewModel.O2())
        assertEquals(1, viewModel.editorCalls)
    }

    @Test fun unrelatedViewModelWithSameVideoCannotInheritModuleBrowseOnlyScope() {
        assertTrue(FullscreenComment.open())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        val unrelated = com.dragon.community.kmp_video_comment.VideoCommentListViewModel(
            uv2.c(holder.k.seriesId, holder.k.vid), helper().nativeDispatcher)
        unrelated.autoEmpty()
        assertEquals(1, unrelated.editorCalls)
        assertEquals(0, helper().viewModel!!.editorCalls)
    }

    @Test fun actualNativeClickAfterModuleRequestKeepsOriginalAutoEditorBehavior() {
        assertTrue(FullscreenComment.open())
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, helper().viewModel!!.editorCalls)
        helper().commentDialog!!.dismiss()
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        Hooks.gCommentDialogShowing = false
        j65.e.b(nativeButton, nativeButton.d)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, helper().viewModel!!.editorCalls)
    }

    @Test fun extensionToggleDoesNotAlterOriginalSelectedControlListData() {
        val active = selectModern()
        for (enabled in listOf(false, true)) {
            Hooks.gDoubleTapFullscreenOn = enabled
            j65.e.b(nativeButton, nativeButton.d)
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
            assertSame(active, helper().curRightView)
            assertEquals(listOf("native-comment-1", "native-comment-2"), helper().listedComments)
            assertEquals(0, helper().viewModel!!.editorCalls)
            helper().commentDialog!!.dismiss()
            Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
            Hooks.gCommentDialogShowing = false
        }
    }

    @Test fun doubleTapWaitsForSecondUpAndDoesNotLeakTheGestureAfterFocusChanges() {
        selectModern()
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        touch(gesture, 0, now, now)
        touch(gesture, 1, now, now + 20)
        touch(gesture, 0, now + 100, now + 100)
        assertNull(helper().commentDialog)
        assertEquals(0, holder.calls)
        var leakedUp = false
        touch(gesture, 1, now + 100, now + 120, original = { leakedUp = true })
        assertFalse(leakedUp)
        assertNull(helper().commentDialog)
        nativeButton.onNativeOpen = { controller.windowFocusChanged(false) }
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(1, holder.calls)
        assertEquals(listOf("native-comment-1", "native-comment-2"), helper().listedComments)
        assertEquals(0, helper().viewModel!!.editorCalls)
    }

    @Test fun queuedDoubleTapRejectsRebindOrClosingExtensionBeforeExecution() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        touch(gesture, 0, now, now)
        touch(gesture, 1, now, now + 20)
        touch(gesture, 0, now + 100, now + 100)
        touch(gesture, 1, now + 100, now + 120)
        holder.k.vid = "changed-after-up"
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, holder.calls)
        touch(gesture, 0, now + 1000, now + 1000)
        touch(gesture, 1, now + 1000, now + 1020)
        touch(gesture, 0, now + 1100, now + 1100)
        touch(gesture, 1, now + 1100, now + 1120)
        Hooks.gDoubleTapFullscreenOn = false
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, holder.calls)
    }

    @Test fun delayedSecondReleaseIsNotTreatedAsAValidDoubleTap() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        touch(gesture, 0, now, now)
        touch(gesture, 1, now, now + 20)
        touch(gesture, 0, now + 100, now + 100)
        touch(gesture, 1, now + 100, now + 1500)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, holder.calls)
        assertNull(helper().commentDialog)
    }

    @Test fun secondTapCancelDoesNotOpenCommentDialog() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        touch(gesture, 0, now, now)
        touch(gesture, 1, now, now + 20)
        touch(gesture, 0, now + 100, now + 100)
        touch(gesture, 3, now + 100, now + 120)
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(0, holder.calls)
        assertNull(helper().commentDialog)
    }

    @Test fun unavailableFullscreenInstallerDoesNotInterceptNativeControlsOrTaps() {
        val rejecting = object : ClassLoader(i::class.java.classLoader) {
            override fun loadClass(name: String, resolve: Boolean): Class<*> {
                if (name == "com.dragon.community.kmp_video_comment.VideoCommentListViewModel")
                    throw ClassNotFoundException("missing optional comment view model")
                return super.loadClass(name, resolve)
            }
        }
        val failed = MainHook()
        try { FullscreenComment.install(failed, rejecting) } catch (_: AssertionError) {}
        assertFalse(FullscreenComment.available())
        assertFalse(Hooks.doubleTapCommentEnabledForCurrentPage())
        assertFalse(FullscreenComment.nativeGestureBlocked())
        assertNull(FullscreenComment.snapshot())
        assertTrue(failed.hooks.isEmpty())
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
        var delivered = 0
        touch(gesture, 0, now, now, original = { delivered++ })
        touch(gesture, 1, now, now + 20, original = { delivered++ })
        touch(gesture, 0, now + 100, now + 100, original = { delivered++ })
        touch(gesture, 1, now + 100, now + 120, original = { delivered++ })
        Shadows.shadowOf(android.os.Looper.getMainLooper()).idle()
        assertEquals(4, delivered)
        assertEquals(0, nativeButton.nativeClicks)
        FullscreenComment.install(module, i::class.java.classLoader)
        assertTrue(FullscreenComment.available())
    }

    @Test fun extensionPanelPersistsChildSettingWithoutChangingParent() {
        Hooks.gPrefs = activity.getSharedPreferences("fullscreen-comment", 0).apply { edit().clear().commit() }
        Hooks.gDoubleTapFullscreenOn = false
        DoubleTapCommentEditor.show(activity, Hooks.panelPalette(activity))
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        fun walk(view: View): List<View> = listOf(view) + if (view is ViewGroup)
            (0 until view.childCount).flatMap { walk(view.getChildAt(it)) } else emptyList()
        val toggle = walk(dialog.window!!.decorView).filterIsInstance<Switch>().single()
        assertFalse(toggle.isChecked)
        toggle.isChecked = true
        assertTrue(Hooks.gDoubleTapFullscreenOn)
        assertTrue(Hooks.gPrefs!!.getBoolean(Hooks.DOUBLE_TAP_FULLSCREEN_PREF, false))
        assertTrue(Hooks.gDoubleTapCommentOn)
    }

    @Test fun rapidEditorTapsBypassCommentRecognitionButStillReachEditor() {
        val gesture = MainHook()
        installTestGesture(gesture, i::class.java.classLoader)
        PlayerLayoutEditor.open(activity)
        try {
            assertTrue(PlayerLayoutEditor.isOpen)
            val now = SystemClock.uptimeMillis().coerceAtLeast(1000L)
            var delivered = 0
            repeat(15) { index ->
                val down = now + index * 60L
                touch(gesture, 0, down, down, 450f) { delivered++ }
                touch(gesture, 1, down, down + 20, 450f) { delivered++ }
            }
            assertEquals(30, delivered)
            assertNull(helper().commentDialog)
            assertEquals(0, holder.calls)
            assertFalse(Hooks.doubleTapCommentEnabledForCurrentPage())
            assertFalse(FullscreenComment.open())
        } finally {
            PlayerLayoutEditor.close(false)
        }
    }
}
