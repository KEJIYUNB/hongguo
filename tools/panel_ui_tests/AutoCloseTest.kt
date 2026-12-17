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
        activity = Robolectric.buildActivity(Activity::class.java).setup().windowFocusChanged(true).get()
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
        val choices = views.filterIsInstance<RadioButton>()
        assertEquals(2, choices.size)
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
        val group = views.filterIsInstance<RadioGroup>().single()
        val checked = group.findViewById<RadioButton>(group.checkedRadioButtonId)
        assertEquals(AutoCloseAction.HOME.value, checked.tag)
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
        assertEquals(0, ShadowToast.shownToastCount())
        seconds(1)
        assertEquals("定时关闭：剩余 10 秒，即将结束红果进程", ShadowToast.getTextOfLatestToast())
        AutoClose.refresh()
        AutoClose.bind(activity)
        seconds(9)
        assertEquals(1, ShadowToast.shownToastCount())
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
        assertEquals(1, ShadowToast.shownToastCount())
    }

    @Test fun idleReminderUsesHomeActionAndTouchStartsAnotherCountdown() {
        install()
        AutoCloseStore.setMinutes(Hooks.gPrefs, false, 1, AutoCloseAction.HOME)
        AutoCloseStore.setEnabled(Hooks.gPrefs, false, true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, false, 10)
        seconds(50)
        assertEquals("无触控自动关闭：剩余 10 秒，即将退出到桌面", ShadowToast.getTextOfLatestToast())
        touch(activity, MotionEvent.ACTION_UP)
        seconds(49)
        assertEquals(1, ShadowToast.shownToastCount())
        seconds(1)
        assertEquals(2, ShadowToast.shownToastCount())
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
        assertEquals(0, ShadowToast.shownToastCount())
        assertFalse(killed())
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        seconds(9)
        assertEquals(0, ShadowToast.shownToastCount())
        seconds(1)
        assertEquals("定时关闭：剩余 10 秒，即将结束红果进程", ShadowToast.getTextOfLatestToast())
        invoke(Instrumentation::class.java, "callActivityOnPause", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        waitMinutes(2)
        invoke(Instrumentation::class.java, "callActivityOnResume", Instrumentation(), listOf(activity), arrayOf(Activity::class.java))
        seconds(9)
        assertEquals(1, ShadowToast.shownToastCount())
        assertFalse(killed())
        seconds(1)
        assertTrue(killed())
    }

    @Test fun savingReminderDuringCountdownUsesActualRemainingTimeWithoutRestart() {
        install()
        enabled(true)
        seconds(54)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        assertEquals("定时关闭：剩余 6 秒，即将结束红果进程", ShadowToast.getTextOfLatestToast())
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
        assertEquals(0, ShadowToast.shownToastCount())
        seconds(1)
        assertEquals("无触控自动关闭：剩余 10 秒，即将结束红果进程", ShadowToast.getTextOfLatestToast())
        seconds(10)
        assertTrue(killed())
        assertEquals(1, ShadowToast.shownToastCount())
    }

    @Test fun zeroSecondsAndMasterDisabledCancelPendingReminder() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        seconds(30)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 0)
        seconds(20)
        assertEquals(0, ShadowToast.shownToastCount())
        Hooks.gMasterOn = false
        AutoClose.refresh()
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        waitMinutes(2)
        assertEquals(0, ShadowToast.shownToastCount())
        assertFalse(killed())
        Hooks.gMasterOn = true
        AutoClose.refresh()
        seconds(50)
        assertEquals(1, ShadowToast.shownToastCount())
    }

    @Test fun reminderAboveTotalDurationDoesNotSpamOnRepeatedIdleTouches() {
        install()
        enabled(false)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, false, 120)
        assertEquals(1, ShadowToast.shownToastCount())
        for (i in 1..4) {
            seconds(1)
            touch(activity, MotionEvent.ACTION_UP)
        }
        assertEquals("同一提醒区间内的触摸不能连续弹出提醒", 1, ShadowToast.shownToastCount())
    }

    @Test fun delayedCheckShowsActualSecondsAndNeverWarnsAfterExpiry() {
        install()
        enabled(true)
        AutoCloseStore.setReminderSeconds(Hooks.gPrefs, true, 10)
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(55))
        AutoClose.refresh()
        assertEquals("定时关闭：剩余 5 秒，即将结束红果进程", ShadowToast.getTextOfLatestToast())
        org.robolectric.shadows.ShadowSystemClock.simulateDeepSleep(Duration.ofSeconds(10))
        AutoClose.refresh()
        assertTrue(killed())
        assertEquals(1, ShadowToast.shownToastCount())
    }

    @Test fun reminderEditorExistsForBothTimersAndCancelDoesNotSave() {
        for (timed in listOf(true, false)) {
            val dialog = reminderEditor(timed)
            val views = descendants(dialog.window!!.decorView)
            assertTrue(views.any { it.tag == "KEJIYU_AUTO_CLOSE_REMINDER_EDITOR" })
            val input = views.filterIsInstance<EditText>().single()
            assertEquals("KEJIYU_AUTO_CLOSE_REMINDER_SECONDS", input.tag)
            assertTrue(views.filterIsInstance<TextView>().any { it.labelFor == input.id && it.text.contains("秒") })
            views.filterIsInstance<TextView>().single { it.text == "10 秒" }.performClick()
            assertEquals("10", input.text.toString())
            views.filterIsInstance<TextView>().single { it.text == "取消" }.performClick()
            assertEquals(0, AutoCloseStore.reminderSeconds(timed))
            assertFalse(if (timed) AutoCloseStore.timedEnabled else AutoCloseStore.idleEnabled)
        }
    }

    @Test fun reminderEditorValidatesAndSavesSecondsWithoutChangingMinutesOrAction() {
        val dialog = reminderEditor(false)
        val views = descendants(dialog.window!!.decorView)
        val input = views.filterIsInstance<EditText>().single()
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

}
