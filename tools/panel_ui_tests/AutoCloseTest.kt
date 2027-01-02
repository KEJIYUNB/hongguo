package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.app.Dialog
import android.app.Instrumentation
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.RadioButton
import android.widget.RadioGroup
import android.widget.TextView
import io.github.libxposed.api.XposedInterface
import java.time.Duration
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.shadows.ShadowProcess
import org.robolectric.shadows.ShadowToast
import org.robolectric.util.ReflectionHelpers
import xyz.kejiyu.hongguo.MainHook

class ShortSeriesTestActivity : Activity()

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class AutoCloseTest {
    private lateinit var activity: Activity
    private lateinit var module: MainHook

    @Before fun setup() {
        AutoClose.stop()
        ShadowProcess.clearKilledProcesses()
        ShadowToast.reset()
        activity = Robolectric.buildActivity(ShortSeriesTestActivity::class.java).setup().windowFocusChanged(true).get()
        Hooks.gPkg = activity.packageName
        Hooks.gCurrentActivity = activity
        Hooks.gMasterOn = true
        Hooks.gPrefs = activity.getSharedPreferences("auto-close-test", 0).apply { edit().clear().commit() }
        AutoCloseStore.load(Hooks.gPrefs!!)
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", Hooks.gPkg)
        module = MainHook()
    }

    @After fun cleanup() {
        AutoClose.stop()
        Hooks.gMasterOn = false
        Hooks.gCurrentActivity = null
        activity.finish()
    }

    private fun waitMinutes(minutes: Long) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMinutes(minutes)) }
    private fun killed(): Boolean = ShadowProcess.wasKilled(android.os.Process.myPid())
    private fun install() { AutoClose.install(module) }
    private fun enabled(timed: Boolean, minutes: Int = 1) {
        AutoCloseStore.setMinutes(Hooks.gPrefs, timed, minutes)
        AutoCloseStore.setEnabled(Hooks.gPrefs, timed, true)
    }
    private fun invoke(type: Class<*>, name: String, owner: Any, args: List<Any?>, parameters: Array<Class<*>>, original: () -> Any? = { null }): Any? {
        val hook = module.hooks.getValue(type.getDeclaredMethod(name, *parameters))
        return hook.intercept(object : XposedInterface.Chain {
            override val thisObject = owner
            override val args = args
            override fun proceed(): Any? = original()
        })
    }
    private fun touch(owner: Any, action: Int) {
        val event = MotionEvent.obtain(SystemClock.uptimeMillis(), SystemClock.uptimeMillis(), action, 10f, 10f, 0)
        try {
            val root = when (owner) { is Activity -> owner.window.decorView; is Dialog -> owner.window!!.decorView; else -> owner }
            invoke(View::class.java, "dispatchPointerEvent", root, listOf(event), arrayOf(MotionEvent::class.java))
        } finally { event.recycle() }
    }
    private fun descendants(root: View): List<View> = listOf(root) + if (root is ViewGroup)
        (0 until root.childCount).flatMap { descendants(root.getChildAt(it)) } else emptyList()

    private fun seconds(value: Long) { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(value)) }
    private fun reminderShows(): Int = AutoCloseBar.shows
    private fun reminderBar(): View? = activity.window.decorView.findViewWithTag(AutoCloseBar.TAG)
    private fun reminderText(): String? = activity.window.decorView
        .findViewWithTag<TextView>(AutoCloseBar.TEXT_TAG)?.text?.toString()
    private fun reminderAction(tag: String): TextView = activity.window.decorView.findViewWithTag(tag)
    private fun showWindow(dialog: Dialog) {
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        val root = dialog.window!!.decorView
        val attach: Any = ReflectionHelpers.getField(root, "mAttachInfo")
        ReflectionHelpers.setField(attach, "mWindowVisibility", View.VISIBLE)
        ReflectionHelpers.setField(attach, "mHasWindowFocus", true)
        root.dispatchWindowVisibilityChanged(View.VISIBLE)
        root.dispatchWindowFocusChanged(true)
    }
    private fun reminderEditor(timed: Boolean): Dialog {
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), timed) {}
        descendants(ShadowDialog.getLatestDialog().window!!.decorView)
            .single { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_MENU" }.performClick()
        return ShadowDialog.getLatestDialog()
    }

    @Test fun minuteValidationRejectsMalformedAndOutOfRangeValues() {
        for (bad in listOf("", " ", "0", "-1", "+2", "1.5", "1e3", "1441", "2147483648", "9".repeat(30))) {
            assertNull(bad, AutoClosePolicy.parseMinutes(bad))
        }
        assertEquals(1, AutoClosePolicy.parseMinutes("1"))
        assertEquals(30, AutoClosePolicy.parseMinutes(" 30 "))
        assertEquals(1440, AutoClosePolicy.parseMinutes("1440"))
        assertEquals(30, AutoClosePolicy.normalize(-1))
    }

    @Test fun stateDefaultsDoNotScheduleOrExpire() {
        val state = AutoCloseState()
        assertNull(state.delay(100))
        assertNull(state.due(Long.MAX_VALUE))
    }

    @Test fun timedDeadlineIsExactAndNotResetByTouchOrSameConfiguration() {
        val state = AutoCloseState()
        state.configure(true, true, 1, false, 1, 100)
        state.touch(30_000)
        state.configure(true, true, 1, false, 1, 50_000)
        assertNull(state.due(60_099))
        assertEquals(AutoCloseReason.TIMED, state.due(60_100))
    }

    @Test fun idleResetsButAStaleTouchCannotSuspendItsDeadline() {
        val state = AutoCloseState()
        state.configure(true, false, 1, true, 1, 0)
        state.touch(50_000)
        assertNull(state.due(60_000))
        assertEquals(AutoCloseReason.IDLE, state.due(110_000))
        assertEquals(0L, state.delay(110_000))
        assertEquals(AutoCloseReason.IDLE, state.due(110_000))
    }

    @Test fun earliestDeadlineWinsAndChangingOneDoesNotRestartTheOther() {
        val state = AutoCloseState()
        state.configure(true, true, 2, true, 1, 0)
        assertEquals(60_000L, state.delay(0))
        state.configure(true, true, 3, true, 1, 30_000)
        assertEquals(AutoCloseReason.IDLE, state.due(60_000))
        state.touch(60_000)
        state.configure(true, false, 3, true, 1, 70_000)
        assertEquals(50_000L, state.delay(70_000))
    }

    @Test fun masterOffClearsDeadlinesAndReenableStartsFresh() {
        val state = AutoCloseState()
        state.configure(true, true, 1, true, 1, 0)
        state.configure(false, true, 1, true, 1, 30_000)
        assertNull(state.delay(120_000))
        state.configure(true, true, 1, true, 1, 120_000)
        assertNull(state.due(179_999))
        assertEquals(AutoCloseReason.TIMED, state.due(180_000))
    }

    @Test fun explicitSaveRestartsOnlySelectedTimerAndClearStartsFresh() {
        val state = AutoCloseState()
        state.configure(true, true, 2, true, 1, 0)
        state.restart(true, 50_000)
        assertEquals(AutoCloseReason.IDLE, state.due(60_000))
        state.restart(false, 60_000)
        assertEquals(60_000L, state.delay(60_000))
        state.clear()
        state.configure(true, true, 1, false, 1, 200_000)
        assertNull(state.due(259_999))
        assertEquals(AutoCloseReason.TIMED, state.due(260_000))
    }

    @Test fun stateUsesElapsedTimeAcrossLargeGapsAndMinuteMultiplicationDoesNotOverflow() {
        val state = AutoCloseState()
        val now = Int.MAX_VALUE.toLong() * 2000
        state.configure(true, true, 1440, false, 1, now)
        assertEquals(86_400_000L, state.delay(now))
        assertEquals(AutoCloseReason.TIMED, state.due(now + 100_000_000))
    }

    @Test fun settingsDefaultOffAndPersistSeparatelyWithoutTouchingOtherPreferences() {
        assertFalse(AutoCloseStore.timedEnabled)
        assertFalse(AutoCloseStore.idleEnabled)
        assertEquals(30, AutoCloseStore.minutes(true))
        Hooks.gPrefs!!.edit().putBoolean("existing-feature", true).commit()
        enabled(true, 15)
        enabled(false, 120)
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertTrue(AutoCloseStore.timedEnabled)
        assertTrue(AutoCloseStore.idleEnabled)
        assertEquals(15, AutoCloseStore.minutes(true))
        assertEquals(120, AutoCloseStore.minutes(false))
        assertTrue(Hooks.gPrefs!!.getBoolean("existing-feature", false))
    }

    @Test fun corruptedMinuteRangeFallsBackWithoutEnablingFeatures() {
        Hooks.gPrefs!!.edit().putInt(AutoCloseStore.TIMED_MINUTES, 0).putInt(AutoCloseStore.IDLE_MINUTES, 1441).commit()
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(30, AutoCloseStore.minutes(true))
        assertEquals(30, AutoCloseStore.minutes(false))
        assertFalse(AutoCloseStore.timedEnabled)
    }

    @Test fun installerUsesOnlyFrameworkHooksAndAvoidsDuplicateInstallation() {
        install()
        val count = module.hooks.size
        assertEquals(7, count)
        assertTrue(module.hooks.keys.all { it.declaringClass.name.startsWith("android.") })
        install()
        assertEquals(count, module.hooks.size)
        waitMinutes(2)
        assertFalse(killed())
    }

    @Test fun auxiliaryProcessDoesNotInstallOrClose() {
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", Hooks.gPkg + ":download")
        enabled(true)
        install()
        assertTrue(module.hooks.isEmpty())
        waitMinutes(2)
        assertFalse(killed())
    }

    @Test fun timedCloseKillsOwnProcessAtDeadlineEvenWhenTouching() {
        install()
        enabled(true)
        enabled(false, 2)
        touch(activity, MotionEvent.ACTION_DOWN)
        waitMinutes(1)
        assertTrue(killed())
        assertTrue(activity.isFinishing)
        assertTrue(AutoCloseStore.timedEnabled)
    }

    @Test fun idleTouchPreservesOriginalDispatchAndResetsDeadline() {
        install()
        enabled(false)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        var calls = 0
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 0f, 0f, 0)
        val result = invoke(View::class.java, "dispatchPointerEvent", activity.window.decorView, listOf(event), arrayOf(MotionEvent::class.java)) { calls++; true }
        event.recycle()
        assertEquals(true, result)
        assertEquals(1, calls)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        assertFalse(killed())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun missingDialogUpEventCannotSuspendIdleForever() {
        install()
        enabled(false)
        touch(Dialog(activity), MotionEvent.ACTION_DOWN)
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun closingHeldDialogDoesNotLeaveIdleSuspended() {
        install()
        enabled(false)
        val dialog = Dialog(activity)
        touch(dialog, MotionEvent.ACTION_DOWN)
        invoke(View::class.java, "dispatchDetachedFromWindow", dialog.window!!.decorView, emptyList(), emptyArray())
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun masterDisableCancelsQueuedCloseImmediately() {
        install()
        enabled(true)
        enabled(false)
        Hooks.gMasterOn = false
        AutoClose.refresh()
        waitMinutes(2)
        assertFalse(killed())
        Hooks.gMasterOn = true
        AutoClose.refresh()
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun independentDisableAndTimeSaveCancelStaleCallbacks() {
        install()
        enabled(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        AutoCloseStore.setMinutes(Hooks.gPrefs, true, 2)
        waitMinutes(1)
        assertFalse(killed())
        AutoCloseStore.setEnabled(Hooks.gPrefs, true, false)
        waitMinutes(2)
        assertFalse(killed())
    }

    @Test fun resumeDoesNotResetCountdownButChecksOverdueElapsedDeadline() {
        install()
        enabled(true)
        val method = Instrumentation::class.java.getDeclaredMethod("callActivityOnResume", Activity::class.java)
        val main = Shadows.shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofSeconds(40))
        invoke(Instrumentation::class.java, method.name, Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        main.idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun pauseReleasesHeldTouchAndPausesIdleCountdown() {
        install()
        enabled(false)
        touch(activity, MotionEvent.ACTION_DOWN)
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(5)
        assertFalse(killed())
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun timedCountdownPausesInBackgroundAndResumesWithRemainingTime() {
        install()
        enabled(true)
        val main = Shadows.shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofSeconds(40))
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(5)
        assertFalse("后台停留不能触发定时关闭", killed())
        assertTrue(AutoClose.status(true).contains("已暂停"))
        assertTrue(AutoClose.status(true).contains("0 分 20 秒"))
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        main.idleFor(Duration.ofSeconds(19))
        assertFalse(killed())
        main.idleFor(Duration.ofSeconds(1))
        assertTrue(killed())
    }

    @Test fun newSessionRestartsCountdownInsteadOfReusingPreviousDeadline() {
        install()
        enabled(true)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        AutoClose.stop()
        AutoCloseStore.load(Hooks.gPrefs!!)
        install()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        assertFalse(killed())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun deepSleepDoesNotExtendTimedDeadlineAndResumeChecksImmediately() {
        install()
        enabled(true)
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofMinutes(2))
        assertFalse(killed())
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        assertTrue(killed())
    }

    @Test fun popupRootWithMissingUpStillExpiresAtIdleDeadline() {
        install()
        enabled(false)
        touch(android.widget.FrameLayout(activity), MotionEvent.ACTION_DOWN)
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun backgroundTransitionClearsDialogHeldTouchesAndPausesCountdown() {
        install()
        enabled(false)
        touch(Dialog(activity), MotionEvent.ACTION_DOWN)
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(2)
        assertFalse(killed())
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun interactionDoesNotInstallAnyPerChildDispatchHook() {
        install()
        assertTrue(module.hooks.keys.any { it.declaringClass == View::class.java && it.name == "dispatchPointerEvent" })
        assertTrue(module.hooks.keys.filter { it.name == "dispatchTouchEvent" }.all {
            it.declaringClass == Activity::class.java || it.declaringClass == Dialog::class.java
        })
        assertFalse(module.hooks.keys.any { it.declaringClass == View::class.java && it.name == "dispatchTouchEvent" || it.name == "onDraw" })
    }

    @Test fun applicationContextPreparesSavedTimerButWaitsForForegroundActivity() {
        Hooks.gCurrentActivity = null
        enabled(true)
        install()
        assertTrue(AutoClose.status(true).contains("未启动"))
        AutoClose.bind(activity.applicationContext)
        assertTrue(AutoClose.status(true).contains("已暂停"))
        waitMinutes(5)
        assertFalse(killed())
        AutoClose.bind(activity)
        assertTrue(AutoClose.status(true).contains("1 分 0 秒"))
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun openingPanelCanBindCurrentActivityAfterEarlierInitializationWasMissed() {
        Hooks.gCurrentActivity = null
        enabled(true)
        install()
        assertTrue(AutoClose.status(true).contains("等待"))
        AutoClose.bind(activity)
        waitMinutes(1)
        assertTrue(killed())
        assertTrue(activity.isFinishing)
    }

    @Test fun applicationCallbacksStartTimerWhenInstrumentationHookWasNotCalled() {
        Hooks.gCurrentActivity = null
        install()
        AutoClose.bind(activity.applicationContext)
        enabled(false)
        waitMinutes(2)
        assertFalse(killed())
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        waitMinutes(1)
        assertTrue(killed())
        assertTrue(other.isFinishing)
    }

    @Test fun installWithUnavailableProcessNameCanRecoverAfterContextBecomesReady() {
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", null)
        install()
        assertTrue(module.hooks.isEmpty())
        enabled(true)
        assertTrue(AutoClose.status(true).contains("未启动"))
        ReflectionHelpers.setField(bound, "processName", Hooks.gPkg)
        AutoClose.bind(activity)
        assertEquals(7, module.hooks.size)
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun backgroundApplicationBindDoesNotResetExistingCountdown() {
        enabled(true)
        AutoClose.bind(activity.applicationContext)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        AutoClose.bind(activity.applicationContext)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun runtimeDoesNotDependOnSuccessfulHookInstallationToScheduleClose() {
        Hooks.gCurrentActivity = null
        enabled(true)
        AutoClose.bind(activity)
        assertTrue(module.hooks.isEmpty())
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun lifecycleCallbacksReachNewActivityWithoutAnInstrumentationInvocation() {
        Hooks.gCurrentActivity = null
        AutoClose.bind(activity.applicationContext)
        enabled(true)
        val other = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true).get()
        waitMinutes(1)
        assertTrue(killed())
        assertTrue(other.isFinishing)
    }

    @Test fun activityFallbackDispatchHandlesMissingWindowRootHook() {
        install()
        enabled(false)
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 0f, 0f, 0)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        var calls = 0
        val result = invoke(Activity::class.java, "dispatchTouchEvent", activity, listOf(event), arrayOf(MotionEvent::class.java)) {
            calls++
            true
        }
        event.recycle()
        assertEquals(true, result)
        assertEquals(1, calls)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        assertFalse(killed())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun rootAndActivityFallbackShareOneTouchOwnerAndDoNotLeaveStaleHold() {
        install()
        enabled(false)
        val root = activity.window.decorView
        fun dispatch(type: Class<*>, owner: Any, action: Int, original: () -> Any?) {
            val event = MotionEvent.obtain(0, 0, action, 0f, 0f, 0)
            try { invoke(type, if (type == View::class.java) "dispatchPointerEvent" else "dispatchTouchEvent",
                owner, listOf(event), arrayOf(MotionEvent::class.java), original) } finally { event.recycle() }
        }
        dispatch(View::class.java, root, MotionEvent.ACTION_DOWN) {
            dispatch(Activity::class.java, activity, MotionEvent.ACTION_DOWN) { true }
            true
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        assertFalse(killed())
        dispatch(Activity::class.java, activity, MotionEvent.ACTION_UP) { true }
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun dialogFallbackTouchResetsDeadlineAndPreservesReturnValue() {
        install()
        enabled(false)
        val dialog = Dialog(activity)
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 0f, 0f, 0)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        val result = invoke(Dialog::class.java, "dispatchTouchEvent", dialog, listOf(event), arrayOf(MotionEvent::class.java)) { false }
        event.recycle()
        assertEquals(false, result)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        assertFalse(killed())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun statusClearlyDistinguishesOffMasterDisabledAndArmedTimer() {
        assertEquals("未开启", AutoClose.status(true))
        install()
        Hooks.gMasterOn = false
        enabled(true)
        assertTrue(AutoClose.status(true).contains("总开关已关闭"))
        Hooks.gMasterOn = true
        AutoClose.refresh()
        assertTrue(AutoClose.status(true).contains("计时中"))
        assertTrue(AutoClose.status(true).contains("1 分 0 秒"))
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(AutoClose.status(true).contains("0 分 40 秒"))
    }

    @Test fun editorCountdownUpdatesEachSecondWhileOpen() {
        install()
        enabled(true)
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) {}
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        val status = views.filterIsInstance<TextView>().single { it.text.startsWith("当前状态：") }
        showWindow(ShadowDialog.getLatestDialog())
        assertTrue(status.text.contains("1 分 0 秒"))
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(2))
        assertTrue("设置页打开时应实时减少剩余秒数", status.text.contains("0 分 58 秒"))
    }

    @Test fun idleEditorLiveCountdownShowsTouchResetAndBackgroundPause() {
        install()
        enabled(false)
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), false) {}
        val dialog = ShadowDialog.getLatestDialog()
        showWindow(dialog)
        val status = descendants(dialog.window!!.decorView).filterIsInstance<AutoCloseStatusText>().single()
        seconds(40)
        assertTrue(status.text.contains("0 分 20 秒"))
        touch(activity, MotionEvent.ACTION_UP)
        seconds(2)
        assertTrue(status.text.contains("0 分 58 秒"))
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        dialog.window!!.decorView.dispatchWindowFocusChanged(false)
        waitMinutes(2)
        assertFalse(killed())
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        showWindow(dialog)
        assertTrue(status.text.contains("0 分 58 秒"))
        seconds(2)
        assertTrue(status.text.contains("0 分 56 秒"))
    }

    @Test fun timerSettingsScreenBindsAndDisplaysRuntimeStatusRatherThanOnlySavedToggle() {
        Hooks.gCurrentActivity = null
        enabled(true)
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) {}
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        assertTrue(views.filterIsInstance<TextView>().any { it.text.contains("当前状态：计时中") })
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun rejectedFrameworkHooksStillAllowTimerAndLaterSuccessfulRetry() {
        module.rejected.addAll(listOf("callActivityOnResume", "dispatchPointerEvent"))
        install()
        assertEquals(5, module.hooks.size)
        enabled(true)
        module.rejected.clear()
        AutoClose.bind(activity)
        assertEquals(7, module.hooks.size)
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun allFailedHookRegistrationsDoNotBlockClosingAfterContextBind() {
        Hooks.gCurrentActivity = null
        module.rejected.addAll(listOf("callActivityOnResume", "callActivityOnPause", "callActivityOnDestroy",
            "dispatchPointerEvent", "dispatchTouchEvent", "dispatchDetachedFromWindow"))
        install()
        enabled(true)
        AutoClose.bind(activity)
        assertTrue(module.hooks.isEmpty())
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun frameworkVerifiedProcessSurvivesUnreliableApplicationProcessName() {
        val bound: Any = ReflectionHelpers.getField(RuntimeEnvironment.getActivityThread(), "mBoundApplication")
        ReflectionHelpers.setField(bound, "processName", null)
        AutoClose.install(module, Hooks.gPkg, Hooks.gPkg)
        enabled(true)
        assertEquals(7, module.hooks.size)
        assertTrue(AutoClose.status(true).contains("计时中"))
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun frameworkAuxiliaryProcessCannotBeDisguisedByApplicationProcessName() {
        AutoClose.install(module, Hooks.gPkg, Hooks.gPkg + ":download")
        enabled(true)
        AutoClose.bind(activity)
        assertTrue(module.hooks.isEmpty())
        waitMinutes(2)
        assertFalse(killed())
    }

    @Test fun rejectedRootHookDoesNotDisableActivityFallbackOrOrdinaryEventResult() {
        module.rejected.add("dispatchPointerEvent")
        install()
        enabled(false)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        val event = MotionEvent.obtain(0, 0, MotionEvent.ACTION_UP, 0f, 0f, 0)
        assertEquals(true, invoke(Activity::class.java, "dispatchTouchEvent", activity,
            listOf(event), arrayOf(MotionEvent::class.java)) { true })
        event.recycle()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        assertFalse(killed())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun orphanMoveEventsDoNotKeepPhoneAliveWithoutATouchDown() {
        install()
        enabled(false)
        for (i in 1..3) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15))
            touch(activity, MotionEvent.ACTION_MOVE)
        }
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(15))
        assertTrue(killed())
    }

    @Test fun continuousRealGestureEventsResetIdleRatherThanFreezingIt() {
        install()
        enabled(false)
        val downTime = SystemClock.uptimeMillis()
        touch(activity, MotionEvent.ACTION_DOWN)
        for (i in 1..4) {
            Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
            val event = MotionEvent.obtain(downTime, SystemClock.uptimeMillis(), MotionEvent.ACTION_MOVE, 10f, 10f, 0)
            invoke(View::class.java, "dispatchPointerEvent", activity.window.decorView, listOf(event), arrayOf(MotionEvent::class.java))
            event.recycle()
            assertFalse(killed())
        }
        waitMinutes(1)
        assertTrue(killed())
    }

    @Test fun detachAndResumeAreNotTouchesAndDoNotExtendIdleDeadline() {
        install()
        enabled(false)
        touch(activity, MotionEvent.ACTION_DOWN)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(40))
        invoke(View::class.java, "dispatchDetachedFromWindow", activity.window.decorView, emptyList(), emptyArray())
        AutoClose.refresh(activity)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
    }

    @Test fun editorPresetsAreDraftAndCancelDoesNotSaveOrEnable() {
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) { fail("cancel must not save") }
        val dialog = ShadowDialog.getLatestDialog()
        val views = descendants(dialog.window!!.decorView)
        val input = views.filterIsInstance<EditText>().single()
        views.filterIsInstance<TextView>().single { it.text.toString() == "60 分" }.performClick()
        assertEquals("60", input.text.toString())
        assertEquals(30, AutoCloseStore.minutes(true))
        views.filterIsInstance<TextView>().single { it.text.toString() == "取消" }.performClick()
        assertEquals(30, AutoCloseStore.minutes(true))
        assertFalse(AutoCloseStore.timedEnabled)
    }

    @Test fun editorInvalidInputStaysOpenAndSavePersistsOnlySelectedTimer() {
        var saved = 0
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), false) { saved++ }
        val dialog = ShadowDialog.getLatestDialog()
        val views = descendants(dialog.window!!.decorView)
        val input = views.filterIsInstance<EditText>().single()
        val save = views.filterIsInstance<TextView>().single { it.text.toString() == "保存设置" }
        assertTrue(views.filterIsInstance<TextView>().any { it.labelFor == input.id && it.text.contains("分钟") })
        assertTrue(input.minimumHeight >= Hooks.dp(activity, 48f))
        for (bad in listOf("", "0", "1441", "999999999999999")) {
            input.setText(bad)
            save.performClick()
            assertNotNull(input.error)
            assertEquals(0, saved)
            assertTrue(dialog.isShowing)
        }
        input.setText("45")
        save.performClick()
        assertEquals(1, saved)
        assertEquals(45, AutoCloseStore.minutes(false))
        assertEquals(30, AutoCloseStore.minutes(true))
        assertFalse(AutoCloseStore.idleEnabled)
    }
    @Test fun pausedStatePreservesBothTimersAndDoesNotScheduleOrAcceptTouches() {
        val state = AutoCloseState()
        state.configure(true, true, 2, true, 1, 0)
        state.setForeground(false, 40_000)
        state.touch(500_000)
        assertNull(state.delay(500_000))
        assertNull(state.due(500_000))
        assertEquals(80_000L, state.remaining(true, 500_000))
        assertEquals(20_000L, state.remaining(false, 500_000))
        state.setForeground(true, 600_000)
        assertEquals(20_000L, state.delay(600_000))
        assertNull(state.due(619_999))
        assertEquals(AutoCloseReason.IDLE, state.due(620_000))
    }

    @Test fun repeatedLifecycleSignalsDoNotDoubleCountBackgroundTime() {
        val state = AutoCloseState()
        state.configure(true, true, 1, false, 1, 0)
        state.setForeground(false, 10_000)
        state.setForeground(false, 20_000)
        state.setForeground(true, 100_000)
        state.setForeground(true, 120_000)
        state.setForeground(false, 130_000)
        state.setForeground(true, 200_000)
        assertEquals(20_000L, state.remaining(true, 200_000))
        assertEquals(AutoCloseReason.TIMED, state.due(220_000))
    }

    @Test fun saveAndEnableInBackgroundStartFullDurationOnlyOnReturn() {
        val state = AutoCloseState()
        state.setForeground(false, 0)
        state.configure(true, true, 1, false, 1, 300_000)
        state.restart(true, 400_000)
        assertEquals(60_000L, state.remaining(true, 500_000))
        state.setForeground(true, 600_000)
        assertNull(state.due(659_999))
        assertEquals(AutoCloseReason.TIMED, state.due(660_000))
    }

    @Test fun callbackOnlyBackgroundAndScreenOffTimeAreExcluded() {
        AutoClose.bind(activity.applicationContext)
        val controller = Robolectric.buildActivity(Activity::class.java).setup()
        Hooks.gCurrentActivity = null
        enabled(true)
        val main = Shadows.shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofSeconds(40))
        controller.pause().stop()
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofHours(1))
        waitMinutes(5)
        assertFalse(killed())
        assertTrue(AutoClose.status(true).contains("0 分 20 秒"))
        controller.start().resume()
        main.idleFor(Duration.ofSeconds(19))
        assertFalse(killed())
        main.idleFor(Duration.ofSeconds(1))
        assertTrue(killed())
    }

    @Test fun anotherResumedHostActivityKeepsCountdownRunning() {
        install()
        enabled(true)
        val other = Robolectric.buildActivity(Activity::class.java).setup().get()
        val main = Shadows.shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofSeconds(40))
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        main.idleFor(Duration.ofSeconds(20))
        assertTrue(killed())
        assertTrue(other.isFinishing)
    }

    @Test fun staleCurrentActivityAndBackgroundBindCannotRestartPausedCountdown() {
        install()
        enabled(true)
        val main = Shadows.shadowOf(Looper.getMainLooper())
        main.idleFor(Duration.ofSeconds(40))
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        AutoClose.bind(activity)
        AutoClose.bind(activity.applicationContext)
        AutoClose.refresh()
        waitMinutes(5)
        assertFalse(killed())
        assertTrue(AutoClose.status(true).contains("已暂停"))
        assertTrue(AutoClose.status(true).contains("0 分 20 秒"))
    }

    @Test fun closeActionsPersistSeparatelyAndUnknownValuesKeepExistingDefault() {
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(true))
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(false))
        AutoCloseStore.setMinutes(Hooks.gPrefs, true, 15, AutoCloseAction.HOME)
        AutoCloseStore.setMinutes(Hooks.gPrefs, false, 60, AutoCloseAction.KILL_PROCESS)
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(AutoCloseAction.HOME, AutoCloseStore.action(true))
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(false))
        Hooks.gPrefs!!.edit().putString(AutoCloseStore.TIMED_ACTION, "invalid").commit()
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(true))
    }

    @Test fun homeActionPreservesProcessAndTaskAndStartsOnlyOneHomeIntent() {
        install()
        AutoCloseStore.setMinutes(Hooks.gPrefs, true, 1, AutoCloseAction.HOME)
        AutoCloseStore.setEnabled(Hooks.gPrefs, true, true)
        waitMinutes(1)
        assertFalse(killed())
        assertFalse(activity.isFinishing)
        val app = Shadows.shadowOf(activity.application)
        val intent = app.nextStartedActivity
        assertNotNull(intent)
        assertEquals(Intent.ACTION_MAIN, intent.action)
        assertTrue(intent.hasCategory(Intent.CATEGORY_HOME))
        assertTrue(intent.flags and Intent.FLAG_ACTIVITY_NEW_TASK != 0)
        AutoClose.refresh()
        AutoClose.bind(activity.applicationContext)
        waitMinutes(5)
        assertNull(app.nextStartedActivity)
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(59))
        assertNull(app.nextStartedActivity)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(1))
        assertNotNull(app.nextStartedActivity)
        assertFalse(killed())
    }

    @Test fun earliestConditionUsesItsOwnAction() {
        install()
        AutoCloseStore.setMinutes(Hooks.gPrefs, true, 2, AutoCloseAction.KILL_PROCESS)
        AutoCloseStore.setMinutes(Hooks.gPrefs, false, 1, AutoCloseAction.HOME)
        AutoCloseStore.setEnabled(Hooks.gPrefs, true, true)
        AutoCloseStore.setEnabled(Hooks.gPrefs, false, true)
        waitMinutes(1)
        assertNotNull(Shadows.shadowOf(activity.application).nextStartedActivity)
        assertFalse(killed())
        waitMinutes(2)
        assertFalse(killed())
    }

    @Test fun delayedCheckUsesTheFirstExpiredConditionAndItsAction() {
        install()
        AutoCloseStore.setMinutes(Hooks.gPrefs, true, 2, AutoCloseAction.KILL_PROCESS)
        AutoCloseStore.setMinutes(Hooks.gPrefs, false, 1, AutoCloseAction.HOME)
        AutoCloseStore.setEnabled(Hooks.gPrefs, true, true)
        AutoCloseStore.setEnabled(Hooks.gPrefs, false, true)
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofMinutes(3))
        AutoClose.refresh()
        assertFalse(killed())
        assertNotNull(Shadows.shadowOf(activity.application).nextStartedActivity)
    }

    @Test fun actionSelectionIsExclusiveAndCancelDoesNotSaveDraft() {
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) { fail("cancel must not save") }
        val dialog = ShadowDialog.getLatestDialog()
        val views = descendants(dialog.window!!.decorView)
        val choices = views.filterIsInstance<RadioButton>().filter { it.tag in AutoCloseAction.entries.map { action -> action.value } }
        assertEquals(2, choices.size)
        val pauseChoices = views.filterIsInstance<RadioButton>().filter { it.tag in AutoClosePauseMode.entries.map { mode -> mode.value } }
        assertEquals(3, pauseChoices.size)
        val kill = choices.single { it.tag == AutoCloseAction.KILL_PROCESS.value }
        val home = choices.single { it.tag == AutoCloseAction.HOME.value }
        assertTrue(kill.isChecked)
        assertTrue(choices.all { it.minimumHeight >= Hooks.dp(activity, 48f) })
        home.performClick()
        assertTrue(home.isChecked)
        assertFalse(kill.isChecked)
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(true))
        views.filterIsInstance<TextView>().single { it.text == "取消" }.performClick()
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(true))
    }

    @Test fun editorSavesAndRestoresSelectedActionWithoutEnablingTimer() {
        var saved = 0
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) { saved++ }
        var views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        views.filterIsInstance<RadioButton>().single { it.tag == AutoCloseAction.HOME.value }.performClick()
        views.filterIsInstance<EditText>().single().setText("45")
        views.filterIsInstance<TextView>().single { it.text == "保存设置" }.performClick()
        assertEquals(1, saved)
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(45, AutoCloseStore.minutes(true))
        assertEquals(AutoCloseAction.HOME, AutoCloseStore.action(true))
        assertFalse(AutoCloseStore.timedEnabled)
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(false))
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) {}
        views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        val group = views.filterIsInstance<RadioGroup>().single { it.tag == "KEJIYU_AUTO_CLOSE_ACTION" }
        val checked = group.findViewById<RadioButton>(group.checkedRadioButtonId)
        assertEquals(AutoCloseAction.HOME.value, checked.tag)
    }

    @Test fun endStyleAndPauseModeDefaultsPersistIndependently() {
        assertEquals(AutoCloseEndStyle.TOAST, AutoCloseStore.endStyle(true))
        assertEquals(AutoCloseEndStyle.TOAST, AutoCloseStore.endStyle(false))
        assertEquals(AutoClosePauseMode.NONE, AutoCloseStore.pauseMode(true))
        assertEquals(AutoClosePauseMode.NONE, AutoCloseStore.pauseMode(false))
        assertEquals("不暂停视频", AutoCloseStore.pauseMode(true).title)
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        AutoCloseStore.setPauseMode(Hooks.gPrefs, true, AutoClosePauseMode.STOP_TIMER)
        AutoCloseStore.setPauseMode(Hooks.gPrefs, false, AutoClosePauseMode.KEEP_TIMER)
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(AutoCloseEndStyle.DIALOG, AutoCloseStore.endStyle(true))
        assertEquals(AutoCloseEndStyle.TOAST, AutoCloseStore.endStyle(false))
        assertEquals(AutoClosePauseMode.STOP_TIMER, AutoCloseStore.pauseMode(true))
        assertEquals(AutoClosePauseMode.KEEP_TIMER, AutoCloseStore.pauseMode(false))
        Hooks.gPrefs!!.edit().putString(AutoCloseStore.TIMED_PAUSE_MODE, "bogus")
            .putString(AutoCloseStore.TIMED_END_STYLE, "bogus").remove(AutoCloseStore.IDLE_END_STYLE)
            .putBoolean(AutoCloseStore.IDLE_END_DIALOG, true).commit()
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(AutoClosePauseMode.NONE, AutoCloseStore.pauseMode(true))
        assertEquals(AutoCloseEndStyle.TOAST, AutoCloseStore.endStyle(true))
        assertEquals(AutoCloseEndStyle.DIALOG, AutoCloseStore.endStyle(false))
        assertFalse(AutoCloseStore.timedEnabled)
        assertFalse(AutoCloseStore.idleEnabled)
    }

    @Test fun deadlineClosesWithoutToastWhateverEndStyle() {
        install()
        enabled(true)
        seconds(59)
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test fun reminderDialogShowsCountdownAtReminderSecondAndResetRestarts() {
        install()
        enabled(true, 1)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        seconds(49)
        assertEquals(0, AutoCloseReminderDialog.shows)
        seconds(1)
        assertEquals(1, AutoCloseReminderDialog.shows)
        assertEquals(0, AutoCloseBar.shows)
        assertEquals(0, ShadowToast.shownToastCount())
        assertFalse(killed())
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        assertEquals("定时关闭", views.filterIsInstance<TextView>().single { it.tag == AutoCloseReminderDialog.TITLE_TAG }.text.toString())
        assertEquals("还有 10 秒", views.filterIsInstance<TextView>().single { it.tag == AutoCloseReminderDialog.COUNT_TAG }.text.toString())
        assertTrue(views.filterIsInstance<TextView>().single { it.tag == AutoCloseReminderDialog.DETAIL_TAG }.text.contains("直接结束红果进程"))
        views.single { it.tag == AutoCloseReminderDialog.RESET_TAG }.performClick()
        seconds(1)
        assertFalse(killed())
        assertEquals(0, ShadowToast.shownToastCount())
        seconds(48)
        assertEquals(1, AutoCloseReminderDialog.shows)
        assertFalse(killed())
        seconds(1)
        assertEquals(2, AutoCloseReminderDialog.shows)
        seconds(9)
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
    }

    @Test fun reminderDialogDismissActionOnlyClosesWindow() {
        install()
        enabled(true, 1)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        seconds(50)
        assertEquals(1, AutoCloseReminderDialog.shows)
        descendants(ShadowDialog.getLatestDialog().window!!.decorView)
            .single { it.tag == AutoCloseReminderDialog.DISMISS_TAG }.performClick()
        seconds(9)
        assertFalse(killed())
        assertEquals(1, AutoCloseReminderDialog.shows)
        seconds(1)
        assertTrue(killed())
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test fun reminderDialogWaitsForPlaybackPageAndDoesNotToast() {
        install()
        enabled(true, 1)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        val other = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true).get()
        Hooks.gCurrentActivity = other
        seconds(50)
        assertEquals(0, AutoCloseReminderDialog.shows)
        assertEquals(0, ShadowToast.shownToastCount())
        assertTrue(AutoClose.status(true).contains("提前提醒：等待播放视频页面弹窗"))
        assertFalse(killed())
        Hooks.gCurrentActivity = activity
        AutoClose.refresh()
        assertEquals(1, AutoCloseReminderDialog.shows)
        assertEquals(0, ShadowToast.shownToastCount())
        assertFalse(killed())
        seconds(9)
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
    }

    @Test fun reminderDialogShowsOnFeedVideoPage() {
        install()
        enabled(true, 1)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        val feed = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true).get()
        Hooks.gCurrentActivity = feed
        Hooks.frameHolder = FrameHolder(feed.window.decorView, CommentVideoIdentity("feed", "vid", ""))
        try {
            seconds(50)
            assertEquals(1, AutoCloseReminderDialog.shows)
            assertEquals(0, ShadowToast.shownToastCount())
            assertFalse(killed())
        } finally {
            Hooks.frameHolder = null
        }
    }

    @Test fun reminderDialogUsesHomeActionDetailAndToastStyleStaysOnBar() {
        install()
        enabled(true, 1)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setMinutes(Hooks.gPrefs, true, 1, AutoCloseAction.HOME)
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        seconds(50)
        assertEquals(1, AutoCloseReminderDialog.shows)
        assertEquals(0, AutoCloseBar.shows)
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        assertTrue(views.filterIsInstance<TextView>().single { it.tag == AutoCloseReminderDialog.DETAIL_TAG }.text.contains("退出到桌面"))
    }

    @Test fun toastStyleReminderStillUsesBarWithoutDialog() {
        install()
        enabled(true, 1)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.TOAST)
        seconds(50)
        assertEquals(1, AutoCloseBar.shows)
        assertEquals(0, AutoCloseReminderDialog.shows)
        assertEquals(0, ShadowToast.shownToastCount())
    }

    @Test fun editorDialogRadioSavesDialogEndStyleAndReminderUsesIt() {
        install()
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.TOAST)
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) {}
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        val group = views.filterIsInstance<RadioGroup>().single { it.tag == "KEJIYU_AUTO_CLOSE_END_STYLE" }
        val radios = (0 until group.childCount).map { group.getChildAt(it) as RadioButton }
        val dialogRadio = radios.single { it.tag == "dialog" }
        assertEquals("toast", radios.single { it.isChecked }.tag)
        dialogRadio.performClick()
        assertTrue(dialogRadio.isChecked)
        assertEquals(dialogRadio.id, group.checkedRadioButtonId)
        views.filterIsInstance<EditText>().single { it.tag == "KEJIYU_AUTO_CLOSE_MINUTES" }.setText("1")
        views.filterIsInstance<TextView>().single { it.text == "保存设置" }.performClick()
        assertEquals(AutoCloseEndStyle.DIALOG, AutoCloseStore.endStyle(true))
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(AutoCloseEndStyle.DIALOG, AutoCloseStore.endStyle(true))
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        enabled(true, 1)
        seconds(50)
        assertEquals(1, AutoCloseReminderDialog.shows)
        assertEquals(0, ShadowToast.shownToastCount())
        seconds(10)
        assertTrue(killed())
    }

    @Test fun editorSaveWithoutTouchingRadiosKeepsDialogStyle() {
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) {}
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        views.filterIsInstance<TextView>().single { it.text == "保存设置" }.performClick()
        assertEquals(AutoCloseEndStyle.DIALOG, AutoCloseStore.endStyle(true))
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(AutoCloseEndStyle.DIALOG, AutoCloseStore.endStyle(true))
    }

    @Test fun editorSaveKeepsStoredStyleWhenNoRadioIsChecked() {
        AutoCloseStore.setEndStyle(Hooks.gPrefs, true, AutoCloseEndStyle.DIALOG)
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) {}
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        val group = views.filterIsInstance<RadioGroup>().single { it.tag == "KEJIYU_AUTO_CLOSE_END_STYLE" }
        group.clearCheck()
        views.filterIsInstance<TextView>().single { it.text == "保存设置" }.performClick()
        assertEquals(AutoCloseEndStyle.DIALOG, AutoCloseStore.endStyle(true))
    }

    @Test fun reminderPauseStopTimerFreezesCountdownUntilVideoResumes() {
        assertEquals("暂停视频并且停止计时", AutoClosePauseMode.STOP_TIMER.title)
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setPauseMode(Hooks.gPrefs, true, AutoClosePauseMode.STOP_TIMER)
        seconds(50)
        assertEquals(1, reminderShows())
        seconds(30)
        assertFalse(killed())
        AutoClose.onVideoPlayback(false)
        seconds(9)
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
    }

    @Test fun reminderPauseStopTimerResetRestartsCountdown() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setPauseMode(Hooks.gPrefs, true, AutoClosePauseMode.STOP_TIMER)
        seconds(50)
        assertEquals(1, reminderShows())
        reminderAction(AutoCloseBar.RESET_TAG).performClick()
        seconds(1)
        assertTrue(AutoClose.status(true).contains("计时中"))
        seconds(49)
        assertEquals(2, reminderShows())
        seconds(30)
        assertFalse(killed())
        AutoClose.onVideoPlayback(false)
        seconds(9)
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
    }

    @Test fun reminderPauseKeepTimerStillClosesAtDeadline() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setPauseMode(Hooks.gPrefs, true, AutoClosePauseMode.KEEP_TIMER)
        seconds(50)
        assertEquals(1, reminderShows())
        seconds(10)
        assertTrue(killed())
    }

    @Test fun reminderSecondsAcceptOnlyWholeSecondsWithinRange() {
        for (bad in listOf("", " ", "-1", "+1", "0.5", "1e3", "86401", "99999999999999999")) {
            assertNull(bad, AutoClosePolicy.parseReminderSeconds(bad))
        }
        assertEquals(0, AutoClosePolicy.parseReminderSeconds("0"))
        assertEquals(10, AutoClosePolicy.parseReminderSeconds(" 10 "))
        assertEquals(86_400, AutoClosePolicy.parseReminderSeconds("86400"))
    }

    @Test fun reminderSettingsDefaultOffAndPersistIndependently() {
        assertEquals(0, AutoCloseStore.reminderSeconds(true))
        assertEquals(0, AutoCloseStore.reminderSeconds(false))
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, false, 30)
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(10, AutoCloseStore.reminderSeconds(true))
        assertEquals(30, AutoCloseStore.reminderSeconds(false))
        assertFalse(AutoCloseStore.timedEnabled)
        assertFalse(AutoCloseStore.idleEnabled)
        Hooks.gPrefs!!.edit().putInt(AutoCloseStore.TIMED_REMINDER_SECONDS, -1)
            .putInt(AutoCloseStore.IDLE_REMINDER_SECONDS, 86_401).commit()
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(0, AutoCloseStore.reminderSeconds(true))
        assertEquals(0, AutoCloseStore.reminderSeconds(false))
    }

    @Test fun timedReminderFiresExactlyAtThresholdOnceAndDoesNotDelayClose() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(49)
        assertEquals(0, reminderShows())
        seconds(1)
        assertEquals("定时关闭：还有 10 秒就结束红果进程", reminderText())
        assertEquals(0, ShadowToast.shownToastCount())
        AutoClose.refresh()
        AutoClose.bind(activity)
        seconds(9)
        assertEquals(1, reminderShows())
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
        assertEquals(1, reminderShows())
    }

    @Test fun idleReminderUsesHomeActionAndTouchStartsAnotherCountdown() {
        install()
        AutoCloseStore.setMinutes(Hooks.gPrefs, false, 1, AutoCloseAction.HOME)
        AutoCloseStore.setEnabled(Hooks.gPrefs, false, true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, false, 10)
        seconds(50)
        assertEquals("无触控自动关闭：还有 10 秒就退出到桌面", reminderText())
        touch(activity, MotionEvent.ACTION_UP)
        seconds(49)
        assertEquals(1, reminderShows())
        seconds(1)
        assertEquals(2, reminderShows())
        seconds(10)
        assertFalse(killed())
        assertNotNull(Shadows.shadowOf(activity.application).nextStartedActivity)
    }

    @Test fun backgroundPausesReminderUntilRemainingForegroundTimeReachesThreshold() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(40)
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(5)
        assertEquals(0, reminderShows())
        assertFalse(killed())
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        seconds(9)
        assertEquals(0, reminderShows())
        seconds(1)
        assertEquals("定时关闭：还有 10 秒就结束红果进程", reminderText())
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(2)
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        seconds(9)
        assertEquals(1, reminderShows())
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
    }

    @Test fun savingReminderDuringCountdownUsesActualRemainingTimeWithoutRestart() {
        install()
        enabled(true)
        seconds(54)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        assertEquals("定时关闭：还有 6 秒就结束红果进程", reminderText())
        seconds(5)
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
    }

    @Test fun reminderOnlyWarnsForEarliestClosingCondition() {
        install()
        enabled(true, 2)
        enabled(false, 1)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 100)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, false, 10)
        seconds(49)
        assertEquals(0, reminderShows())
        seconds(1)
        assertEquals("无触控自动关闭：还有 10 秒就结束红果进程", reminderText())
        seconds(10)
        assertTrue(killed())
        assertEquals(1, reminderShows())
    }

    @Test fun zeroSecondsAndMasterDisabledCancelPendingReminder() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(30)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 0)
        seconds(20)
        assertEquals(0, reminderShows())
        Hooks.gMasterOn = false
        AutoClose.refresh()
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        waitMinutes(2)
        assertEquals(0, reminderShows())
        assertFalse(killed())
        Hooks.gMasterOn = true
        AutoClose.refresh()
        seconds(50)
        assertEquals(1, reminderShows())
    }

    @Test fun reminderAboveTotalDurationDoesNotSpamOnRepeatedIdleTouches() {
        install()
        enabled(false)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, false, 120)
        assertEquals(1, reminderShows())
        for (i in 1..4) {
            seconds(1)
            touch(activity, MotionEvent.ACTION_UP)
        }
        assertEquals("同一提醒区间内的触摸不能连续弹出提醒", 1, reminderShows())
    }

    @Test fun delayedCheckShowsActualSecondsAndNeverWarnsAfterExpiry() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(55))
        AutoClose.refresh()
        assertEquals("定时关闭：还有 5 秒就结束红果进程", reminderText())
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(60))
        AutoClose.refresh()
        assertTrue(killed())
        assertEquals(1, reminderShows())
    }

    @Test fun reminderCountdownTextUsesMinutesAndSeconds() {
        assertEquals("0 秒", AutoClosePolicy.countdown(0))
        assertEquals("0 秒", AutoClosePolicy.countdown(-5))
        assertEquals("45 秒", AutoClosePolicy.countdown(45))
        assertEquals("1 分钟", AutoClosePolicy.countdown(60))
        assertEquals("1 分 30 秒", AutoClosePolicy.countdown(90))
        assertEquals("定时关闭：还有 1 分 30 秒就结束红果进程",
            AutoClosePolicy.reminderText(true, 90, AutoCloseAction.KILL_PROCESS))
        assertEquals("无触控自动关闭：还有 30 秒就退出到桌面",
            AutoClosePolicy.reminderText(false, 30, AutoCloseAction.HOME))
    }

    @Test fun reminderPromptIsAnInAppBarWithBlueClickableActions() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(50)
        assertEquals(0, ShadowToast.shownToastCount())
        assertEquals(View.VISIBLE, reminderBar()!!.visibility)
        assertEquals("定时关闭：还有 10 秒就结束红果进程", reminderText())
        val reset = reminderAction(AutoCloseBar.RESET_TAG)
        val dismiss = reminderAction(AutoCloseBar.DISMISS_TAG)
        assertEquals("重置时长", reset.text.toString())
        assertEquals("不再提示", dismiss.text.toString())
        assertTrue(reset.isClickable)
        assertTrue(dismiss.isClickable)
        assertEquals(0xFF64B5F6.toInt(), reset.currentTextColor)
        assertEquals(0xFF64B5F6.toInt(), dismiss.currentTextColor)
    }

    @Test fun reminderBarResetActionRestartsTheCountdown() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(50)
        reminderAction(AutoCloseBar.RESET_TAG).performClick()
        assertEquals("定时关闭已重置为 1 分钟", ShadowToast.getTextOfLatestToast())
        seconds(1)
        assertNull("点击重置后提示条应收回", reminderBar())
        seconds(54)
        assertFalse("重置后应重新计满 1 分钟", killed())
        assertEquals("重置后重新进入提醒区间仍应提示", 2, reminderShows())
        seconds(6)
        assertTrue(killed())
        assertEquals(2, reminderShows())
    }

    @Test fun reminderBarDismissActionOnlyClosesThePrompt() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(50)
        assertNotNull(reminderBar())
        reminderAction(AutoCloseBar.DISMISS_TAG).performClick()
        seconds(1)
        assertNull("点击不再提示后提示条应收回", reminderBar())
        assertEquals(1, reminderShows())
        seconds(9)
        assertTrue("不再提示不能取消到时关闭", killed())
    }

    @Test fun reminderBarUsesMinutesAndAutoHidesBeforeClosing() {
        install()
        enabled(true, 5)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 90)
        seconds(209)
        assertNull(reminderBar())
        seconds(1)
        assertEquals("定时关闭：还有 1 分 30 秒就结束红果进程", reminderText())
        seconds(4)
        assertNotNull(reminderBar())
        seconds(2)
        assertNull("提示条超过默认 5 秒应自动收回", reminderBar())
        assertFalse(killed())
        seconds(84)
        assertTrue(killed())
        assertEquals(1, reminderShows())
    }

    @Test fun reminderFallsBackToToastWithoutCurrentActivity() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        Hooks.gCurrentActivity = null
        seconds(50)
        assertEquals(0, reminderShows())
        assertEquals("定时关闭：还有 10 秒就结束红果进程", ShadowToast.getTextOfLatestToast())
    }

    @Test fun reminderEditorExistsForBothTimersAndCancelDoesNotSave() {
        for (timed in listOf(true, false)) {
            val dialog = reminderEditor(timed)
            val views = descendants(dialog.window!!.decorView)
            assertTrue(views.any { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_EDITOR" })
            val input = views.filterIsInstance<EditText>().single { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_SECONDS" }
            assertEquals("KEJIYU_AUTO_CLOSE_REMINDER_SECONDS", input.tag)
            assertTrue(views.filterIsInstance<TextView>().any { it.labelFor == input.id && it.text.contains("秒") })
            views.filterIsInstance<TextView>().single { it.text == "10 秒" }.performClick()
            assertEquals("10", input.text.toString())
            views.filterIsInstance<EditText>().single { it.tag == "KEJIYU_AUTO_CLOSE_DISPLAY_SECONDS" }.setText("17")
            views.filterIsInstance<TextView>().single { it.text == "取消" }.performClick()
            assertEquals(5, AutoCloseStore.reminderDisplaySeconds(timed))
            assertEquals(0, AutoCloseStore.reminderSeconds(timed))
            assertFalse(if (timed) AutoCloseStore.timedEnabled else AutoCloseStore.idleEnabled)
        }
    }

    @Test fun reminderEditorValidatesAndSavesSecondsWithoutChangingMinutesOrAction() {
        val dialog = reminderEditor(false)
        val views = descendants(dialog.window!!.decorView)
        val input = views.filterIsInstance<EditText>().single { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_SECONDS" }
        val save = views.filterIsInstance<TextView>().single { it.text == "保存提醒" }
        for (bad in listOf("", "-1", "1.5", "86401", "999999999999999")) {
            input.setText(bad)
            save.performClick()
            assertNotNull(input.error)
            assertEquals(0, AutoCloseStore.reminderSeconds(false))
            assertTrue(dialog.isShowing)
        }
        input.setText("17")
        save.performClick()
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(17, AutoCloseStore.reminderSeconds(false))
        assertEquals(0, AutoCloseStore.reminderSeconds(true))
        assertEquals(30, AutoCloseStore.minutes(false))
        assertEquals(AutoCloseAction.KILL_PROCESS, AutoCloseStore.action(false))
        assertFalse(AutoCloseStore.idleEnabled)
    }

    @Test fun mainMenuCountdownLabelUpdatesAndStopsWhenHiddenOrDetached() {
        install()
        enabled(true)
        val label = AutoCloseStatusText(activity, Hooks.panelPalette(activity), true, summary = true)
        val sheet = PanelSheet(activity, Hooks.panelPalette(activity), "定时与自动关闭", "")
        val container = sheet.content.apply { addView(label) }
        val dialog = xyz.kejiyu.hongguo.SmoothDialog(activity).apply {
            setContentView(sheet)
            configureWindow(widthFraction = 0.90f, heightFraction = 0.84f)
            show()
        }
        showWindow(dialog)
        assertTrue(label.text.contains("1 分 0 秒"))
        seconds(2)
        assertTrue("主面板应每秒更新剩余时间", label.text.contains("0 分 58 秒"))
        container.visibility = View.GONE
        val hidden = label.text.toString()
        seconds(3)
        assertEquals(hidden, label.text.toString())
        container.visibility = View.VISIBLE
        assertTrue(label.text.contains("0 分 55 秒"))
        seconds(1)
        assertTrue(label.text.contains("0 分 54 秒"))
        container.removeView(label)
        val detached = label.text.toString()
        seconds(2)
        assertEquals(detached, label.text.toString())
    }

    @Test fun nestedReminderMenuKeepsLiveCountdownAndResumesParentAfterClosing() {
        install()
        enabled(true)
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) {}
        val parent = ShadowDialog.getLatestDialog()
        showWindow(parent)
        val parentViews = descendants(parent.window!!.decorView)
        val parentStatus = parentViews.filterIsInstance<AutoCloseStatusText>().single()
        parentViews.single { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_MENU" }.performClick()
        val child = ShadowDialog.getLatestDialog()
        showWindow(child)
        val views = descendants(child.window!!.decorView)
        val childStatus = views.filterIsInstance<AutoCloseStatusText>().single()
        seconds(2)
        assertTrue(childStatus.text.contains("0 分 58 秒"))
        views.filterIsInstance<TextView>().single { it.text == "取消" }.performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(200))
        showWindow(parent)
        assertTrue(parentStatus.text.contains("0 分 58 秒"))
        seconds(1)
        assertTrue(parentStatus.text.contains("0 分 57 秒"))
    }

    @Test fun reminderCardWrapsItsContentInsteadOfFillingTheWindow() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(50)
        val bar = reminderBar()!!
        assertEquals(ViewGroup.LayoutParams.WRAP_CONTENT, bar.layoutParams.width)
        val decor = activity.window.decorView
        decor.measure(View.MeasureSpec.makeMeasureSpec(1080, View.MeasureSpec.EXACTLY),
            View.MeasureSpec.makeMeasureSpec(1920, View.MeasureSpec.EXACTLY))
        decor.layout(0, 0, 1080, 1920)
        assertTrue(bar.width < decor.width - Hooks.dp(activity, 24f))
        assertTrue(bar.height <= Hooks.dp(activity, 112f))
    }

    @Test fun displaySecondsAreValidatedAndStoredIndependently() {
        assertEquals(5, AutoCloseStore.reminderDisplaySeconds(true))
        assertEquals(5, AutoCloseStore.reminderDisplaySeconds(false))
        for (value in listOf("", "0", "-1", "61", "1.5", "999999999999")) {
            assertNull(AutoClosePolicy.parseDisplaySeconds(value))
        }
        assertEquals(1, AutoClosePolicy.parseDisplaySeconds("1"))
        assertEquals(60, AutoClosePolicy.parseDisplaySeconds(" 60 "))
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 30, 2)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, false, 60, 17)
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(2, AutoCloseStore.reminderDisplaySeconds(true))
        assertEquals(17, AutoCloseStore.reminderDisplaySeconds(false))
        assertEquals(30, AutoCloseStore.reminderSeconds(true))
        assertEquals(60, AutoCloseStore.reminderSeconds(false))
        Hooks.gPrefs!!.edit().putInt(AutoCloseStore.TIMED_DISPLAY_SECONDS, 0)
            .putInt(AutoCloseStore.IDLE_DISPLAY_SECONDS, 61).commit()
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(5, AutoCloseStore.reminderDisplaySeconds(true))
        assertEquals(5, AutoCloseStore.reminderDisplaySeconds(false))
    }

    @Test fun customDisplayDurationExpiresTheCardWithoutResettingTheTimer() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 30, 2)
        seconds(30)
        assertNotNull(reminderBar())
        seconds(1)
        assertNotNull(reminderBar())
        seconds(2)
        assertNull(reminderBar())
        assertFalse(killed())
        assertTrue(AutoClose.status(true).contains("0 分 27 秒"))
        seconds(27)
        assertTrue(killed())
    }

    @Test fun reminderEditorSavesDisplaySecondsAndRejectsInvalidDrafts() {
        var saved = 0
        AutoCloseEditor.show(activity, Hooks.panelPalette(activity), true) { saved++ }
        descendants(ShadowDialog.getLatestDialog().window!!.decorView)
            .single { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_MENU" }.performClick()
        val views = descendants(ShadowDialog.getLatestDialog().window!!.decorView)
        val input = views.filterIsInstance<EditText>().single { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_SECONDS" }
        val display = views.filterIsInstance<EditText>().single { it.tag == "KEJIYU_AUTO_CLOSE_DISPLAY_SECONDS" }
        val save = views.filterIsInstance<TextView>().single { it.text == "保存提醒" }
        assertEquals("5", display.text.toString())
        input.setText("30")
        for (value in listOf("0", "61", "")) {
            display.setText(value)
            save.performClick()
            assertNotNull(display.error)
            assertEquals(0, saved)
            assertEquals(0, AutoCloseStore.reminderSeconds(true))
        }
        display.setText("7")
        save.performClick()
        assertEquals(1, saved)
        AutoCloseStore.load(Hooks.gPrefs!!)
        assertEquals(7, AutoCloseStore.reminderDisplaySeconds(true))
        assertEquals(30, AutoCloseStore.reminderSeconds(true))
        assertEquals(5, AutoCloseStore.reminderDisplaySeconds(false))
        assertFalse(AutoCloseStore.timedEnabled)
    }

    @Test fun closingTakesPriorityOverALongDisplayDuration() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10, 60)
        seconds(50)
        assertNotNull(reminderBar())
        seconds(10)
        assertTrue(killed())
        seconds(1)
        assertNull(reminderBar())
    }

}
