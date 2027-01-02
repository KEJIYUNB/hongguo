package xyz.kejiyu.hongguo

import android.app.Activity
import android.app.ActivityManager
import android.app.ApplicationExitInfo
import android.content.Context
import android.os.Build
import android.os.Debug
import android.os.SystemClock
import java.io.File
import java.util.ArrayDeque
import xyz.kejiyu.hongguo.hooks.Hooks
import xyz.kejiyu.hongguo.hooks.LiquidGlassBar
import xyz.kejiyu.hongguo.hooks.PlayerLayoutEditor

internal object HostCrashDiagnostics {
    private val started = SystemClock.elapsedRealtime()
    private val trail = ArrayDeque<String>()
    @Volatile private var activityState = "unknown"
    private val switches = setOf("liquid_glass_bar", "progress_pin_on_swipe", "double_tap_comment",
        "watch_stat_boost_enabled", "player_bar", "bottom_tabs_hide", "control_hide", "video_info_hide")

    fun event(name: String) {
        if (!name.matches(Regex("[a-zA-Z0-9:_-]{1,96}"))) return
        synchronized(trail) {
            if (trail.size >= 32) trail.removeFirst()
            trail.addLast("+${SystemClock.elapsedRealtime() - started}ms $name")
        }
    }

    fun activity(activity: Activity, state: String) {
        activityState = "${activity.javaClass.name} $state"
        event("activity-$state")
    }

    internal fun recent(): List<String> = synchronized(trail) { trail.toList() }

    fun snapshot(context: Context?): String = runCatching {
        val runtime = Runtime.getRuntime()
        val prefs = runCatching { Hooks.gPrefs?.all }.getOrNull().orEmpty()
        val flags = switches.sorted().joinToString { key ->
            "$key=${prefs[key]?.takeIf { it is Boolean } ?: "unset"}"
        }
        val layoutCount = runCatching {
            org.json.JSONObject(prefs["player_layout_transforms_v1"] as? String ?: "{}").length()
        }.getOrDefault(-1)
        """诊断构建=${BuildConfig.DIAGNOSTIC_BUILD_ID} | UTC | schema=2
进程存活=${SystemClock.elapsedRealtime() - started}ms
界面=$activityState
功能状态=glass:${LiquidGlassBar.enabled},editor:${PlayerLayoutEditor.isOpen},layoutCount:$layoutCount
开关白名单=$flags
内存Java=used:${runtime.totalMemory() - runtime.freeMemory()},max:${runtime.maxMemory()}
内存Native=${Debug.getNativeHeapAllocatedSize()}
最近模块操作（最多32条；不记录输入文字、URL、账号或完整偏好）：
${recent().joinToString("\n")}
诊断边界=Java异常可在本进程同步记录；native/ANR仅在系统提供历史退出原因时下次启动补录，不保证有原生栈。"""
    }.getOrDefault("诊断附加信息不可用 | build=${BuildConfig.DIAGNOSTIC_BUILD_ID}")

    internal fun exitLabel(reason: Int): String? = when (reason) {
        ApplicationExitInfo.REASON_CRASH -> "系统记录Java崩溃"
        ApplicationExitInfo.REASON_CRASH_NATIVE -> "系统记录native崩溃"
        ApplicationExitInfo.REASON_ANR -> "系统记录ANR"
        else -> null
    }

    fun collectExits(context: Context, pkg: String, process: String, directories: List<File>) {
        if (Build.VERSION.SDK_INT < 30 || process != pkg) return
        val manager = context.getSystemService(Context.ACTIVITY_SERVICE) as? ActivityManager ?: return
        val prefs = context.getSharedPreferences("kejiyu_crash_diagnostics", Context.MODE_PRIVATE)
        val prior = prefs.getLong("exit_timestamp", 0L)
        val installAt = runCatching { context.packageManager.getPackageInfo(pkg, 0).lastUpdateTime }.getOrDefault(0L)
        val cutoff = maxOf(prior, installAt)
        val records = manager.getHistoricalProcessExitReasons(pkg, 0, 10).sortedBy { it.timestamp }
        var latest = prior
        for (record in records) {
            if (record.timestamp <= cutoff || record.processName != process) continue
            val label = exitLabel(record.reason)
            if (label == null) { latest = maxOf(latest, record.timestamp); continue }
            val fingerprint = "system-exit:${record.pid}:${record.timestamp}:${record.reason}"
            val marker = "system_exit_${record.timestamp}_${record.pid}_${record.reason}"
            if (directories.any { File(it, "$marker.seen").exists() }) {
                latest = maxOf(latest, record.timestamp)
                continue
            }
            val version = runCatching { context.packageManager.getPackageInfo(pkg, 0) }.getOrNull()
            val header = """KEJIYU 系统历史退出补录
时间=${java.util.Date(record.timestamp)}
宿主=$pkg | 版本=${version?.versionName}(${version?.longVersionCode})
进程=${record.processName} | priorPid=${record.pid}
当前读取模块=${BuildConfig.VERSION_NAME} | build=${BuildConfig.DIAGNOSTIC_BUILD_ID}
来源=ApplicationExitInfo | $fingerprint
原因=$label | status=${record.status} | importance=${record.importance}
内存=pss:${record.pss}KB,rss:${record.rss}KB
注意=这是系统保存的上次退出元数据，不是本模块捕获的异常堆栈；无法据此确定责任模块或当时操作。"""
            val saved = HostCrashStore.save(directories, header, Thread.currentThread(),
                IllegalStateException(label).apply { stackTrace = emptyArray() }) ?: break
            runCatching { File(saved.file.parentFile, "$marker.seen").writeText(fingerprint) }
            latest = maxOf(latest, record.timestamp)
        }
        if (latest > prior) prefs.edit().putLong("exit_timestamp", latest).commit()
    }
}
