package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Color
import android.graphics.drawable.ColorDrawable
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.TextView
import com.dragon.read.component.shortvideo.impl.v2.view.holder.RoundFrameLayout
import io.github.libxposed.api.XposedInterface
import java.lang.reflect.Method
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class VideoBackgroundTest {
    private lateinit var activity: Activity
    private lateinit var module: MainHook
    private lateinit var parent: FrameLayout
    private lateinit var round: RoundFrameLayout

    @Before fun setup() {
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 75232L
        Hooks.gMasterOn = true
        Hooks.gCurrentActivity = activity
        Hooks.gPrefs = activity.getSharedPreferences("solid-test", 0).apply { edit().clear().commit() }
        VideoBackground.restore()
        VideoBackground.preview(null)
        VideoBackgroundStore.load(Hooks.gPrefs!!)
        parent = FrameLayout(activity)
        round = RoundFrameLayout(activity)
        parent.addView(round, FrameLayout.LayoutParams(-1, -1))
        activity.setContentView(parent)
        module = MainHook()
        VideoBackground.install(module, RoundFrameLayout::class.java.classLoader)
    }

    @After fun teardown() {
        VideoBackground.preview(null)
        VideoBackground.restore()
        VideoBackgroundStore.setEnabled(Hooks.gPrefs, false)
        Hooks.frameHolder = null
        activity.finish()
    }

    private fun enable(color: Int = Color.BLUE) {
        VideoBackgroundStore.setColor(Hooks.gPrefs, color)
        VideoBackgroundStore.setEnabled(Hooks.gPrefs, true)
        VideoBackground.refresh(parent)
    }

    private fun invoke(method: Method, owner: Any, arguments: List<Any?>, original: (Array<Any?>) -> Any?): Any? {
        return module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = owner
            override val args = arguments
            override fun proceed(): Any? = original(arguments.toTypedArray())
            override fun proceed(args: Array<Any?>): Any? = original(args)
        })
    }

    @Test fun defaultsAreOffAndColorIsOpaqueAndPersistent() {
        assertFalse(VideoBackgroundStore.enabled)
        VideoBackgroundStore.setColor(Hooks.gPrefs, 0x123456)
        VideoBackgroundStore.setEnabled(Hooks.gPrefs, true)
        VideoBackgroundStore.load(Hooks.gPrefs!!)
        assertTrue(VideoBackgroundStore.enabled)
        assertEquals(0xff123456.toInt(), VideoBackgroundStore.color)
    }

    @Test fun onlyPlayerBackdropChangesAndRestoresExactDrawablesAndPadding() {
        val first = ColorDrawable(Color.RED)
        val second = ColorDrawable(Color.GREEN)
        parent.background = first
        round.background = second
        parent.setPadding(3, 5, 7, 9)
        val video = android.view.TextureView(activity)
        val overlay = TextView(activity).apply { text = "subtitle"; setTextColor(Color.WHITE) }
        round.addView(video)
        round.addView(overlay)
        val count = round.childCount
        enable()
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
        assertEquals(Color.BLUE, (round.background as ColorDrawable).color)
        assertNull(video.background)
        assertEquals("subtitle", overlay.text.toString())
        assertEquals(count, round.childCount)
        assertEquals(3, parent.paddingLeft)
        VideoBackgroundStore.setEnabled(Hooks.gPrefs, false)
        VideoBackground.refresh()
        assertSame(first, parent.background)
        assertSame(second, round.background)
        assertEquals(9, parent.paddingBottom)
    }

    @Test fun masterOffRestoresAndOnCanApplyAgain() {
        val original = ColorDrawable(Color.RED)
        parent.background = original
        enable()
        Hooks.gMasterOn = false
        VideoBackground.refresh()
        assertSame(original, parent.background)
        Hooks.gMasterOn = true
        VideoBackground.refresh(parent)
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
    }

    @Test fun unsupportedVersionsAndUnrelatedLayoutsAreUntouched() {
        val unrelated = FrameLayout(activity)
        unrelated.setBackgroundColor(Color.RED)
        enable()
        VideoBackground.refresh(unrelated)
        assertEquals(Color.RED, (unrelated.background as ColorDrawable).color)
        Hooks.gTargetVersionCode = 1L
        VideoBackground.refresh(parent)
        assertNull(parent.background)
    }

    @Test fun solidBackdropRemovesOnlyEmptyPlayerGradientEvenWhenPaused() {
        val controls=android.widget.RelativeLayout(activity)
        val wrapper=FrameLayout(activity)
        val mask=androidx.constraintlayout.widget.ConstraintLayout(activity)
        val other=androidx.constraintlayout.widget.ConstraintLayout(activity)
        parent.addView(controls)
        controls.addView(wrapper)
        wrapper.addView(mask)
        wrapper.addView(other)
        val native=android.graphics.drawable.GradientDrawable()
        val unrelated=android.graphics.drawable.GradientDrawable()
        mask.background=native
        other.background=unrelated
        Hooks.topNames[other]="different_mask"
        val paused=Hooks.gVideoPaused
        try {
            Hooks.gVideoPaused=true
            for ((version,shade) in listOf(75232L to Color.WHITE,75164L to Color.LTGRAY,74332L to 0xffff9797.toInt())) {
                Hooks.gPkg=if (version==74332L) TargetNames.OVERSEA_PACKAGE else TargetNames.CN_PACKAGE
                Hooks.gTargetVersionCode=version
                Hooks.topNames[controls]=if (version==74332L) "series_controller_content" else "i5b"
                Hooks.topNames[mask]=if (version==74332L) "short_series_player_mask" else "i_q"
                enable(shade)
                assertEquals(shade,(round.background as ColorDrawable).color)
                assertTrue("gradient survived on $version",mask.background == null || (mask.background as? ColorDrawable)?.color==Color.TRANSPARENT)
                assertSame(unrelated,other.background)
                assertEquals(View.VISIBLE,mask.visibility)
                mask.addView(TextView(activity))
                VideoBackground.refresh(parent)
                assertSame(native,mask.background)
                mask.removeAllViews()
                VideoBackground.refresh(mask)
                assertNotSame(native,mask.background)
                VideoBackgroundStore.setEnabled(Hooks.gPrefs,false)
                VideoBackground.refresh()
                assertSame(native,mask.background)
            }
        } finally {
            Hooks.gVideoPaused=paused
            Hooks.gPkg=TargetNames.CN_PACKAGE
            Hooks.gTargetVersionCode=CnHost.CODE
        }
    }

    @Test fun overseasWhitelistedVersionUsesSameNativeRoundContract() {
        Hooks.gPkg = "com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode = 74332L
        enable(Color.MAGENTA)
        assertEquals(Color.MAGENTA, (parent.background as ColorDrawable).color)
    }

    @Test fun layoutAndAttachHooksPreserveOriginalCallsAndOnlyInstallFiveHooks() {
        assertEquals(5, module.hooks.size)
        VideoBackgroundStore.setEnabled(Hooks.gPrefs, true)
        VideoBackgroundStore.setColor(Hooks.gPrefs, Color.CYAN)
        var calls = 0
        for (name in listOf("onLayout", "onAttachedToWindow")) {
            VideoBackground.restore()
            val method = module.hooks.keys.single { it.name == name }
            val args = if (name == "onLayout") listOf<Any?>(true, 0, 0, 100, 100) else emptyList()
            invoke(method, round, args) { calls++; null }
            assertEquals(Color.CYAN, (parent.background as ColorDrawable).color)
        }
        assertEquals(2, calls)
    }

    @Test fun nativeDrawableUpdatesStayHiddenAndRestoreLatestHostRequest() {
        enable()
        val host = ColorDrawable(Color.GREEN)
        val method = View::class.java.getDeclaredMethod("setBackgroundDrawable", android.graphics.drawable.Drawable::class.java)
        invoke(method, parent, listOf(host)) { args -> parent.background = args[0] as android.graphics.drawable.Drawable?; null }
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
        VideoBackgroundStore.setEnabled(Hooks.gPrefs, false)
        VideoBackground.refresh()
        assertSame(host, parent.background)
    }

    @Test fun nativeColorUpdatesStaySolidAndRestoreLatestColor() {
        enable()
        val method = View::class.java.getDeclaredMethod("setBackgroundColor", Integer.TYPE)
        invoke(method, parent, listOf(Color.YELLOW)) { args ->
            val drawableMethod = View::class.java.getDeclaredMethod("setBackgroundDrawable", android.graphics.drawable.Drawable::class.java)
            invoke(drawableMethod, parent, listOf(parent.background)) { nested ->
                parent.background = nested[0] as android.graphics.drawable.Drawable?
                null
            }
            parent.setBackgroundColor(args[0] as Int)
            null
        }
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
        VideoBackgroundStore.setEnabled(Hooks.gPrefs, false)
        VideoBackground.refresh()
        assertEquals(Color.YELLOW, (parent.background as ColorDrawable).color)
    }

    @Test fun nullHostBackgroundAndUnrelatedSettersArePreserved() {
        enable()
        val method = View::class.java.getDeclaredMethod("setBackgroundDrawable", android.graphics.drawable.Drawable::class.java)
        invoke(method, parent, listOf(null)) { args -> parent.background = args[0] as android.graphics.drawable.Drawable?; null }
        val other = View(activity)
        val native = ColorDrawable(Color.RED)
        invoke(method, other, listOf(native)) { args -> other.background = args[0] as android.graphics.drawable.Drawable?; null }
        assertSame(native, other.background)
        VideoBackground.restore()
        assertNull(parent.background)
    }

    @Test fun legacyCommonBindAcceptsVideoDataAndNotAPlayerStateCallback() {
        Hooks.gTargetVersionCode = 63599L
        val saved = Hooks.gNames
        try {
            val holder = com.dragon.read.component.shortvideo.impl.v2.view.holder.c(parent)
            Hooks.gNames = Hooks.Names(holder.javaClass.name, hostUiFamily = "native_views")
            module = MainHook()
            VideoBackground.install(module, holder.javaClass.classLoader!!)
            val bind = module.hooks.keys.single { it.name == "a" }
            assertEquals(3, bind.parameterCount)
            assertTrue(module.hooks.keys.any { it.name == "setBackgroundDrawable" })
            assertTrue(module.hooks.keys.any { it.name == "setBackgroundColor" })
            VideoBackgroundStore.setEnabled(Hooks.gPrefs, true)
            var calls = 0
            invoke(bind, holder, listOf(com.dragon.read.video.VideoData(), com.dragon.read.component.shortvideo.api.model.m(), com.dragon.read.pages.video.a.a())) {
                calls++
                parent.setBackgroundColor(Color.RED)
                null
            }
            assertEquals(1, calls)
            assertEquals(Color.BLACK, (parent.background as ColorDrawable).color)
            VideoBackground.restore()
            assertEquals(Color.RED, (parent.background as ColorDrawable).color)
        } finally {
            Hooks.gNames = saved
            Hooks.gTargetVersionCode = 75232L
        }
    }

    @Test fun nativeBindStillExecutesOnceAndAppliesAfterRebinding() {
        enable()
        VideoBackground.restore()
        val holder = fixture.HolderBase(parent)
        val bind = module.hooks.keys.single { it.name == "bind" }
        var calls = 0
        invoke(bind, holder, listOf(com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData())) {
            calls++
            parent.setBackgroundColor(Color.RED)
            null
        }
        assertEquals(1, calls)
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
    }

    @Test fun previewCancellationReturnsToSavedColorWithoutSavingDraft() {
        enable()
        VideoBackground.preview(Color.GREEN)
        assertEquals(Color.GREEN, (parent.background as ColorDrawable).color)
        assertEquals(Color.BLUE, VideoBackgroundStore.color)
        VideoBackground.preview(null)
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
    }

    @Test fun pickerHexValidationAndPresetsKeepOpaqueColors() {
        var selected = Color.BLACK
        val picker = SolidColorPicker(activity, Hooks.panelPalette(activity), Color.BLUE) { selected = it }
        picker.hex.setText("#123456")
        assertEquals(0xff123456.toInt(), selected)
        picker.hex.setText("#xyz")
        assertNotNull(picker.hex.error)
        assertEquals(0xff123456.toInt(), selected)
        picker.hex.setText("FFFFFF")
        assertEquals(Color.WHITE, selected)
        assertNull(picker.hex.error)
        picker.hex.setText("#BAD")
        descendants(picker).filterIsInstance<TextView>().single { it.text.toString() == "纯黑" }.performClick()
        assertNull(picker.hex.error)
        assertEquals(Color.BLACK, picker.color)
    }

    private fun descendants(root: View): List<View> = listOf(root) + if (root is ViewGroup)
        (0 until root.childCount).flatMap { descendants(root.getChildAt(it)) } else emptyList()

    @Test fun editorDismissCancelsPreviewAndSavePersistsOnlyValidColor() {
        enable()
        VideoBackgroundEditor.show(activity, Hooks.panelPalette(activity)) {}
        val first = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val picker = descendants(first.window!!.decorView).filterIsInstance<SolidColorPicker>().single()
        picker.hex.setText("#00FF00")
        assertEquals(Color.GREEN, (parent.background as ColorDrawable).color)
        first.dismiss()
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        assertEquals(Color.BLUE, VideoBackgroundStore.color)
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
        var saved = 0
        VideoBackgroundEditor.show(activity, Hooks.panelPalette(activity)) { saved++ }
        val dialog = org.robolectric.shadows.ShadowDialog.getLatestDialog()
        val views = descendants(dialog.window!!.decorView)
        val editor = views.filterIsInstance<SolidColorPicker>().single()
        val action = views.filterIsInstance<TextView>().single { it.text.toString() == "保存颜色" }
        editor.hex.setText("#BAD")
        action.performClick()
        assertEquals(0, saved)
        assertTrue(dialog.isShowing)
        editor.hex.setText("#FF0000")
        action.performClick()
        assertEquals(1, saved)
        assertEquals(Color.RED, VideoBackgroundStore.color)
        assertEquals(Color.RED, (parent.background as ColorDrawable).color)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofSeconds(1))
        assertFalse(dialog.isShowing)
    }

    @Test fun repeatedRefreshReusesDrawableAndStopDoesNotLoseLatestHostBackground() {
        val original = ColorDrawable(Color.YELLOW)
        parent.background = original
        enable()
        val applied = parent.background
        repeat(8) { VideoBackground.refresh(parent) }
        assertSame(applied, parent.background)
        VideoBackground.restore()
        assertSame(original, parent.background)
        VideoBackground.refresh(parent)
        assertEquals(Color.BLUE, (parent.background as ColorDrawable).color)
    }

    @Test fun colorPlaneDragSelectsDifferentColorsWithoutAddingVideoViews() {
        var updates = 0
        val picker = SolidColorPicker(activity, Hooks.panelPalette(activity), Color.RED) { updates++ }
        picker.plane.layout(0, 0, 300, 180)
        val down = MotionEvent.obtain(0, 0, MotionEvent.ACTION_DOWN, 300f, 0f, 0)
        val move = MotionEvent.obtain(0, 1, MotionEvent.ACTION_MOVE, 150f, 90f, 0)
        val up = MotionEvent.obtain(0, 2, MotionEvent.ACTION_UP, 150f, 90f, 0)
        picker.plane.dispatchTouchEvent(down)
        assertEquals(Color.RED, picker.color)
        picker.plane.dispatchTouchEvent(move)
        picker.plane.dispatchTouchEvent(up)
        assertEquals(3, updates)
        assertNotEquals(Color.RED, picker.color)
        assertEquals(255, Color.alpha(picker.color))
        down.recycle(); move.recycle(); up.recycle()
    }
}
