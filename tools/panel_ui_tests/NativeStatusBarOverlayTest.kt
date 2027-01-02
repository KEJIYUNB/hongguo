package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Color
import android.os.Build
import android.os.Looper
import android.view.View
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
import com.dragon.read.component.shortvideo.impl.fullscreen.ShortSeriesLandActivity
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
import java.util.concurrent.TimeUnit

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
@Suppress("DEPRECATION")
class NativeStatusBarOverlayTest {
    private lateinit var activity: ShortSeriesLandActivity
    private lateinit var content: FrameLayout
    private lateinit var renderer: View
    private var nativeFlags = 0
    private var nativeUi = 0
    private val navColor = Color.rgb(21, 35, 47)

    @Before fun setup() {
        StatusBarContrast.stop()
        activity = Robolectric.buildActivity(ShortSeriesLandActivity::class.java).setup().get()
        activity.actionBar?.hide()
        content = FrameLayout(activity)
        renderer = View(activity)
        content.addView(renderer, FrameLayout.LayoutParams(2000, 1124))
        activity.setContentView(content)
        orient(true)
        content.setPadding(3, 5, 7, 9)
        renderer.translationY = 11f
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 75232L
        Hooks.gCurrentActivity = activity
        Hooks.gMasterOn = true
        Hooks.gStatusOn = true
        Hooks.gStatusPauseShowOn = true
        Hooks.gStatusContrastOn = false
        Hooks.gVideoPaused = true
        Hooks.gPrefs = activity.getSharedPreferences("whitebar-regression", 0).apply { edit().clear().commit() }
        StatusScreenPolicy.load(Hooks.gPrefs!!)
        StatusScreenRules.changed()
        Hooks.frameHolder = null
        val window = activity.window
        window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN or WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON or
            WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS)
        window.statusBarColor = Color.WHITE
        window.navigationBarColor = navColor
        window.isStatusBarContrastEnforced = true
        window.isNavigationBarContrastEnforced = true
        window.attributes = window.attributes.apply { layoutInDisplayCutoutMode = WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES }
        window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_LAYOUT_STABLE or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or
            View.SYSTEM_UI_FLAG_IMMERSIVE_STICKY or View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        if (Build.VERSION.SDK_INT >= 30) window.decorView.windowInsetsController?.setSystemBarsAppearance(
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS,
            WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS or WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS)
        nativeFlags = window.attributes.flags
        nativeUi = window.decorView.systemUiVisibility
        NativeStatusBarState.capture(activity)
    }

    @After fun cleanup() {
        StatusBarContrast.stop()
        PauseTopInsets.stop()
        StatusScreenPolicy.setEnabled(Hooks.gPrefs, false)
        StatusScreenRules.stopWatching()
        Hooks.frameHolder = null
        Hooks.gStatusPauseShowOn = false
        Hooks.gVideoPaused = false
        Hooks.gStatusContrastOn = false
        Hooks.gCurrentActivity = null
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        activity.finish()
    }

    private fun orient(landscape: Boolean) {
        activity.resources.configuration.orientation = if (landscape) Configuration.ORIENTATION_LANDSCAPE else Configuration.ORIENTATION_PORTRAIT
        val width = if (landscape) 2780 else 1264
        val height = if (landscape) 1264 else 2780
        activity.window.decorView.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(height, View.MeasureSpec.EXACTLY))
        activity.window.decorView.layout(0, 0, width, height)
    }

    private fun show() { Hooks.showStatusBar(activity) }

    @Test fun pausedLandscapeShowsTransparentStatusInsteadOfSavedWhite() {
        assertTrue(Hooks.shouldShowStatusBarOnPause(activity))
        show()
        assertEquals(Color.TRANSPARENT, activity.window.statusBarColor)
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN)
        assertEquals(0, activity.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
    }

    @Test fun pauseDoesNotReplaceWhiteWithOpaqueBlack() {
        show()
        assertEquals(0, Color.alpha(activity.window.statusBarColor))
    }

    @Test fun overlayKeepsContentBehindStatusBarAndDisablesContrastScrim() {
        show()
        assertTrue(activity.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN != 0)
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS != 0)
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_TRANSLUCENT_STATUS)
        assertFalse(activity.window.isStatusBarContrastEnforced)
    }

    @Test fun pauseUsesWhiteIconsWhenAutomaticContrastIsOff() {
        show()
        assertEquals(0, activity.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR)
        if (Build.VERSION.SDK_INT >= 30) assertEquals(0, activity.window.decorView.windowInsetsController!!.systemBarsAppearance and WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS)
    }

    @Test fun navigationFlagsColorAndContrastStayNative() {
        val mask = View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        val before = activity.window.decorView.systemUiVisibility and mask
        show()
        assertEquals(before, activity.window.decorView.systemUiVisibility and mask)
        assertEquals(navColor, activity.window.navigationBarColor)
        assertTrue(activity.window.isNavigationBarContrastEnforced)
        assertTrue(activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON != 0)
    }

    @Test fun landscapeCutoutRemainsAvailableToVideo() {
        show()
        val expected = if (Build.VERSION.SDK_INT >= 30) WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_ALWAYS else WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
        assertEquals(expected, activity.window.attributes.layoutInDisplayCutoutMode)
    }

    @Test fun repeatedPauseDoesNotRestoreWhiteOrMoveRenderer() {
        val height = renderer.layoutParams.height
        repeat(12) { show() }
        assertEquals(Color.TRANSPARENT, activity.window.statusBarColor)
        assertEquals(height, renderer.layoutParams.height)
        assertEquals(11f, renderer.translationY, 0f)
        assertEquals(5, content.paddingTop)
    }

    @Test fun resumeReturnsToHiddenPlaybackPolicy() {
        show()
        Hooks.gVideoPaused = false
        assertFalse(Hooks.shouldShowStatusBarOnPause(activity))
        assertTrue(Hooks.shouldHideStatusBar(activity))
    }

    @Test fun disablePauseExtensionRestoresOriginalSnapshot() {
        show()
        Hooks.gStatusPauseShowOn = false
        show()
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertTrue(activity.window.isStatusBarContrastEnforced)
        assertEquals(nativeFlags, activity.window.attributes.flags)
        assertEquals(nativeUi, activity.window.decorView.systemUiVisibility)
    }

    @Test fun disableMasterRestoresOriginalHiddenWhiteState() {
        show()
        Hooks.gMasterOn = false
        show()
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertEquals(nativeFlags, activity.window.attributes.flags)
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, activity.window.attributes.layoutInDisplayCutoutMode)
    }

    @Test fun disableManualStatusHideRestoresNativeState() {
        show()
        Hooks.gStatusOn = false
        show()
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertEquals(nativeFlags, activity.window.attributes.flags)
    }

    @Test fun portraitPauseKeepsExistingNativeAppearance() {
        orient(false)
        show()
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertTrue(activity.window.isStatusBarContrastEnforced)
        assertEquals(0, activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN)
    }

    @Test fun rotationBackToPortraitRestoresNativeCutoutAndColor() {
        show()
        orient(false)
        show()
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertEquals(WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES, activity.window.attributes.layoutInDisplayCutoutMode)
        orient(true)
        show()
        assertEquals(Color.TRANSPARENT, activity.window.statusBarColor)
    }

    @Test fun explicitScreenExceptionKeepsNativeAppearance() {
        StatusScreenPolicy.setEnabled(Hooks.gPrefs, true)
        StatusScreenPolicy.setSelected(Hooks.gPrefs, "activity:" + activity.javaClass.name, true)
        StatusScreenRules.changed()
        show()
        assertTrue(StatusScreenRules.keepVisible(activity))
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertTrue(activity.window.isStatusBarContrastEnforced)
    }

    @Test fun backgroundActivityDoesNotReceivePauseOverlay() {
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        try {
            Hooks.gCurrentActivity = other
            show()
            assertEquals(Color.WHITE, activity.window.statusBarColor)
            assertEquals(nativeFlags, activity.window.attributes.flags)
        } finally { other.finish() }
    }

    @Test fun creatingWindowDoesNotReceivePrematureOverlay() {
        NativeStatusBarState.beginCreate()
        try {
            show()
            assertEquals(Color.WHITE, activity.window.statusBarColor)
            assertEquals(nativeFlags, activity.window.attributes.flags)
        } finally { NativeStatusBarState.endCreate() }
    }

    @Test fun finishingActivityDoesNotReceiveOverlay() {
        activity.finish()
        show()
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertEquals(nativeFlags, activity.window.attributes.flags)
    }

    @Test fun ordinaryRestoreStillUsesOriginalHiddenSnapshot() {
        show()
        NativeStatusBarState.restore(activity)
        assertEquals(Color.WHITE, activity.window.statusBarColor)
        assertEquals(nativeFlags, activity.window.attributes.flags)
        assertEquals(nativeUi, activity.window.decorView.systemUiVisibility)
    }

    @Test fun showStatusBarWithoutModuleHideLeavesHostWindowAlone() {
        Hooks.gStatusOn = false
        Hooks.gStatusPauseShowOn = false
        Hooks.gVideoPaused = false
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        try {
            Hooks.gCurrentActivity = other
            other.window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            other.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            Hooks.showStatusBar(other)
            other.window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            other.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
            Hooks.showStatusBar(other)
            assertEquals(0, other.window.attributes.flags and WindowManager.LayoutParams.FLAG_FULLSCREEN)
            assertEquals(0, other.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_FULLSCREEN)
        } finally { other.finish() }
    }
}
