package xyz.kejiyu.hongguo.hooks

import android.app.Activity
import android.widget.Button
import android.widget.TextView
import android.app.Instrumentation
import android.content.ClipboardManager
import android.content.Context
import android.content.ContextWrapper
import android.content.pm.PackageInfo
import android.os.Looper
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.nio.file.Files
import java.util.concurrent.atomic.AtomicBoolean
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode
import org.robolectric.shadows.ShadowDialog
import org.robolectric.util.ReflectionHelpers
import xyz.kejiyu.hongguo.HostCrashReporter
import xyz.kejiyu.hongguo.HostCrashStore
import xyz.kejiyu.hongguo.SmoothDialog
import xyz.kejiyu.hongguo.MainHook
import com.dragon.read.component.shortvideo.api.model.ShortSeriesLaunchArgs
import com.dragon.read.component.shortvideo.impl.NsShortVideoImpl

class CrashHostActivity : Activity() {
    override fun hasWindowFocus() = true
}

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class HostCrashTest {
    private lateinit var directory: File
    private lateinit var activity: Activity
    private lateinit var controller: org.robolectric.android.controller.ActivityController<CrashHostActivity>
    private var original: Thread.UncaughtExceptionHandler? = null
    private val pkg = "com.phoenix.read"
    private fun set(name: String, value: Any?) { ReflectionHelpers.setStaticField(HostCrashReporter::class.java, name, value) }
    private fun <T> get(name: String): T = ReflectionHelpers.getStaticField(HostCrashReporter::class.java, name)

    @Before fun setup() {
        directory = Files.createTempDirectory("crash-test").toFile()
        original = Thread.getDefaultUncaughtExceptionHandler()
        controller = Robolectric.buildActivity(CrashHostActivity::class.java).setup()
        activity = controller.get()
        ShadowDialog.reset()
        set("pkg", "")
        set("process", "")
        set("context", null)
        set("lastError", null)
        set("shown", false)
        set("fallbackInstalled", false)
        get<MutableSet<String>>("hooked").clear()
        get<AtomicBoolean>("capturing").set(false)
        get<AtomicBoolean>("reading").set(false)
        ReflectionHelpers.getStaticField<MutableSet<String>>(StartupManualPlayback::class.java, "installed").clear()
        Hooks.gMasterOn = true
        Hooks.gAutoPlayOff = true
        StartupPlaybackBlock.arm()
    }

    @After fun cleanup() {
        ShadowDialog.getLatestDialog()?.dismiss()
        Thread.setDefaultUncaughtExceptionHandler(original)
        controller.pause().stop().destroy()
        directory.deleteRecursively()
        Hooks.gMasterOn = false
        Hooks.gAutoPlayOff = false
        StartupPlaybackBlock.onUiStopped()
    }

    private fun report(error: Throwable = IllegalStateException("最近历史播放异常")): HostCrashStore.Report =
        HostCrashStore.save(listOf(directory), "宿主版本=7.4.7.67\n进程=$pkg", Thread.currentThread(), error)!!

    @Test fun completeStackIncludesCauseSuppressedAndUnicode() {
        val error = IllegalStateException("最近历史播放异常", IllegalArgumentException("内层原因"))
        error.addSuppressed(UnsupportedOperationException("附加异常"))
        val saved = report(error)
        val text = saved.file.readText()
        assertTrue(text.contains("Caused by: java.lang.IllegalArgumentException: 内层原因"))
        assertTrue(text.contains("Suppressed: java.lang.UnsupportedOperationException: 附加异常"))
        assertTrue(text.contains("completeStackIncludesCauseSuppressedAndUnicode"))
        assertTrue(text.contains("进程=$pkg"))
        assertEquals(saved.file, HostCrashStore.pending(listOf(directory)).single().file)
        assertEquals("java.lang.IllegalStateException: 最近历史播放异常", HostCrashStore.pending(listOf(directory)).single().summary)
        assertFalse(directory.listFiles()!!.any { it.name.endsWith(".tmp") })
    }

    @Test fun unreadableDestinationFallsBackAndNoWritableDirectoryReturnsNull() {
        val blocked = File(directory, "not-a-directory").apply { writeText("file") }
        val backup = File(directory, "private")
        val saved = HostCrashStore.save(listOf(blocked, backup), "header", Thread.currentThread(), Error("failure"))!!
        assertEquals(backup, saved.file.parentFile)
        assertNull(HostCrashStore.save(listOf(blocked), "header", Thread.currentThread(), Error("failure")))
    }

    @Test fun pendingSurvivesRestartAndAcknowledgingDoesNotDeleteStacksOrNewCrashes() {
        val first = report()
        val second = report(NullPointerException("second"))
        val snapshot = HostCrashStore.pending(listOf(directory))
        val third = report(Error("third"))
        assertEquals(2, snapshot.size)
        HostCrashStore.acknowledge(snapshot)
        assertEquals(listOf(third.file), HostCrashStore.pending(listOf(directory)).map { it.file })
        assertTrue(first.file.isFile)
        assertTrue(second.file.isFile)
    }

    @Test fun malformedAndEscapingMarkersAndIncompleteStacksAreIgnored() {
        File(directory, "partial.tmp").writeText("not complete")
        File(directory, "bad.pending").writeText("invalid")
        File(directory, "escape.pending").writeText("file=../outside.txt")
        File(directory, "missing.pending").writeText("file=missing.txt")
        File(directory, "empty.txt").writeText("")
        File(directory, "empty.pending").writeText("file=empty.txt")
        assertTrue(HostCrashStore.pending(listOf(directory)).isEmpty())
    }

    @Test fun simultaneousReportsUseUniqueFilesAndMarkers() {
        val workers = (1..8).map { index -> Thread { report(IllegalStateException("$index")) } }
        workers.forEach { it.start() }
        workers.forEach { it.join() }
        assertEquals(8, HostCrashStore.pending(listOf(directory)).map { it.file.name }.distinct().size)
    }

    private fun host(version: Long = 75232, name: String = pkg): Context {
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app.packageManager).installPackage(PackageInfo().apply {
            packageName = name
            versionName = if (version == 74332L) "7.4.3.32" else if (version == 75232L) "7.5.2.32" else "7.4.9.64"
            longVersionCode = version
        })
        return object : ContextWrapper(app) {
            override fun getPackageName() = name
            override fun getApplicationContext(): Context = this
            override fun getFilesDir() = File(directory, "files").apply { mkdirs() }
            override fun getExternalMediaDirs(): Array<File> = arrayOf(File(directory, "media").apply { mkdirs() })
        }
    }

    private fun launch(args: ShortSeriesLaunchArgs, context: Context = host(), process: String = pkg): Boolean {
        val module = MainHook()
        StartupManualPlayback.install(module, javaClass.classLoader!!, pkg, process)
        if (module.hooks.isEmpty()) return false
        val method = NsShortVideoImpl::class.java.getDeclaredMethod("openShortSeriesActivity", ShortSeriesLaunchArgs::class.java)
        args.context = context
        var proceeded = 0
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = NsShortVideoImpl()
            override val args = listOf(args)
            override fun proceed(): Any? { proceeded++; return null }
        })
        assertEquals(1, proceeded)
        return true
    }

    @Test fun recentHistoryExplicitClickReleasesBeforeNativeLaunch() {
        assertTrue(StartupPlaybackBlock.holding())
        val args = ShortSeriesLaunchArgs().apply { pageRecorder!!.values["play_type"] = "click" }
        assertTrue(launch(args))
        assertFalse(StartupPlaybackBlock.holding())
        StartupPlaybackBlock.onUiStopped()
        assertFalse(StartupPlaybackBlock.holding())
    }

    @Test fun startupAutoEntryAndNonClickDoNotRelease() {
        val args = ShortSeriesLaunchArgs().apply { isAutoEnter = true; pageRecorder!!.values["play_type"] = "click" }
        assertTrue(launch(args))
        assertTrue(StartupPlaybackBlock.holding())
        ReflectionHelpers.getStaticField<MutableSet<String>>(StartupManualPlayback::class.java, "installed").clear()
        args.isAutoEnter = false
        args.pageRecorder!!.values["play_type"] = "auto"
        assertTrue(launch(args))
        assertTrue(StartupPlaybackBlock.holding())
    }

    @Test fun internationalHistoryClickAlsoReleases() {
        val name = "com.phoenix.read.oversea.gp"
        val ctx = host(74332, name)
        val module = MainHook()
        StartupManualPlayback.install(module, javaClass.classLoader!!, name, name)
        val value = ShortSeriesLaunchArgs().apply { context = ctx; pageRecorder!!.values["play_type"] = "click" }
        val method = NsShortVideoImpl::class.java.getDeclaredMethod("openShortSeriesActivity", ShortSeriesLaunchArgs::class.java)
        var observed = false
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = NsShortVideoImpl()
            override val args = listOf(value)
            override fun proceed(): Any? { observed = !StartupPlaybackBlock.holding(); return null }
        })
        assertTrue(observed)
    }

    @Test fun unknownVersionEmptySeriesAndAuxiliaryProcessDoNotRelease() {
        val args = ShortSeriesLaunchArgs().apply { pageRecorder!!.values["play_type"] = "click" }
        assertTrue(launch(args, host(74768)))
        assertTrue(StartupPlaybackBlock.holding())
        ReflectionHelpers.getStaticField<MutableSet<String>>(StartupManualPlayback::class.java, "installed").clear()
        args.seriesId = ""
        assertTrue(launch(args))
        assertTrue(StartupPlaybackBlock.holding())
        assertFalse(launch(args, process = "$pkg:download"))
    }

    @Test fun captureIsSynchronousDeduplicatedAndIndependentOfMasterToggle() {
        val ctx = host()
        set("pkg", pkg)
        set("process", "$pkg:download")
        set("context", ctx)
        Hooks.gMasterOn = false
        val error = IllegalStateException("完整异常", Error("cause"))
        HostCrashReporter.capture(Thread.currentThread(), error)
        val path = File(ctx.externalMediaDirs.first(), "K_红果logs/crash")
        assertEquals(1, HostCrashStore.pending(listOf(path)).size)
        HostCrashReporter.capture(Thread.currentThread(), error)
        assertEquals(1, HostCrashStore.pending(listOf(path)).size)
        assertTrue(HostCrashStore.pending(listOf(path)).single().file.readText().contains("$pkg:download"))
    }

    @Test fun primaryDispatchCapturesBeforeContinuingOriginalCrashHandling() {
        val module = MainHook()
        HostCrashReporter.install(module, pkg, pkg)
        val ctx = host()
        set("context", ctx)
        val method = Thread::class.java.getDeclaredMethod("dispatchUncaughtException", Throwable::class.java)
        val error = IllegalStateException("dispatch")
        val path = File(ctx.externalMediaDirs.first(), "K_红果logs/crash")
        var proceeded = 0
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = Thread.currentThread()
            override val args = listOf(error)
            override fun proceed(): Any? {
                assertEquals(1, HostCrashStore.pending(listOf(path)).size)
                proceeded++
                return "original-result"
            }
        }).also { assertEquals("original-result", it) }
        assertEquals(1, proceeded)
    }

    @Test fun fallbackPreservesExistingHandlerAndDoesNotDuplicateOnReinstall() {
        var calls = 0
        var received: Throwable? = null
        Thread.setDefaultUncaughtExceptionHandler { _, error -> calls++; received = error }
        val module = MainHook().apply { rejected.add("dispatchUncaughtException") }
        HostCrashReporter.install(module, pkg, pkg)
        set("context", host())
        val handler = Thread.getDefaultUncaughtExceptionHandler()!!
        HostCrashReporter.install(module, pkg, pkg)
        assertSame(handler, Thread.getDefaultUncaughtExceptionHandler())
        val error = IllegalArgumentException("test")
        handler.uncaughtException(Thread.currentThread(), error)
        assertEquals(1, calls)
        assertSame(error, received)
    }

    @Test fun blockedExternalDirectoryStillSavesPrivately() {
        val blocked = File(directory, "blocked-media").apply { writeText("blocked") }
        val ctx = object : ContextWrapper(host()) {
            override fun getPackageName() = pkg
            override fun getApplicationContext(): Context = this
            override fun getExternalMediaDirs(): Array<File> = arrayOf(blocked)
            override fun getFilesDir() = File(directory, "private-fallback").apply { mkdirs() }
        }
        set("pkg", pkg)
        set("process", pkg)
        set("context", ctx)
        HostCrashReporter.capture(Thread.currentThread(), Error("private fallback"))
        assertEquals(1, HostCrashStore.pending(listOf(File(ctx.filesDir, "K_红果logs/crash"))).size)
        assertEquals("blocked", blocked.readText())
    }

    @Test fun unavailableExternalDirectoryAccessRetainsPrivateFallbackCandidate() {
        val ctx = object : ContextWrapper(host()) {
            override fun getPackageName() = pkg
            override fun getApplicationContext(): Context = this
            override fun getExternalMediaDirs(): Array<File> = throw SecurityException("unavailable")
            override fun getFilesDir() = File(directory, "private-fallback")
        }
        set("pkg", pkg)
        set("context", ctx)
        val candidates = ReflectionHelpers.callInstanceMethod<List<File>>(HostCrashReporter, "directories")
        assertEquals(listOf(File("/storage/emulated/0/Android/media/$pkg/K_红果logs/crash"),
            File(ctx.filesDir, "K_红果logs/crash")), candidates)
        assertFalse(ctx.filesDir.exists())
    }

    @Test fun replacementHandlerIsWrappedAndOriginalFailureStillPropagates() {
        Thread.setDefaultUncaughtExceptionHandler { _, _ -> }
        val module = MainHook().apply { rejected.add("dispatchUncaughtException") }
        HostCrashReporter.install(module, pkg, pkg)
        set("context", host())
        val failure = IllegalStateException("delegate failure")
        var received: Throwable? = null
        val replacement = Thread.UncaughtExceptionHandler { _, error -> received = error; throw failure }
        var wrapped: Thread.UncaughtExceptionHandler? = null
        var proceeded = 0
        val method = Thread::class.java.getDeclaredMethod("setDefaultUncaughtExceptionHandler", Thread.UncaughtExceptionHandler::class.java)
        module.hooks.getValue(method).intercept(object : XposedInterface.Chain {
            override val thisObject = Thread.currentThread()
            override val args = listOf(replacement)
            override fun proceed(): Any? = error("original args must be wrapped")
            override fun proceed(args: Array<Any?>): Any? {
                proceeded++
                wrapped = args[0] as Thread.UncaughtExceptionHandler
                return null
            }
        })
        val error = Error("uncaught")
        assertSame(failure, runCatching { wrapped!!.uncaughtException(Thread.currentThread(), error) }.exceptionOrNull())
        assertEquals(1, proceeded)
        assertSame(error, received)
    }

    @Test fun nextResumeShowsReportAndCopyUsesRealFilePath() {
        val ctx = host()
        val report = HostCrashStore.save(listOf(File(ctx.externalMediaDirs.first(), "K_红果logs/crash")),
            "宿主=com.phoenix.read | 版本=7.5.2.32(75232)\nprior session", Thread.currentThread(), Error("prior crash"))!!
        get<MutableSet<String>>("captured").clear()
        val module = MainHook()
        HostCrashReporter.install(module, pkg, pkg)
        set("context", ctx)
        ReflectionHelpers.setField(activity, "mComponent", android.content.ComponentName(pkg, Activity::class.java.name))
        val activityContext = object : ContextWrapper(activity.baseContext) {
            override fun getPackageName() = pkg
            override fun getApplicationContext(): Context = ctx
        }
        ReflectionHelpers.setField(activity, "mBase", activityContext)
        activity.window.decorView.dispatchWindowFocusChanged(true)
        assertEquals(pkg, activity.packageName)
        assertTrue(activity.hasWindowFocus())
        val method = Instrumentation::class.java.getDeclaredMethod("callActivityOnResume", Activity::class.java)
        val hook = module.hooks.getValue(method)
        fun resume() {
            hook.intercept(object : XposedInterface.Chain {
                override val thisObject = Instrumentation()
                override val args = listOf(activity)
                override fun proceed(): Any? = null
            })
        }
        resume()
        repeat(100) {
            if (ShadowDialog.getLatestDialog() == null) {
                Thread.sleep(10)
                Shadows.shadowOf(Looper.getMainLooper()).idle()
            }
        }
        val dialog = ShadowDialog.getLatestDialog() as SmoothDialog
        assertTrue(dialog.isShowing)
        assertEquals("检测到异常闪退", Shadows.shadowOf(dialog).title.toString())
        assertTrue(dialog.window!!.decorView.findViewWithTag<TextView>("KEJIYU_CRASH_PATH").text.contains(report.file.absolutePath))
        dialog.findViewById<Button>(android.R.id.button1).performClick()
        val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        assertEquals(report.file.absolutePath, clipboard.primaryClip!!.getItemAt(0).text.toString())
        assertTrue(report.file.isFile)
        resume()
        Shadows.shadowOf(Looper.getMainLooper()).idleFor(java.time.Duration.ofMillis(400))
        assertFalse(dialog.isShowing)
    }

    @Test fun diagnosticSnapshotHasBuildContextAndNoPrivatePreferenceDump() {
        val ctx = host()
        val prefs = ctx.getSharedPreferences("diag-test-prefs", 0)
        prefs.edit().clear().putBoolean("liquid_glass_bar", true)
            .putString("password", "secret-private-value")
            .putString("user_input", "do-not-copy-me").commit()
        Hooks.gPrefs = prefs
        xyz.kejiyu.hongguo.HostCrashDiagnostics.event("layout-editor-cancel")
        val text = xyz.kejiyu.hongguo.HostCrashDiagnostics.snapshot(ctx)
        assertTrue(text.contains("test-diagnostic-build"))
        assertTrue(text.contains("liquid_glass_bar=true"))
        assertTrue(text.contains("layout-editor-cancel"))
        assertFalse(text.contains("secret-private-value"))
        assertFalse(text.contains("do-not-copy-me"))
        prefs.edit().clear().commit()
    }

    @Test @Config(sdk = [34]) fun lowMemoryExitIsNotACrashAlert() {
        assertNull(xyz.kejiyu.hongguo.HostCrashDiagnostics.exitLabel(android.app.ApplicationExitInfo.REASON_LOW_MEMORY))
    }

    @Test fun diagnosticTrailIsBoundedAndRejectsFreeformUserContent() {
        repeat(80) { xyz.kejiyu.hongguo.HostCrashDiagnostics.event("step-$it") }
        xyz.kejiyu.hongguo.HostCrashDiagnostics.event("https://private.example/input")
        val rows = xyz.kejiyu.hongguo.HostCrashDiagnostics.recent()
        assertEquals(32, rows.size)
        assertTrue(rows.last().endsWith("step-79"))
        assertFalse(rows.any { it.contains("private.example") })
    }

    @Test @Config(sdk = [34]) fun systemExitMetadataIsSavedOnceAndUserStopIsNotCalledACrash() {
        val ctx = host()
        val manager = ctx.getSystemService(Context.ACTIVITY_SERVICE) as android.app.ActivityManager
        ctx.getSharedPreferences("kejiyu_crash_diagnostics", 0).edit().clear().commit()
        val record = android.app.ApplicationExitInfo()
        ReflectionHelpers.callInstanceMethod<Void>(record, "setPid", ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, 1234))
        ReflectionHelpers.callInstanceMethod<Void>(record, "setProcessName", ReflectionHelpers.ClassParameter.from(String::class.java, pkg))
        ReflectionHelpers.callInstanceMethod<Void>(record, "setReason", ReflectionHelpers.ClassParameter.from(Int::class.javaPrimitiveType, android.app.ApplicationExitInfo.REASON_CRASH_NATIVE))
        ReflectionHelpers.callInstanceMethod<Void>(record, "setTimestamp", ReflectionHelpers.ClassParameter.from(Long::class.javaPrimitiveType, System.currentTimeMillis()))
        Shadows.shadowOf(manager).addApplicationExitInfo(record)
        val dirs = listOf(File(directory, "system-exits"))
        xyz.kejiyu.hongguo.HostCrashDiagnostics.collectExits(ctx, pkg, pkg, dirs)
        assertEquals(1, HostCrashStore.pending(dirs).size)
        val text = HostCrashStore.pending(dirs).single().file.readText()
        assertTrue(text.contains("系统记录native崩溃"))
        assertTrue(text.contains("不是本模块捕获的异常堆栈"))
        xyz.kejiyu.hongguo.HostCrashDiagnostics.collectExits(ctx, pkg, pkg, dirs)
        assertEquals(1, HostCrashStore.pending(dirs).size)
        assertNull(xyz.kejiyu.hongguo.HostCrashDiagnostics.exitLabel(android.app.ApplicationExitInfo.REASON_USER_REQUESTED))
    }
}
