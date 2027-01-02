package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.content.res.Configuration
import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import android.view.WindowManager
import android.widget.FrameLayout
import com.dragon.read.component.seriessdk.ui.titlebar.CommonTitleBar
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE, shadows = [PauseRootInsetsShadow::class])
@ConscryptMode(ConscryptMode.Mode.OFF)
@Suppress("DEPRECATION")
class PauseTopInsetsTest {
    private lateinit var activity: Activity
    private lateinit var content: FrameLayout
    private lateinit var header: FrameLayout
    private lateinit var icon: View

    @Before fun setup() {
        PauseTopInsets.stop()
        activity = Robolectric.buildActivity(Activity::class.java).setup().get()
        activity.actionBar?.hide()
        activity.resources.configuration.orientation = Configuration.ORIENTATION_PORTRAIT
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 75232L
        Hooks.gCurrentActivity = activity
        Hooks.gMasterOn = true
        Hooks.gUiActive = true
        Hooks.gVideoPaused = true
        Hooks.topNames.clear()
        content = FrameLayout(activity)
        header = FrameLayout(activity)
        icon = View(activity)
        header.addView(icon, FrameLayout.LayoutParams(60, 60))
        content.addView(header, FrameLayout.LayoutParams(1000, 100))
        activity.setContentView(content)
        activity.window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        activity.window.decorView.systemUiVisibility = View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
        Hooks.topNames[header] = "ja2"
        Hooks.frameHolder = FrameHolder(content, CommentVideoIdentity("vid", "series", "post"))
        place(0)
        inset(140)
    }

    @After fun cleanup() {
        PauseTopInsets.stop()
        Hooks.frameHolder = null
        Hooks.gCurrentActivity = null
        Hooks.topNames.clear()
        activity.finish()
    }

    private fun place(top: Int) {
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(1000, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(2400, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 1000, 2400)
        var ancestor = content.parent as? View
        while (ancestor !== decor) {
            val current = ancestor ?: break
            current.layout(0, 0, 1000, 2400)
            ancestor = current.parent as? View
        }
        content.layout(0, 0, 1000, 2400)
        header.layout(0, top, 1000, top + 100)
        icon.layout(0, 0, 60, 60)
    }

    private fun inset(top: Int, visible: Boolean = true) {
        val builder = WindowInsets.Builder()
        if (android.os.Build.VERSION.SDK_INT >= 30) {
            builder.setInsets(WindowInsets.Type.statusBars(), Insets.of(0, top, 0, 0))
                .setInsetsIgnoringVisibility(WindowInsets.Type.statusBars(), Insets.of(0, top, 0, 0))
                .setVisible(WindowInsets.Type.statusBars(), visible)
        } else {
            builder.setSystemWindowInsets(Insets.of(0, top, 0, 0))
            if (!visible) activity.window.addFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
        }
        PauseRootInsetsShadow.insets = builder.build()

    }

    @Test fun pausedHomeMovesOnlyHeaderBelowSafeArea() {
        PauseTopInsets.refresh()
        assertEquals(140f, header.translationY, 0.1f)
        assertEquals(0f, content.translationY, 0f)
        assertEquals(0f, icon.translationY, 0f)
        assertEquals(100, header.height)
    }

    @Test fun nativeSafeMarginIsNotAddedTwice() {
        place(140)
        PauseTopInsets.refresh()
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun partialNativeInsetOnlyAddsMissingDistance() {
        place(119)
        PauseTopInsets.refresh()
        assertEquals(21f, header.translationY, 0.1f)
    }

    @Test fun repeatedRefreshNeverAccumulates() {
        repeat(20) { PauseTopInsets.refresh() }
        assertEquals(140f, header.translationY, 0.1f)
        PauseTopInsets.stop()
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun continuePlaybackRestoresNativeTranslation() {
        header.translationY = 7f
        PauseTopInsets.refresh()
        assertEquals(140f, header.translationY, 0.1f)
        assertEquals(7f, PauseTopInsets.nativeTranslationY(header), 0.1f)
        Hooks.gVideoPaused = false
        PauseTopInsets.refresh()
        assertEquals(7f, header.translationY, 0.1f)
    }

    @Test fun nativeLayoutChangeDuringPauseRecomputesOffset() {
        PauseTopInsets.refresh()
        place(60)
        activity.window.decorView.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(80f, header.translationY, 0.1f)
    }

    @Test fun nativeTranslationUpdateIsPreservedOnExit() {
        PauseTopInsets.refresh()
        header.translationY = 12f
        PauseTopInsets.refresh()
        assertEquals(140f, header.translationY, 0.1f)
        PauseTopInsets.stop()
        assertEquals(12f, header.translationY, 0.1f)
    }

    @Test fun masterOffRestoresWithoutChangingVisibility() {
        PauseTopInsets.refresh()
        Hooks.gMasterOn = false
        PauseTopInsets.refresh()
        assertEquals(0f, header.translationY, 0.1f)
        assertEquals(View.VISIBLE, header.visibility)
    }

    @Test fun hiddenStatusBarDoesNotMoveButtons() {
        inset(140, false)
        PauseTopInsets.refresh()
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun hiddenTopControlsAreNeverForcedVisible() {
        header.visibility = View.GONE
        PauseTopInsets.refresh()
        assertEquals(View.GONE, header.visibility)
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun pageSwitchRestoresPreviousWindow() {
        PauseTopInsets.refresh()
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        Hooks.gCurrentActivity = other
        PauseTopInsets.refresh()
        assertEquals(0f, header.translationY, 0.1f)
        other.finish()
    }

    @Test fun landscapeRestoresPortraitOffset() {
        PauseTopInsets.refresh()
        activity.resources.configuration.orientation = Configuration.ORIENTATION_LANDSCAPE
        PauseTopInsets.refresh()
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun nonVideoPageIsNotShiftedByOldPauseState() {
        Hooks.frameHolder = null
        PauseTopInsets.refresh()
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun unsupportedVersionLeavesLayoutUntouched() {
        Hooks.gTargetVersionCode = 1L
        PauseTopInsets.refresh()
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun overseaUsesNativeHeaderContract() {
        Hooks.gPkg = "com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode = 74332L
        Hooks.topNames[header] = "top_header_container"
        PauseTopInsets.refresh()
        assertEquals(140f, header.translationY, 0.1f)
    }

    @Test fun taskSnapshotKeepsThePausedHeaderUntilResumeOrWindowHandoff() {
        val before=Hooks.gAppForeground
        try {
            Hooks.gAppForeground=true
            Hooks.gPkg=TargetNames.OVERSEA_PACKAGE
            Hooks.gTargetVersionCode=74332L
            Hooks.topNames[header]="top_header_container"
            PauseTopInsets.refresh()
            assertEquals(140f,header.translationY,0.1f)
            Hooks.gAppForeground=false
            PauseTopInsets.stop(activity)
            Hooks.gUiActive=false
            inset(0,false)
            activity.window.decorView.viewTreeObserver.dispatchOnGlobalLayout()
            PauseTopInsets.refresh()
            assertEquals(140f,header.translationY,0.1f)
            Hooks.gAppForeground=true
            Hooks.gUiActive=true
            activity.window.clearFlags(WindowManager.LayoutParams.FLAG_FULLSCREEN)
            inset(96)
            PauseTopInsets.refresh()
            assertEquals(96f,header.translationY,0.1f)
            Hooks.gAppForeground=false
            Hooks.gCurrentActivity=null
            PauseTopInsets.refresh()
            assertEquals(0f,header.translationY,0.1f)
        } finally {
            Hooks.gAppForeground=before
            Hooks.gUiActive=true
        }
    }

    @Test fun continuousPlaybackTitleMovesWrapperOnly() {
        Hooks.topNames.remove(header)
        header.removeAllViews()
        val title = CommonTitleBar(activity)
        header.addView(title, FrameLayout.LayoutParams(1000, 100))
        title.layout(0, 0, 1000, 100)
        place(119)
        PauseTopInsets.refresh()
        assertEquals(21f, header.translationY, 0.1f)
        assertEquals(0f, title.translationY, 0f)
        assertEquals(0f, content.translationY, 0f)
    }

    @Test fun detachedListenerCannotMoveOldWindowAgain() {
        PauseTopInsets.refresh()
        PauseTopInsets.stop()
        activity.window.decorView.viewTreeObserver.dispatchOnGlobalLayout()
        assertEquals(0f, header.translationY, 0.1f)
    }

    @Test fun pausedOffsetNeverTouchesVideoRenderer() {
        val renderer=android.view.SurfaceView(activity)
        content.addView(renderer, FrameLayout.LayoutParams(1000, 700))
        renderer.layout(0, 600, 1000, 1300)
        PauseTopInsets.refresh()
        assertEquals(140f, header.translationY, 0.1f)
        assertEquals(0f, renderer.translationY, 0f)
        assertEquals(600, renderer.top)
        assertEquals(700, renderer.height)
        assertSame(content,renderer.parent)
    }

    @Test fun pauseSnapshotUsesUnshiftedNativeCoordinate() {
        PauseTopInsets.refresh()
        val native=PauseTopInsets.nativeTranslationY(header)
        assertEquals(0f,native,0f)
        Hooks.gVideoPaused=false
        PauseTopInsets.refresh()
        header.translationY=native
        PauseTopInsets.refresh()
        assertEquals(0f,header.translationY,0f)
    }

    @Test fun creatingWindowDoesNotApplyOffset() {
        NativeStatusBarState.beginCreate()
        try {
            PauseTopInsets.refresh()
            assertEquals(0f, header.translationY, 0.1f)
        } finally {
            NativeStatusBarState.endCreate()
        }
    }
}

@Implements(className = "android.view.ViewRootImpl", isInAndroidSdk = false)
class PauseRootInsetsShadow : org.robolectric.shadows.ShadowViewRootImpl() {
    companion object {
        var insets: WindowInsets = WindowInsets.Builder().build()
    }
    @Implementation
    override fun getWindowInsets(forceConstruct: Boolean): WindowInsets = insets
}
