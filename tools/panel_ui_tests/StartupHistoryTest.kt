package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import android.widget.Switch
import android.widget.TextView
import com.dragon.read.component.shortvideo.impl.videorecod.HistoryInput
import com.dragon.read.component.shortvideo.impl.videorecod.HistoryProvider
import com.dragon.read.component.shortvideo.impl.videorecod.RecordDataManager
import io.github.libxposed.api.XposedInterface
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class StartupHistoryTest {
    private lateinit var activity: Activity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<Activity>
    private lateinit var module: MainHook
    private lateinit var manager: RecordDataManager
    private lateinit var input: HistoryInput

    @Before fun setup() {
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        activity = controller.get()
        Hooks.gPkg = "com.phoenix.read"
        Hooks.gTargetVersionCode = 74767L
        Hooks.gMasterOn = true
        Hooks.gAutoPlayOff = true
        Hooks.gPrefs = activity.getSharedPreferences("startup-history", 0).apply { edit().clear().commit() }
        StartupHistory.enabled = true
        StartupPlaybackBlock.arm()
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", Hooks.gPkg)
        ReflectionHelpers.getStaticField<MutableSet<String>>(StartupHistory::class.java, "installed").clear()
        module = MainHook()
        manager = RecordDataManager()
        input = object : HistoryInput {
            override fun getDataProvider() = object : HistoryProvider {
                override fun getVideoData() = com.dragon.read.component.shortvideo.data.saas.video.SaasVideoData()
            }
        }
        StartupHistory.install(module, manager.javaClass.classLoader, Hooks.gPkg)
    }

    @After fun cleanup() {
        StartupHistory.enabled = false
        Hooks.gAutoPlayOff = false
        Hooks.frameHolder = null
        Hooks.knownRight.clear()
        StartupPlaybackBlock.onUiStopped()
        activity.finish()
    }

    private fun record(play: Boolean, native: () -> Unit = {}) {
        val method = if (play) manager.javaClass.getDeclaredMethod("insertVideoRecordOnPlay", HistoryInput::class.java,
            Boolean::class.javaPrimitiveType, Boolean::class.javaPrimitiveType)
            else manager.javaClass.getDeclaredMethod("insertVideoRecordOnPause", HistoryInput::class.java)
        val args = if (play) listOf(input, false, false) else listOf(input)
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = manager
            override val args: List<Any?> = args
            override fun proceed(): Any? {
                if (play) manager.insertVideoRecordOnPlay(input, false, false) else manager.insertVideoRecordOnPause(input)
                native()
                return null
            }
        })
    }

    private fun releaseByUserTap() {
        val root = FrameLayout(activity)
        activity.setContentView(root)
        root.measure(View.MeasureSpec.makeMeasureSpec(600, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(900, View.MeasureSpec.EXACTLY))
        root.layout(0, 0, 600, 900)
        val holder = FrameHolder(root, CommentVideoIdentity("series", "video", ""))
        Hooks.frameHolder = holder
        Hooks.gCurrentActivity = activity
        Hooks.gCommentDialogShowing = false
        Hooks.knownRight.clear()
        controller.windowFocusChanged(true)
        org.robolectric.Shadows.shadowOf(android.os.Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(32))
        val now = SystemClock.uptimeMillis()
        val rect = android.graphics.Rect()
        assertTrue(root.getGlobalVisibleRect(rect))
        assertTrue(activity.hasWindowFocus())
        for (action in intArrayOf(MotionEvent.ACTION_DOWN, MotionEvent.ACTION_UP)) {
            val event = MotionEvent.obtain(now, now + if (action == MotionEvent.ACTION_UP) 30L else 0L,
                action, rect.exactCenterX(), rect.exactCenterY(), 0)
            StartupPlaybackBlock.recordTouch(activity, event)
            event.recycle()
        }
        assertFalse(StartupPlaybackBlock.holding())
    }

    @Test fun bothNativeWriteEntriesAreBlockedBeforeTheirAsyncWorkCanQueue() {
        assertEquals(2, module.hooks.size)
        var queued = 0
        record(true) { queued++ }
        record(false) { queued++ }
        assertEquals(0, queued)
        assertEquals(0, manager.playWrites)
        assertEquals(0, manager.pauseWrites)
    }

    @Test fun extensionDisabledLeavesBothOriginalCallsUntouched() {
        StartupHistory.enabled = false
        record(true)
        record(false)
        assertEquals(1, manager.playWrites)
        assertEquals(1, manager.pauseWrites)
    }

    @Test fun parentDisabledLeavesOriginalHistoryRecordingEnabled() {
        Hooks.gAutoPlayOff = false
        record(true)
        record(false)
        assertEquals(1, manager.playWrites)
        assertEquals(1, manager.pauseWrites)
    }

    @Test fun masterDisabledNeverSuppressesHistory() {
        Hooks.gMasterOn = false
        record(true)
        assertEquals(1, manager.playWrites)
    }

    @Test fun skipDoesNotDeleteOrRewriteAnyExistingHistory() {
        manager.existing.add("old-video")
        record(true)
        record(false)
        assertEquals(listOf("old-video"), manager.existing)
    }

    @Test fun disableDoesNotReplayBufferedWrites() {
        record(true)
        record(false)
        StartupHistory.enabled = false
        assertEquals(0, manager.playWrites)
        assertEquals(0, manager.pauseWrites)
        record(true)
        assertEquals(1, manager.playWrites)
    }

    @Test fun manualPlayReleasesStartupGateAndRestoresPlayAndPauseHistoryWrites() {
        record(true)
        releaseByUserTap()
        record(true)
        record(false)
        assertEquals(1, manager.playWrites)
        assertEquals(1, manager.pauseWrites)
    }

    @Test fun ordinaryPauseAfterUserPlayIsNotTreatedAsStartupPause() {
        releaseByUserTap()
        Hooks.gVideoPaused = true
        record(false)
        assertEquals(1, manager.pauseWrites)
    }

    @Test fun auxiliaryProcessCannotInstallHistoryHooks() {
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", Hooks.gPkg + ":download")
        val other = MainHook()
        StartupHistory.install(other, manager.javaClass.classLoader, Hooks.gPkg)
        assertTrue(other.hooks.isEmpty())
    }

    @Test fun unsupportedVersionDoesNotApplyCurrentVersionHistoryPolicy() {
        Hooks.gTargetVersionCode = 74768L
        record(true)
        record(false)
        assertEquals(1, manager.playWrites)
        assertEquals(1, manager.pauseWrites)
    }

    @Test fun savedExtensionDefaultsOffWhenNoPreferenceWasWritten() {
        StartupHistory.enabled = false
        assertFalse(Hooks.gPrefs!!.getBoolean(StartupHistory.PREF, false))
        assertFalse(StartupHistory.suppress())
    }

    @Test fun newStartupArmBlocksAgainWithoutRemovingEarlierWrittenHistory() {
        releaseByUserTap()
        record(true)
        StartupPlaybackBlock.arm()
        record(false)
        assertEquals(1, manager.playWrites)
        assertEquals(0, manager.pauseWrites)
    }

    @Test fun repeatedInstallDoesNotDuplicateHooks() {
        StartupHistory.install(module, manager.javaClass.classLoader, Hooks.gPkg)
        assertEquals(2, module.hooks.size)
    }

    @Test fun overseasPackageUsesSameCheckedNativeHistoryContract() {
        Hooks.gPkg = "com.phoenix.read.oversea.gp"
        Hooks.gTargetVersionCode = 74332L
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", Hooks.gPkg)
        val other = MainHook()
        StartupHistory.install(other, manager.javaClass.classLoader, Hooks.gPkg)
        assertEquals(2, other.hooks.size)
    }

    private fun descendants(root: View): List<View> = listOf(root) + if (root is ViewGroup)
        (0 until root.childCount).flatMap { descendants(root.getChildAt(it)) } else emptyList()

    @Test fun settingChangeWhileHeldImmediatelyRestoresNativeRecordingWithoutRestart() {
        record(true)
        StartupHistory.enabled = false
        record(true)
        StartupHistory.enabled = true
        record(false)
        assertEquals(1, manager.playWrites)
        assertEquals(0, manager.pauseWrites)
    }

    @Test fun expansionSwitchPersistsWithoutEnablingParentOrTouchingRecords() {
        StartupHistory.enabled = false
        Hooks.gAutoPlayOff = false
        StartupPlaybackEditor.show(activity, Hooks.panelPalette(activity))
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        val toggle = views.filterIsInstance<Switch>().single()
        assertFalse(toggle.isChecked)
        toggle.isChecked = true
        assertTrue(StartupHistory.enabled)
        assertTrue(Hooks.gPrefs!!.getBoolean(StartupHistory.PREF, false))
        assertFalse(Hooks.gAutoPlayOff)
        assertTrue(views.filterIsInstance<TextView>().any { it.text.contains("不删除原有记录") })
        toggle.isChecked = false
        assertFalse(Hooks.gPrefs!!.getBoolean(StartupHistory.PREF, true))
    }
}
