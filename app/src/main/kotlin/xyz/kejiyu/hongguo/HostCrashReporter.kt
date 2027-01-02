package xyz.kejiyu.hongguo

import android.app.Activity
import android.app.Application
import android.app.Instrumentation
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Handler
import android.os.Looper
import android.os.Process
import android.widget.Toast
import io.github.libxposed.api.XposedInterface
import java.io.File
import java.lang.ref.WeakReference
import java.util.Date
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import xyz.kejiyu.hongguo.hooks.CrashDialogs

internal object HostCrashReporter {
    private val hooked = HashSet<String>()
    private val captured = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    private val capturing = AtomicBoolean(false)
    private val reading = AtomicBoolean(false)
    private val worker = Executors.newSingleThreadExecutor { task -> Thread(task, "KEJIYU-CrashNotice").apply { isDaemon = true } }
    @Volatile private var pkg = ""
    @Volatile private var process = ""
    @Volatile private var context: Context? = null
    @Volatile private var lastError: Throwable? = null
    private var application: Application? = null
    private var current = WeakReference<Activity>(kotlin.run { null })
    private var shown = false
    private var fallbackInstalled = false
    private val main by lazy { Handler(Looper.getMainLooper()) }
    private val lifecycle = object : Application.ActivityLifecycleCallbacks {
        override fun onActivityCreated(activity: Activity, state: android.os.Bundle?) { HostCrashDiagnostics.activity(activity, "created") }
        override fun onActivityStarted(activity: Activity) {}
        override fun onActivityResumed(activity: Activity) { resumed(activity) }
        override fun onActivityPaused(activity: Activity) { HostCrashDiagnostics.activity(activity, "paused"); if (current.get() === activity) current.clear() }
        override fun onActivityStopped(activity: Activity) {}
        override fun onActivitySaveInstanceState(activity: Activity, state: android.os.Bundle) {}
        override fun onActivityDestroyed(activity: Activity) { HostCrashDiagnostics.activity(activity, "destroyed"); if (current.get() === activity) current.clear() }
    }

    private fun directories(): List<File> {
        val external = runCatching { context?.externalMediaDirs?.firstOrNull() }.getOrNull()
        val privateDirectory = runCatching { context?.filesDir?.let { File(it, "K_红果logs/crash") } }.getOrNull()
        return listOfNotNull(external?.let { File(it, "K_红果logs/crash") }
            ?: File("/storage/emulated/0/Android/media/$pkg/K_红果logs/crash"), privateDirectory)
    }

    private fun sameHost(file: File): Boolean {
        val version = runCatching {
            val info = context?.packageManager?.getPackageInfo(pkg, 0) ?: return@runCatching null
            "${info.versionName}(${info.longVersionCode})"
        }.getOrNull() ?: return true
        val head = runCatching { file.bufferedReader(Charsets.UTF_8).use { reader -> (1..8).mapNotNull { reader.readLine() } } }
            .getOrNull() ?: return true
        return head.any { it.contains("版本=$version") }
    }

    internal fun capture(thread: Thread, error: Throwable) {
        if (pkg.isEmpty() || lastError === error || !capturing.compareAndSet(false, true)) return
        try {
            if (lastError === error) return
            val app = context ?: runCatching {
                Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context
            }.getOrNull()?.takeIf { it.packageName == pkg }
            if (app != null) context = app.applicationContext ?: app
            val version = runCatching { app?.packageManager?.getPackageInfo(pkg, 0) }.getOrNull()
            val header = """KEJIYU 宿主异常记录
时间=${Date()}
宿主=$pkg | 版本=${version?.versionName ?: "未知"}(${version?.longVersionCode ?: -1})
进程=$process | pid=${Process.myPid()} | uid=${Process.myUid()}
模块=${BuildConfig.VERSION_NAME}(${BuildConfig.VERSION_CODE})
系统=Android ${Build.VERSION.RELEASE} | SDK=${Build.VERSION.SDK_INT}
设备=${Build.MANUFACTURER} ${Build.MODEL} | ABI=${Build.SUPPORTED_ABIS.joinToString()}
捕获范围=Java/Kotlin 未捕获异常；不代表模块必然是崩溃原因
${HostCrashDiagnostics.snapshot(app)}
"""
            HostCrashStore.save(directories(), header, thread, error)?.let {
                lastError = error
                captured.add(it.file.absolutePath)
            }
        } catch (_: Throwable) {
        } finally {
            capturing.set(false)
        }
    }

    private class ForwardingHandler(val delegate: Thread.UncaughtExceptionHandler?) : Thread.UncaughtExceptionHandler {
        override fun uncaughtException(thread: Thread, error: Throwable) {
            capture(thread, error)
            if (delegate != null) delegate.uncaughtException(thread, error)
            else {
                Process.killProcess(Process.myPid())
                kotlin.system.exitProcess(10)
            }
        }
    }

    private fun bind(ctx: Context) {
        if (ctx.packageName != pkg) return
        context = ctx.applicationContext ?: ctx
        if (process != pkg) return
        val app = context as? Application ?: return
        if (application === app) return
        application?.unregisterActivityLifecycleCallbacks(lifecycle)
        app.registerActivityLifecycleCallbacks(lifecycle)
        application = app
    }

    private fun resumed(activity: Activity) {
        if (activity.packageName != pkg || process != pkg) return
        bind(activity)
        current = WeakReference(activity)
        HostCrashDiagnostics.activity(activity, "resumed")
        if (shown || !reading.compareAndSet(false, true)) return
        worker.execute {
            runCatching { HostCrashDiagnostics.collectExits(activity.applicationContext, pkg, process, directories()) }
            val reports = runCatching {
                val pending = HostCrashStore.pending(directories())
                val reclaimed = pending.filter { it.summary == "java.lang.IllegalStateException: 系统记录内存不足退出，非必然崩溃" }
                HostCrashStore.acknowledge(reclaimed)
                pending.filter { it !in reclaimed && it.file.absolutePath !in captured && sameHost(it.file) }
            }.getOrDefault(emptyList())
            main.post {
                reading.set(false)
                val owner = current.get()
                if (reports.isNotEmpty() && owner != null && !shown && !owner.isFinishing && !owner.isDestroyed) {
                    show(owner, reports)
                }
            }
        }
    }

    private fun show(activity: Activity, reports: List<HostCrashStore.Report>) {
        if (!activity.hasWindowFocus()) {
            main.postDelayed({ if (current.get() === activity && !shown && !activity.isFinishing && !activity.isDestroyed) show(activity, reports) }, 600L)
            return
        }
        try {
            val paths = reports.joinToString("\n") { it.file.absolutePath }
            CrashDialogs.reports(activity, reports, onCopy = {
                runCatching {
                    val clipboard = activity.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    clipboard.setPrimaryClip(ClipData.newPlainText("宿主异常堆栈路径", paths))
                }.fold(onSuccess = {
                    Toast.makeText(activity, "堆栈路径已复制", Toast.LENGTH_SHORT).show()
                    true
                }, onFailure = {
                    Toast.makeText(activity, "复制失败，可长按路径复制", Toast.LENGTH_LONG).show()
                    false
                })
            }, onAcknowledge = { acknowledge(reports) })
            shown = true
        } catch (_: Throwable) {
        }
    }

    private fun acknowledge(reports: List<HostCrashStore.Report>) { worker.execute { HostCrashStore.acknowledge(reports) } }

    internal fun prepareTest(activity: Activity): Boolean {
        if (pkg !in setOf("com.phoenix.read", "com.phoenix.read.oversea.gp") || process != pkg ||
            activity.packageName != pkg || activity.isFinishing || activity.isDestroyed) return false
        val dispatchId = "crash_${Thread::class.java.name}_dispatchUncaughtException_1"
        if (dispatchId !in hooked && Thread.getDefaultUncaughtExceptionHandler() !is ForwardingHandler) return false
        return runCatching { bind(activity); true }.getOrDefault(false)
    }

    fun install(module: MainHook, targetPackage: String, processName: String) {
        if (targetPackage !in setOf("com.phoenix.read", "com.phoenix.read.oversea.gp")) return
        pkg = targetPackage
        process = processName
        HostCrashDiagnostics.event("crash-monitor-install")
        fun hook(type: Class<*>, name: String, vararg params: Class<*>, action: (XposedInterface.Chain) -> Any?): Boolean {
            val id = "crash_${type.name}_${name}_${params.size}"
            if (id in hooked) return true
            return runCatching {
                module.hook(type.getDeclaredMethod(name, *params)).setId(id)
                    .setExceptionMode(XposedInterface.ExceptionMode.PROTECTIVE)
                    .intercept(XposedInterface.Hooker { action(it) })
                hooked.add(id)
                true
            }.getOrDefault(false)
        }
        val dispatch = hook(Thread::class.java, "dispatchUncaughtException", Throwable::class.java) { chain ->
            val thread = chain.thisObject as? Thread
            val error = chain.getArg(0) as? Throwable
            if (thread != null && error != null) capture(thread, error)
            chain.proceed()
        }
        if (!dispatch && !fallbackInstalled) {
            runCatching {
                hook(Thread::class.java, "setDefaultUncaughtExceptionHandler", Thread.UncaughtExceptionHandler::class.java) { chain ->
                    val handler = chain.getArg(0) as? Thread.UncaughtExceptionHandler
                    val args = chain.args.toTypedArray()
                    args[0] = if (handler is ForwardingHandler) handler else ForwardingHandler(handler)
                    chain.proceed(args)
                }
                val handler = Thread.getDefaultUncaughtExceptionHandler()
                if (handler !is ForwardingHandler) Thread.setDefaultUncaughtExceptionHandler(ForwardingHandler(handler))
                fallbackInstalled = true
            }
        }
        hook(Application::class.java, "attach", Context::class.java) { chain ->
            val result = chain.proceed()
            runCatching { (chain.thisObject as? Application)?.let { bind(it) } }
            result
        }
        hook(Instrumentation::class.java, "callApplicationOnCreate", Application::class.java) { chain ->
            runCatching { (chain.getArg(0) as? Application)?.let { bind(it) } }
            chain.proceed()
        }
        hook(Instrumentation::class.java, "callActivityOnResume", Activity::class.java) { chain ->
            val result = chain.proceed()
            runCatching { (chain.getArg(0) as? Activity)?.let { resumed(it) } }
            result
        }
        runCatching {
            (Class.forName("android.app.ActivityThread").getDeclaredMethod("currentApplication").invoke(null) as? Context)?.let { bind(it) }
        }
    }
}
