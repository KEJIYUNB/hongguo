package xyz.kejiyu.hongguo

import android.os.Build
import android.os.Process
import android.os.SystemClock
import android.util.Log
import java.io.File
import java.io.FileWriter
import java.io.BufferedWriter
import java.io.PrintWriter
import java.io.StringWriter
import java.text.SimpleDateFormat
import java.util.Date
import java.util.LinkedHashMap
import java.util.Locale
import java.util.TimeZone
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

object LogUtil {

    private const val LOG_TAG = "ZongHe"
    private const val LOG_ROOT = "/storage/emulated/0/Android/media"
    private const val LOG_DIR_NAME = "K_红果logs"
    private const val LOG_RETENTION_MS = 24L * 60L * 60L * 1000L
    private const val LOG_ROTATION_MS = 60L * 60L * 1000L
    private const val CLEANUP_INTERVAL_MS = 10L * 60L * 1000L
    private const val MAX_LOG_FILE_BYTES = 8L * 1024L * 1024L
    private const val FILE_TIME_LENGTH = 19

    @Volatile private var logFile: File? = null
    private var logDir: File? = null
    private var currentLogDir: String = "$LOG_ROOT/xyz.kejiyu.hongguo/$LOG_DIR_NAME"
    private var writer: BufferedWriter? = null
    private var initialized = false
    private var processName = "unknown"
    private var safeProcessName = "unknown"
    private var ownerPackage = "xyz.kejiyu.hongguo"
    private var sessionId = "unknown"
    private var sessionStartedElapsed = 0L
    private var fileOpenedAt = 0L
    private var lastCleanupAt = 0L
    private var sequence = 0L
    private var rotationIndex = 0
    private val timeFormat = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS Z", Locale.getDefault())
    private val fileFormat = SimpleDateFormat("yyyyMMdd_HHmmss_SSS", Locale.US)
    private val counters = ConcurrentHashMap<String, AtomicLong>()
    private val levelCounters = LinkedHashMap<String, Long>()
    private var lastDiagDump = 0L

    private data class LogRecord(
        val level: String,
        val message: String,
        val time: Long,
        val elapsed: Long,
        val tid: Int,
        val thread: String,
    )

    private val initQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    private val drainQueued = java.util.concurrent.atomic.AtomicBoolean(false)
    private val pendingLogs = java.util.concurrent.ArrayBlockingQueue<LogRecord>(2048)
    private val droppedLogs = AtomicLong()
    private val ioWorker = java.util.concurrent.ScheduledThreadPoolExecutor(1) { task ->
        Thread(task, "KEJIYU-LogWriter").apply { isDaemon = true }
    }

    fun init(process: String? = null) {
        if (!initQueued.compareAndSet(false, true)) return
        ioWorker.execute {
            initializeLog(process)
            if (!initialized) initQueued.set(false)
        }
    }

    private fun initializeLog(process: String?) {
        if (initialized) return
        val now = System.currentTimeMillis()
        processName = process?.takeIf { it.isNotBlank() } ?: "unknown"
        val processPackage = processName.substringBefore(':').takeIf { it.isNotBlank() }
        ownerPackage = when (processPackage) {
            "com.phoenix.read", "com.phoenix.read.oversea.gp", "xyz.kejiyu.hongguo" -> processPackage
            else -> "xyz.kejiyu.hongguo"
        }
        safeProcessName = processName.replace(Regex("[^A-Za-z0-9._-]"), "_").takeLast(56)
        sessionStartedElapsed = SystemClock.elapsedRealtime()
        sessionId = "${fileFormat.format(Date(now))}-${Process.myPid()}"
        currentLogDir = "$LOG_ROOT/$ownerPackage/$LOG_DIR_NAME"
        try {
            val dir = File(currentLogDir)
            if (!dir.exists() && !dir.mkdirs()) Log.w(LOG_TAG, "无法创建日志目录: $currentLogDir")
            logDir = dir
            val deleted = cleanupExpiredLogs(dir, now)
            openNewFile(now)
            initialized = true
            write("INFO", "════════════════ 日志会话开始 ════════════════")
            write("INFO", "会话=$sessionId | 日志序号从1开始 | 已清理过期文件=$deleted")
            write("INFO", "模块=${BuildConfig.APPLICATION_ID} | versionName=${BuildConfig.VERSION_NAME} | versionCode=${BuildConfig.VERSION_CODE}")
            write("INFO", "进程=$processName | owner=$ownerPackage | pid=${Process.myPid()} | uid=${Process.myUid()}")
            write("INFO", "设备=${Build.MANUFACTURER}/${Build.BRAND} ${Build.MODEL} | device=${Build.DEVICE} | product=${Build.PRODUCT}")
            write("INFO", "系统=Android ${Build.VERSION.RELEASE} | SDK=${Build.VERSION.SDK_INT} | display=${Build.DISPLAY} | fingerprint=${Build.FINGERPRINT}")
            write("INFO", "架构=${Build.SUPPORTED_ABIS.joinToString()} | locale=${Locale.getDefault()} | timezone=${TimeZone.getDefault().id}")
            write("INFO", "运行时=${System.getProperty("java.vm.name")} ${System.getProperty("java.vm.version")} | availableProcessors=${Runtime.getRuntime().availableProcessors()}")
            write("INFO", "保留策略=仅最近24小时 | 单文件轮转=1小时或8MiB | 清理检查=10分钟")
            write("INFO", "日志文件=${logFile?.absolutePath}")
            write("INFO", "════════════════ 初始化信息结束 ════════════════")
        } catch (t: Throwable) {
            closeWriter()
            initialized = false
            Log.e(LOG_TAG, "日志文件初始化失败", t)
        }
    }

    fun info(msg: String) {
        write("INFO", msg)
        Log.i(LOG_TAG, msg)
    }

    fun warn(msg: String) {
        val full = "$msg | source=${callerLocation()}"
        write("WARN", full)
        Log.w(LOG_TAG, full)
    }

    fun error(msg: String, t: Throwable? = null) {
        val source = callerLocation()
        val full = if (t == null) "$msg | source=$source" else "$msg | type=${t.javaClass.name} | message=${t.message ?: "(无)"} | source=$source"
        write("ERROR", full)
        if (t != null) write("ERROR", stackTraceText(t))
        Log.e(LOG_TAG, full, t)
    }

    fun debug(msg: String) {
        write("DEBUG", msg)
        Log.d(LOG_TAG, msg)
    }

    fun incr(key: String) {
        counters.computeIfAbsent(key) { AtomicLong() }.incrementAndGet()
    }

    private val diagQueued = java.util.concurrent.atomic.AtomicBoolean(false)

    fun diagDump(force: Boolean = false) {
        if (!diagQueued.compareAndSet(false, true)) return
        ioWorker.execute {
            try { dumpDiagnostics(force) } finally { diagQueued.set(false) }
        }
    }

    private fun dumpDiagnostics(force: Boolean) {
        val nowElapsed = SystemClock.elapsedRealtime()
        if (!force && nowElapsed - lastDiagDump < 10000L) return
        lastDiagDump = nowElapsed
        val runtime = Runtime.getRuntime()
        val usedHeap = runtime.totalMemory() - runtime.freeMemory()
        val dirFiles = try {
            logDir?.listFiles()?.filter { it.isFile && it.name.endsWith(".log", true) }.orEmpty()
        } catch (_: Throwable) {
            emptyList()
        }
        val totalLogBytes = dirFiles.sumOf { it.length() }
        write("DIAG", "════════════════ 运行诊断 ════════════════")
        write("DIAG", "session=$sessionId | sessionUptime=${formatDuration(nowElapsed - sessionStartedElapsed)} | deviceUptime=${formatDuration(SystemClock.elapsedRealtime())}")
        write("DIAG", "pid=${Process.myPid()} | tid=${Process.myTid()} | thread=${Thread.currentThread().name} | activeThreads=${Thread.activeCount()}")
        write("DIAG", "heapUsed=${formatBytes(usedHeap)} | heapAllocated=${formatBytes(runtime.totalMemory())} | heapMax=${formatBytes(runtime.maxMemory())} | heapFree=${formatBytes(runtime.freeMemory())}")
        write("DIAG", "activeFile=${logFile?.name ?: "(无)"} | activeBytes=${formatBytes(logFile?.length() ?: 0L)} | retainedFiles=${dirFiles.size} | retainedBytes=${formatBytes(totalLogBytes)}")
        write("DIAG", "levels=${formatMap(levelCounters)}")
        write("DIAG", "events=${formatCounters()}")
        write("DIAG", "════════════════ 诊断信息结束 ════════════════")
    }

    fun flush() {
        ioWorker.execute { drainLogQueue() }
    }

    fun getFilePath(): String = logFile?.absolutePath ?: "(初始化中)"

    private fun write(level: String, message: String) {
        val record = LogRecord(level, message, System.currentTimeMillis(), SystemClock.elapsedRealtime(),
            Process.myTid(), Thread.currentThread().name)
        if (!pendingLogs.offer(record)) {
            droppedLogs.incrementAndGet()
            return
        }
        if (drainQueued.compareAndSet(false, true)) {
            ioWorker.schedule({ drainLogQueue() }, 120L, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
    }

    private fun drainLogQueue() {
        try {
            if (initialized) maintainFiles(System.currentTimeMillis())
            var count = 0
            while (count++ < 256) {
                val record = pendingLogs.poll() ?: break
                if (!initialized) continue
                levelCounters[record.level] = (levelCounters[record.level] ?: 0L) + 1L
                val lines = record.message.replace("\r\n", "\n").replace('\r', '\n').split('\n')
                for (line in lines) {
                    sequence++
                    val elapsed = (record.elapsed - sessionStartedElapsed).coerceAtLeast(0L)
                    val prefix = "[${timeFormat.format(Date(record.time))}] [${sequence.toString().padStart(7, '0')}] [${record.level.padEnd(5)}] [pid=${Process.myPid()} tid=${record.tid}] [${record.thread}] [+${formatElapsed(elapsed)}]"
                    writeDirect("$prefix $line")
                }
            }
            val dropped = droppedLogs.getAndSet(0L)
            if (dropped > 0L && initialized) writeDirect("[WARN] 日志队列过载，已跳过 $dropped 条，界面线程未等待磁盘")
            writer?.flush()
        } catch (t: Throwable) {
            Log.e(LOG_TAG, "后台日志写入失败", t)
        } finally {
            drainQueued.set(false)
            if (pendingLogs.isNotEmpty() && drainQueued.compareAndSet(false, true)) {
                ioWorker.schedule({ drainLogQueue() }, 120L, java.util.concurrent.TimeUnit.MILLISECONDS)
            }
        }
    }

    private fun maintainFiles(now: Long) {
        var rotationReason: String? = null
        val active = logFile
        if (writer == null || active == null) rotationReason = "writer-unavailable"
        else if (now - fileOpenedAt >= LOG_ROTATION_MS) rotationReason = "hourly"
        else if (active.length() >= MAX_LOG_FILE_BYTES) rotationReason = "size-limit"
        if (rotationReason != null) {
            closeWriter()
            openNewFile(now)
            sequence++
            val prefix = "[${timeFormat.format(Date(now))}] [${sequence.toString().padStart(7, '0')}] [INFO ] [pid=${Process.myPid()} tid=${Process.myTid()}] [${Thread.currentThread().name}] [+${formatElapsed(SystemClock.elapsedRealtime() - sessionStartedElapsed)}]"
            writeDirect("$prefix 日志文件已轮转 | reason=$rotationReason | index=$rotationIndex | file=${logFile?.name}")
        }
        if (now - lastCleanupAt >= CLEANUP_INTERVAL_MS) {
            val deleted = logDir?.let { cleanupExpiredLogs(it, now) } ?: 0
            lastCleanupAt = now
            if (deleted > 0) {
                sequence++
                val prefix = "[${timeFormat.format(Date(now))}] [${sequence.toString().padStart(7, '0')}] [INFO ] [pid=${Process.myPid()} tid=${Process.myTid()}] [${Thread.currentThread().name}] [+${formatElapsed(SystemClock.elapsedRealtime() - sessionStartedElapsed)}]"
                writeDirect("$prefix 日志保留清理完成 | deleted=$deleted | retention=24h")
            }
        }
    }

    private fun openNewFile(now: Long) {
        val dir = logDir ?: File(currentLogDir).also { logDir = it }
        if (!dir.exists()) dir.mkdirs()
        rotationIndex++
        val name = "${fileFormat.format(Date(now))}_${safeProcessName}_${Process.myPid()}_${rotationIndex.toString().padStart(3, '0')}.log"
        val file = File(dir, name)
        logFile = file
        writer = BufferedWriter(FileWriter(file, true), 32768)
        fileOpenedAt = now
    }

    private fun cleanupExpiredLogs(dir: File, now: Long): Int {
        val cutoff = now - LOG_RETENTION_MS
        var deleted = 0
        try {
            dir.listFiles()?.forEach { file ->
                if (!file.isFile || !file.name.endsWith(".log", true) || file == logFile) return@forEach
                val createdAt = logStartTime(file)
                if (createdAt > 0L && createdAt < cutoff && file.delete()) deleted++
            }
        } catch (t: Throwable) {
            Log.w(LOG_TAG, "清理过期日志失败: ${t.javaClass.simpleName}: ${t.message}")
        }
        return deleted
    }

    private fun logStartTime(file: File): Long {
        val fromName = try {
            if (file.name.length >= FILE_TIME_LENGTH) fileFormat.parse(file.name.substring(0, FILE_TIME_LENGTH))?.time ?: 0L else 0L
        } catch (_: Throwable) {
            0L
        }
        return if (fromName > 0L) fromName else file.lastModified()
    }

    private fun writeDirect(text: String) {
        writer?.apply {
            write(text)
            write("\n")
        }
    }

    private fun closeWriter() {
        try {
            writer?.flush()
            writer?.close()
        } catch (_: Throwable) {
        } finally {
            writer = null
        }
    }

    private fun callerLocation(): String {
        return try {
            val frame = Throwable().stackTrace.firstOrNull {
                it.className != LogUtil::class.java.name && !it.className.startsWith("java.lang.Thread") && !it.className.startsWith("kotlin.")
            }
            if (frame == null) "unknown" else "${frame.className}.${frame.methodName}(${frame.fileName ?: "Unknown"}:${frame.lineNumber})"
        } catch (_: Throwable) {
            "unknown"
        }
    }

    private fun stackTraceText(t: Throwable): String {
        return try {
            val sw = StringWriter()
            t.printStackTrace(PrintWriter(sw))
            sw.toString().trimEnd()
        } catch (_: Throwable) {
            "${t.javaClass.name}: ${t.message}"
        }
    }

    private fun formatElapsed(ms: Long): String {
        val safe = ms.coerceAtLeast(0L)
        return "%06d.%03ds".format(Locale.US, safe / 1000L, safe % 1000L)
    }

    private fun formatDuration(ms: Long): String {
        val seconds = ms.coerceAtLeast(0L) / 1000L
        val hours = seconds / 3600L
        val minutes = seconds % 3600L / 60L
        val remainSeconds = seconds % 60L
        return "%02d:%02d:%02d".format(Locale.US, hours, minutes, remainSeconds)
    }

    private fun formatBytes(bytes: Long): String {
        if (bytes < 1024L) return "${bytes}B"
        if (bytes < 1024L * 1024L) return "%.2fKiB".format(Locale.US, bytes / 1024.0)
        return "%.2fMiB".format(Locale.US, bytes / (1024.0 * 1024.0))
    }

    private fun formatMap(values: Map<String, Long>): String {
        if (values.isEmpty()) return "(empty)"
        return values.entries.sortedBy { it.key }.joinToString(" | ") { "${it.key}=${it.value}" }
    }

    private fun formatCounters(): String {
        if (counters.isEmpty()) return "(empty)"
        return counters.entries.sortedBy { it.key }.joinToString(" | ") { "${it.key}=${it.value.get()}" }
    }
}
