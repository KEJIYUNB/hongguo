package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.graphics.Bitmap
import android.graphics.Color
import android.os.Build
import android.os.Looper
import android.view.View
import android.view.PixelCopy
import android.graphics.Rect
import android.os.Handler
import android.view.Window
import org.robolectric.annotation.Implements
import org.robolectric.annotation.Implementation
import android.view.WindowInsetsController
import android.view.WindowManager
import android.widget.FrameLayout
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
@Config(sdk = [29, 34], manifest = Config.NONE, shadows = [StatusPixelCopyShadow::class])
@ConscryptMode(ConscryptMode.Mode.OFF)
@Suppress("DEPRECATION")
class StatusBarContrastTest {
    private lateinit var activity: Activity
    private lateinit var module: MainHook
    private val light = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR
    private val appearance = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS

    @Before fun setup() {
        StatusBarContrast.stop()
        StatusPixelCopyShadow.calls = 0
        StatusPixelCopyShadow.color = Color.WHITE
        StatusPixelCopyShadow.result = PixelCopy.SUCCESS
        StatusPixelCopyShadow.delay = 0L
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gPkg = activity.packageName
        Hooks.gCurrentActivity = activity
        Hooks.gUiActive = true
        Hooks.gMasterOn = true
        Hooks.gStatusContrastOn = true
        Hooks.gVideoPaused = false
        activity.setContentView(FrameLayout(activity))
        activity.window.statusBarColor = Color.BLACK
        module = MainHook()
        StatusBarContrast.install(module)
    }

    @After fun cleanup() {
        StatusBarContrast.stop()
        Hooks.gStatusContrastOn = false
        Hooks.gCurrentActivity = null
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(1, TimeUnit.SECONDS)
        activity.finish()
    }

    private fun settle() { Shadows.shadowOf(Looper.getMainLooper()).idleFor(100, TimeUnit.MILLISECONDS) }
    private fun dark(): Boolean = activity.window.decorView.systemUiVisibility and light != 0
    private fun nativeFlag(value: Int): Int = StatusBarContrast.legacyRequest(activity.window.decorView, value)
    private fun invoke(method: Method, owner: Any, arguments: List<Any?>, original: (Array<Any?>) -> Any?): Any? =
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = owner
            override val args = arguments
            override fun proceed(): Any? = original(arguments.toTypedArray())
            override fun proceed(args: Array<Any?>): Any? = original(args)
        })

    @Test fun luminanceMatchesKnownEndpointsAndChoosesReadablePolarity() {
        assertEquals(0.0, StatusBarContrastPolicy.luminance(Color.BLACK), 0.00001)
        assertEquals(1.0, StatusBarContrastPolicy.luminance(Color.WHITE), 0.00001)
        assertFalse(StatusBarContrastPolicy.darkIcons(StatusBarContrastPolicy.luminance(Color.BLACK)))
        assertTrue(StatusBarContrastPolicy.darkIcons(StatusBarContrastPolicy.luminance(Color.WHITE)))
        assertFalse(StatusBarContrastPolicy.darkIcons(StatusBarContrastPolicy.luminance(Color.BLUE)))
        assertTrue(StatusBarContrastPolicy.darkIcons(StatusBarContrastPolicy.luminance(Color.YELLOW)))
    }

    @Test fun thresholdHasHysteresisRatherThanFlickering() {
        assertTrue(StatusBarContrastPolicy.darkIcons(0.18, true))
        assertFalse(StatusBarContrastPolicy.darkIcons(0.18, false))
        assertFalse(StatusBarContrastPolicy.darkIcons(0.10, true))
        assertTrue(StatusBarContrastPolicy.darkIcons(0.30, false))
    }

    @Test fun samplingUsesLocalMedianAndRejectsMissingPixels() {
        val bitmap = Bitmap.createBitmap(48, 4, Bitmap.Config.ARGB_8888)
        assertNull(StatusBarContrastPolicy.sample(bitmap, null))
        bitmap.eraseColor(Color.BLACK)
        bitmap.setPixel(0, 0, Color.WHITE)
        assertEquals(false, StatusBarContrastPolicy.sample(bitmap, null))
        bitmap.eraseColor(Color.WHITE)
        bitmap.setPixel(0, 0, Color.BLACK)
        assertEquals(true, StatusBarContrastPolicy.sample(bitmap, null))
        bitmap.recycle()
    }

    @Test fun translucentStatusColorIsCompositedOverSampledContent() {
        val bitmap = Bitmap.createBitmap(48, 4, Bitmap.Config.ARGB_8888)
        bitmap.eraseColor(Color.WHITE)
        assertEquals(false, StatusBarContrastPolicy.sample(bitmap, null, Color.argb(240, 0, 0, 0)))
        bitmap.eraseColor(Color.BLACK)
        assertEquals(true, StatusBarContrastPolicy.sample(bitmap, null, Color.argb(240, 255, 255, 255)))
        bitmap.recycle()
    }

    @Test fun blackPauseBackgroundOverridesOldDarkIconsWithoutChangingOtherFlags() {
        val decor = activity.window.decorView
        val flags = View.SYSTEM_UI_FLAG_FULLSCREEN or View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN or
            View.SYSTEM_UI_FLAG_HIDE_NAVIGATION or View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        decor.systemUiVisibility = flags or light
        activity.window.navigationBarColor = Color.RED
        val windowFlags = activity.window.attributes.flags
        StatusBarContrast.refresh()
        settle()
        assertFalse(dark())
        assertEquals(flags, decor.systemUiVisibility)
        assertEquals(windowFlags, activity.window.attributes.flags)
        assertEquals(Color.RED, activity.window.navigationBarColor)
        assertEquals(Color.BLACK, activity.window.statusBarColor)
        StatusBarContrast.stop()
        assertEquals(flags or light, decor.systemUiVisibility)
    }

    @Test fun whiteAndDarkTransitionsFollowCurrentBackground() {
        StatusBarContrast.refresh()
        settle()
        assertFalse(dark())
        activity.window.statusBarColor = Color.WHITE
        StatusBarContrast.refresh()
        settle()
        assertTrue(dark())
        activity.window.statusBarColor = Color.BLACK
        Hooks.gVideoPaused = true
        StatusBarContrast.refresh()
        settle()
        assertFalse(dark())
    }

    @Test fun disabledMasterLeavesNativeStateUntouched() {
        Hooks.gMasterOn = false
        activity.window.decorView.systemUiVisibility = light
        StatusBarContrast.refresh()
        settle()
        assertTrue(dark())
        assertEquals(light, nativeFlag(light))
    }

    @Test fun disabledFeatureLeavesNativeStateUntouched() {
        Hooks.gStatusContrastOn = false
        activity.window.decorView.systemUiVisibility = light
        StatusBarContrast.refresh()
        settle()
        assertTrue(dark())
    }

    @Test fun disablingFeatureRestoresLatestNativeRequestNotModulePolarity() {
        StatusBarContrast.refresh()
        settle()
        assertFalse(dark())
        val requested = light or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        activity.window.decorView.systemUiVisibility = nativeFlag(requested)
        assertFalse(dark())
        Hooks.gStatusContrastOn = false
        StatusBarContrast.refresh()
        assertTrue(dark())
        assertTrue(activity.window.decorView.systemUiVisibility and View.SYSTEM_UI_FLAG_HIDE_NAVIGATION != 0)
    }

    @Test fun legacyHookChangesOnlyIconBitAndProceedsOnce() {
        StatusBarContrast.refresh()
        settle()
        val method = View::class.java.getDeclaredMethod("setSystemUiVisibility", Integer.TYPE)
        var calls = 0
        val requested = light or View.SYSTEM_UI_FLAG_HIDE_NAVIGATION
        invoke(method, activity.window.decorView, listOf(requested)) { args ->
            calls++
            assertEquals(View.SYSTEM_UI_FLAG_HIDE_NAVIGATION, args[0])
            activity.window.decorView.systemUiVisibility = args[0] as Int
            null
        }
        assertEquals(1, calls)
        StatusBarContrast.stop()
        assertEquals(requested, activity.window.decorView.systemUiVisibility)
    }

    @Test fun unrelatedViewsAndActivitiesAreNeverRewritten() {
        StatusBarContrast.refresh()
        settle()
        assertEquals(light, StatusBarContrast.legacyRequest(View(activity), light))
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        assertEquals(light, StatusBarContrast.legacyRequest(other.window.decorView, light))
        other.finish()
    }

    @Test fun pendingWorkCannotReapplyAfterSessionStop() {
        activity.window.decorView.systemUiVisibility = light
        StatusBarContrast.refresh()
        StatusBarContrast.stop()
        settle()
        assertTrue(dark())
    }

    @Test fun ownerChangeRestoresPreviousWindowAndTargetsNewWindow() {
        activity.window.decorView.systemUiVisibility = light
        StatusBarContrast.refresh()
        settle()
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        other.window.statusBarColor = Color.WHITE
        Hooks.gCurrentActivity = other
        StatusBarContrast.refresh()
        settle()
        assertTrue(dark())
        assertTrue(other.window.decorView.systemUiVisibility and light != 0)
        StatusBarContrast.stop()
        assertEquals(0, other.window.decorView.systemUiVisibility and light)
        other.finish()
    }

    @Test fun backgroundSessionAndSecureTransparentSurfaceDoNotForceVisibility() {
        Hooks.gUiActive = false
        activity.window.decorView.systemUiVisibility = light or View.SYSTEM_UI_FLAG_FULLSCREEN
        StatusBarContrast.refresh()
        settle()
        assertEquals(light or View.SYSTEM_UI_FLAG_FULLSCREEN, activity.window.decorView.systemUiVisibility)
        Hooks.gUiActive = true
        activity.window.statusBarColor = Color.TRANSPARENT
        activity.window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        StatusBarContrast.refresh()
        settle()
        assertEquals(light or View.SYSTEM_UI_FLAG_FULLSCREEN, activity.window.decorView.systemUiVisibility)
    }

    @Test fun modernInterfaceOnlyRewritesStatusAppearanceWhenMaskIncludesIt() {
        if (Build.VERSION.SDK_INT < 30) return
        StatusBarContrast.refresh()
        settle()
        val controller = activity.window.decorView.windowInsetsController!!
        val nav = WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS
        assertEquals(nav, StatusBarContrast.appearanceRequest(controller, appearance or nav, appearance or nav))
        assertEquals(appearance or nav, StatusBarContrast.appearanceRequest(controller, appearance or nav, nav))
        assertEquals(appearance, StatusBarContrast.appearanceRequest(Any(), appearance, appearance))
        val method = Class.forName("android.view.InsetsController").getDeclaredMethod("setSystemBarsAppearance", Integer.TYPE, Integer.TYPE)
        var calls = 0
        invoke(method, controller, listOf(appearance or nav, appearance or nav)) { args ->
            calls++
            assertEquals(nav, args[0])
            assertEquals(appearance or nav, args[1])
            null
        }
        assertEquals(1, calls)
        StatusBarContrast.stop()
        assertEquals(appearance, controller.systemBarsAppearance and appearance)
    }

    @Test fun modernRequestAlsoRestoresLegacyIntent() {
        if (Build.VERSION.SDK_INT < 30) return
        StatusBarContrast.refresh()
        settle()
        val controller = activity.window.decorView.windowInsetsController!!
        assertEquals(0, StatusBarContrast.appearanceRequest(controller, appearance, appearance))
        StatusBarContrast.stop()
        assertTrue(dark())
    }

    @Test fun nestedCompatibilityCallCannotOverwriteLatestHostIntent() {
        if (Build.VERSION.SDK_INT < 30) return
        StatusBarContrast.refresh()
        settle()
        val controller = activity.window.decorView.windowInsetsController!!
        val method = View::class.java.getDeclaredMethod("setSystemUiVisibility", Integer.TYPE)
        invoke(method, activity.window.decorView, listOf(light)) { args ->
            assertEquals(0, args[0])
            assertEquals(0, StatusBarContrast.appearanceRequest(controller, 0, appearance))
            activity.window.decorView.systemUiVisibility = args[0] as Int
            null
        }
        StatusBarContrast.stop()
        assertTrue(dark())
        assertEquals(appearance, controller.systemBarsAppearance and appearance)
    }

    @Test fun backgroundColorHookResamplesOnlyWhenColorActuallyChanges() {
        StatusBarContrast.refresh()
        settle()
        val method = Class.forName("com.android.internal.policy.PhoneWindow").getDeclaredMethod("setStatusBarColor", Integer.TYPE)
        var calls = 0
        invoke(method, activity.window, listOf(Color.WHITE)) { args ->
            calls++
            activity.window.statusBarColor = args[0] as Int
            null
        }
        settle()
        assertEquals(1, calls)
        assertTrue(dark())
    }

    @Test fun legacyRequestAlsoRestoresModernIntent() {
        if (Build.VERSION.SDK_INT < 30) return
        StatusBarContrast.refresh()
        settle()
        nativeFlag(light)
        StatusBarContrast.stop()
        assertEquals(appearance, activity.window.decorView.windowInsetsController!!.systemBarsAppearance and appearance)
    }

    @Test fun disablingMasterRestoresOwnedOverride() {
        activity.window.decorView.systemUiVisibility = light
        StatusBarContrast.refresh()
        settle()
        assertFalse(dark())
        Hooks.gMasterOn = false
        StatusBarContrast.refresh()
        assertTrue(dark())
    }

    @Test fun creationScopeDoesNotTouchNativeState() {
        NativeStatusBarState.beginCreate()
        try {
            activity.window.decorView.systemUiVisibility = light
            StatusBarContrast.refresh()
            settle()
            assertTrue(dark())
        } finally { NativeStatusBarState.endCreate() }
    }

    @Test fun transparentWindowSamplesTopBackgroundInsteadOfWholeScreen() {
        val root = activity.findViewById<android.view.ViewGroup>(android.R.id.content).getChildAt(0)
        root.setBackgroundColor(Color.WHITE)
        root.layout(0, 0, 360, 720)
        val decor = activity.window.decorView
        decor.setBackgroundColor(Color.WHITE)
        decor.layout(0, 0, 360, 720)
        activity.window.statusBarColor = Color.TRANSPARENT
        StatusPixelCopyShadow.color = Color.WHITE
        StatusBarContrast.refresh()
        settle()
        assertTrue(dark())
        assertEquals(1, StatusPixelCopyShadow.calls)
        assertTrue(StatusPixelCopyShadow.region!!.height() < decor.height)
        assertEquals(48, StatusPixelCopyShadow.size!!.first)
        assertEquals(4, StatusPixelCopyShadow.size!!.second)
        decor.setBackgroundColor(Color.BLACK)
        root.setBackgroundColor(Color.BLACK)
        StatusPixelCopyShadow.color = Color.BLACK
        Hooks.gVideoPaused = true
        StatusBarContrast.refresh()
        settle()
        assertFalse(dark())
    }

    @Test fun delayedSampleFromPreviousSessionCannotChangeCurrentWindow() {
        activity.window.statusBarColor = Color.TRANSPARENT
        activity.window.decorView.layout(0, 0, 360, 720)
        activity.window.decorView.systemUiVisibility = light
        StatusPixelCopyShadow.delay = 150L
        StatusPixelCopyShadow.color = Color.BLACK
        StatusBarContrast.refresh()
        settle()
        assertEquals(1, StatusPixelCopyShadow.calls)
        StatusBarContrast.stop()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(300, TimeUnit.MILLISECONDS)
        assertTrue(dark())
    }

    @Test fun failedPixelCopyKeepsNativeIconsAndDoesNotPoll() {
        activity.window.statusBarColor = Color.TRANSPARENT
        activity.window.decorView.layout(0, 0, 360, 720)
        activity.window.decorView.systemUiVisibility = light
        StatusPixelCopyShadow.result = PixelCopy.ERROR_SOURCE_NO_DATA
        StatusBarContrast.refresh()
        settle()
        assertTrue(dark())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(5, TimeUnit.SECONDS)
        assertEquals(1, StatusPixelCopyShadow.calls)
    }

    @Test fun unchangedRefreshDoesNotRecopyTransparentSurface() {
        activity.window.statusBarColor = Color.TRANSPARENT
        activity.window.decorView.layout(0, 0, 360, 720)
        StatusBarContrast.refresh()
        settle()
        repeat(100) { StatusBarContrast.refresh() }
        settle()
        assertEquals(1, StatusPixelCopyShadow.calls)
    }

    @Test fun repeatedRefreshDoesNotUndoLatestBackgroundDecision() {
        activity.window.statusBarColor = Color.WHITE
        StatusBarContrast.refresh()
        repeat(30) { StatusBarContrast.refresh() }
        settle()
        assertTrue(dark())
        activity.window.statusBarColor = Color.BLACK
        StatusBarContrast.refresh()
        activity.window.statusBarColor = Color.WHITE
        StatusBarContrast.refresh()
        settle()
        assertTrue(dark())
    }
}

@Implements(PixelCopy::class)
class StatusPixelCopyShadow {
    companion object {
        @JvmField var calls = 0
        @JvmField var color = Color.WHITE
        @JvmField var result = PixelCopy.SUCCESS
        @JvmField var delay = 0L
        @JvmField var region: Rect? = null
        @JvmField var size: Pair<Int, Int>? = null

        @JvmStatic @Implementation
        fun request(window: Window, source: Rect, target: Bitmap,
                    listener: PixelCopy.OnPixelCopyFinishedListener, handler: Handler) {
            calls++
            region = Rect(source)
            size = target.width to target.height
            target.eraseColor(color)
            val response = result
            handler.postDelayed({ listener.onPixelCopyFinished(response) }, delay)
        }
    }
}
