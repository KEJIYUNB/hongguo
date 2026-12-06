package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.widget.Button
import android.widget.TextView
import android.view.ViewGroup
import android.content.ComponentName
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageInfo
import android.os.Looper
import android.view.View
import android.widget.Switch
import java.io.File
import java.nio.file.Files
import java.time.Duration
import java.util.concurrent.atomic.AtomicBoolean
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
import org.robolectric.util.ReflectionHelpers
import io.github.libxposed.api.XposedInterface
import xyz.kejiyu.hongguo.HostCrashReporter
import xyz.kejiyu.hongguo.HostCrashStore
import xyz.kejiyu.hongguo.SmoothDialog
import xyz.kejiyu.hongguo.MainHook

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class CrashTestTest {
    private lateinit var directory: File
    private lateinit var controller: org.robolectric.android.controller.ActivityController<Activity>
    private lateinit var activity: Activity
    private lateinit var host: Context
    private lateinit var module: MainHook
    private var pkg = "com.phoenix.read"
    private var original: Thread.UncaughtExceptionHandler? = null
    private val dispatch = Thread::class.java.getDeclaredMethod("dispatchUncaughtException", Throwable::class.java)
    private fun set(name: String, value: Any?) { ReflectionHelpers.setStaticField(HostCrashReporter::class.java, name, value) }
    private fun <T> get(name: String): T = ReflectionHelpers.getStaticField(HostCrashReporter::class.java, name)

    @Before fun setup() {
        directory = Files.createTempDirectory("crash-once-test").toFile()
        original = Thread.getDefaultUncaughtExceptionHandler()
        ShadowDialog.reset()
        set("pkg", "")
        set("process", "")
        set("context", null)
        set("lastError", null)
        set("fallbackInstalled", false)
        get<MutableSet<String>>("hooked").clear()
        get<MutableSet<String>>("captured").clear()
        get<AtomicBoolean>("capturing").set(false)
        ReflectionHelpers.callInstanceMethod<Unit>(CrashTest, "cancel")
        ReflectionHelpers.setStaticField(CrashTest::class.java, "confirmation", null)
        ReflectionHelpers.getStaticField<MutableMap<Switch, Unit>>(CrashTest::class.java, "toggles").clear()
        controller = Robolectric.buildActivity(Activity::class.java).setup()
        activity = controller.get()
        module = MainHook()
        configure()
    }

    private fun configure(name: String = pkg, process: String = name, install: Boolean = true) {
        pkg = name
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = name
            versionName = "test-host"
            longVersionCode = if (name.endsWith(".gp")) 74332 else 74767
        })
        host = object : ContextWrapper(app) {
            override fun getPackageName() = name
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(directory, "private")
            override fun getExternalMediaDirs(): Array<File> = arrayOf(File(directory, "media"))
        }
        val wrapped = object : ContextWrapper(activity.baseContext) {
            override fun getPackageName() = name
            override fun getApplicationContext(): Context = host
        }
        ReflectionHelpers.setField(activity, "mBase", wrapped)
        ReflectionHelpers.setField(activity, "mComponent", ComponentName(name, Activity::class.java.name))
        if (install) HostCrashReporter.install(module, name, process)
        set("context", host)
        Hooks.gMasterOn = true
    }

    @After fun cleanup() {
        ShadowDialog.getLatestDialog()?.dismiss()
        ReflectionHelpers.callInstanceMethod<Unit>(CrashTest, "cancel")
        Thread.setDefaultUncaughtExceptionHandler(original)
        controller.pause().stop().destroy()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(3))
        directory.deleteRecursively()
    }

    private fun descendants(view: View): List<View> = listOf(view) +
        if (view is ViewGroup) (0 until view.childCount).flatMap { descendants(view.getChildAt(it)) } else emptyList()
    private fun row() = CrashTest.row(activity, Hooks.panelPalette(activity)) { }
    private fun confirm(toggle: Switch): SmoothDialog {
        toggle.isChecked = true
        val dialog = ShadowDialog.getLatestDialog() as SmoothDialog
        assertTrue(dialog.isShowing)
        assertFalse(toggle.isChecked)
        dialog.findViewById<Button>(android.R.id.button1).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idle()
        return dialog
    }
    private fun pending(): List<HostCrashStore.Report> = HostCrashStore.pending(listOf(File(directory, "media/K_红果logs/crash")))
    private fun thrown(): Throwable {
        val error = runCatching { Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(1500)) }.exceptionOrNull()
        assertNotNull("The scheduled runnable must throw instead of directly saving a fake report", error)
        return generateSequence(error) { it.cause }.first { it.message.orEmpty().contains("KEJIYU_TEST_CRASH_ONCE") }
    }

    @Test fun openingRowDefaultsOffAndDoesNotWriteOrSchedule() {
        val (row, toggle) = row()
        assertFalse(toggle.isChecked)
        assertEquals("KEJIYU_CRASH_TEST_ONCE", row.tag)
        val labels = row.getChildAt(0) as android.view.ViewGroup
        val description = (labels.getChildAt(1) as android.widget.TextView).text.toString()
        assertTrue(description.contains("没事不要开启"))
        assertTrue(description.contains("重新打开不会再次闪退"))
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertTrue(pending().isEmpty())
    }

    @Test fun enablingOnlyShowsWarningAndCancelDoesNotCrash() {
        val (_, toggle) = row()
        toggle.performClick()
        val dialog = ShadowDialog.getLatestDialog() as SmoothDialog
        val text = descendants(dialog.window!!.decorView).filterIsInstance<TextView>().joinToString("\n") { it.text }
        assertTrue(text.contains("没事不要开启"))
        assertTrue(text.contains("不会循环闪退"))
        assertTrue(text.contains("非自然") || text.contains("不代表自然故障"))
        assertFalse(toggle.isChecked)
        dialog.findViewById<Button>(android.R.id.button2).performClick()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertFalse(toggle.isChecked)
        assertTrue(pending().isEmpty())
    }

    @Test fun backOrOutsideDismissNeverArmsTest() {
        val (_, toggle) = row()
        toggle.isChecked = true
        (ShadowDialog.getLatestDialog() as SmoothDialog).cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertFalse(toggle.isChecked)
        assertTrue(pending().isEmpty())
    }

    @Test fun confirmationThrowsOnlyOnceAndTurnsOffBeforeThrowWithoutPersisting() {
        val prefs = activity.getSharedPreferences("crash-test-sentinel", 0)
        prefs.edit().clear().putBoolean("master_on", true).commit()
        Hooks.gPrefs = prefs
        val before = prefs.all.toMap()
        val (_, toggle) = row()
        confirm(toggle)
        assertTrue(toggle.isChecked)
        assertTrue(pending().isEmpty())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        assertTrue(toggle.isChecked)
        val error = thrown()
        assertFalse(toggle.isChecked)
        assertTrue(error is IllegalStateException)
        assertTrue(error.cause is IllegalArgumentException)
        assertEquals(1, error.suppressed.size)
        assertEquals(before, prefs.all)
        assertFalse(row().second.isChecked)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertTrue(pending().isEmpty())
    }

    @Test fun thrownTestErrorCanFollowProductionDispatchAndSaveCompleteStack() {
        val (_, toggle) = row()
        confirm(toggle)
        val error = thrown()
        assertFalse(toggle.isChecked)
        var originalCalls = 0
        module.hooks.getValue(dispatch).intercept(object : XposedInterface.Chain {
            override val thisObject = Thread.currentThread()
            override val args = listOf(error)
            override fun proceed(): Any? { originalCalls++; return null }
        })
        assertEquals(1, originalCalls)
        val saved = pending().single()
        val text = saved.file.readText()
        assertTrue(text.contains("KEJIYU_TEST_CRASH_ONCE"))
        assertTrue(text.contains("Caused by: java.lang.IllegalArgumentException"))
        assertTrue(text.contains("Suppressed: java.lang.UnsupportedOperationException"))
        assertTrue(saved.summary.contains("用户主动确认"))
        assertFalse(row().second.isChecked)
    }

    @Test fun disablingDuringDelayCancelsPendingCrash() {
        val (_, toggle) = row()
        confirm(toggle)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(500))
        toggle.isChecked = false
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertFalse(toggle.isChecked)
        assertTrue(pending().isEmpty())
    }

    @Test fun multipleRowsStayInSyncAndCanCancelSameTask() {
        val (_, first) = row()
        confirm(first)
        val (_, second) = row()
        assertTrue(first.isChecked)
        assertTrue(second.isChecked)
        second.performClick()
        assertFalse(first.isChecked)
        assertFalse(second.isChecked)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
    }

    @Test fun repeatedEnableWhileConfirmingDoesNotCreateAnotherDialog() {
        val (_, first) = row()
        first.isChecked = true
        val dialog = ShadowDialog.getLatestDialog()
        val (_, second) = row()
        second.isChecked = true
        assertSame(dialog, ShadowDialog.getLatestDialog())
        assertFalse(first.isChecked)
        assertFalse(second.isChecked)
        dialog.cancel()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
    }

    @Test fun missingCaptureHookPreventsTesting() {
        get<MutableSet<String>>("hooked").clear()
        val (_, toggle) = row()
        toggle.isChecked = true
        assertFalse(toggle.isChecked)
        assertNull(ShadowDialog.getLatestDialog())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertTrue(pending().isEmpty())
    }

    @Test fun auxiliaryProcessCannotScheduleTest() {
        set("process", "$pkg:download")
        val (_, toggle) = row()
        toggle.isChecked = true
        assertFalse(toggle.isChecked)
        assertNull(ShadowDialog.getLatestDialog())
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
    }

    @Test fun destroyedActivityInvalidatesPendingTest() {
        val (_, toggle) = row()
        confirm(toggle)
        activity.finish()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertFalse(toggle.isChecked)
        assertTrue(pending().isEmpty())
    }

    @Test fun lostCaptureReadinessBeforeConfirmationOrExecutionCancels() {
        val (_, toggle) = row()
        toggle.isChecked = true
        get<MutableSet<String>>("hooked").clear()
        (ShadowDialog.getLatestDialog() as SmoothDialog).findViewById<Button>(android.R.id.button1).performClick()
        assertFalse(toggle.isChecked)
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        ShadowDialog.reset()
        set("process", pkg)
        HostCrashReporter.install(module, pkg, pkg)
        confirm(toggle)
        set("process", "$pkg:download")
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(4))
        assertFalse(toggle.isChecked)
        assertTrue(pending().isEmpty())
    }

    @Test fun internationalHostAndMasterOffStillRequireExplicitConfirmation() {
        configure("com.phoenix.read.oversea.gp")
        Hooks.gMasterOn = false
        val (_, toggle) = row()
        confirm(toggle)
        assertTrue(toggle.isChecked)
        assertTrue(thrown().message.orEmpty().contains("用户主动确认"))
        assertFalse(toggle.isChecked)
    }

    @Test fun defaultHandlerFallbackAlsoAllowsExplicitTest() {
        get<MutableSet<String>>("hooked").clear()
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val fallback = MainHook().apply { rejected.add("dispatchUncaughtException") }
        HostCrashReporter.install(fallback, pkg, pkg)
        val (_, toggle) = row()
        confirm(toggle)
        assertTrue(toggle.isChecked)
        assertTrue(thrown().message.orEmpty().contains("KEJIYU_TEST_CRASH_ONCE"))
        assertFalse(toggle.isChecked)
    }
}
