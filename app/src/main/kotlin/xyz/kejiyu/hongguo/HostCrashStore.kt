package xyz.kejiyu.hongguo

import java.io.File
import java.io.FileOutputStream
import java.io.OutputStreamWriter
import java.io.PrintWriter
import java.util.Properties
import java.util.UUID

internal object HostCrashStore {
    data class Report(val marker: File, val file: File, val summary: String)

    fun save(directories: List<File>, header: String, thread: Thread, error: Throwable): Report? {
        for (directory in directories.distinctBy { it.absolutePath }) {
            var temporary: File? = null
            var pending: File? = null
            try {
                require(directory.isDirectory || directory.mkdirs())
                val id = "crash_${System.currentTimeMillis()}_${UUID.randomUUID()}"
                val file = File(directory, "$id.txt")
                temporary = File(directory, "$id.tmp")
                val summary = "${error.javaClass.name}: ${error.message.orEmpty()}"
                FileOutputStream(temporary).use { stream ->
                    val writer = PrintWriter(OutputStreamWriter(stream, Charsets.UTF_8))
                    writer.println(header)
                    writer.println("线程=${thread.name} | id=${thread.id}")
                    writer.println("异常=$summary")
                    writer.println("以下为完整 Java 未捕获异常堆栈，包含 cause 与 suppressed：")
                    error.printStackTrace(writer)
                    writer.flush()
                    check(!writer.checkError())
                    stream.fd.sync()
                }
                check(temporary.renameTo(file))
                val marker = File(directory, "$id.pending")
                pending = File(directory, "$id.pending.tmp")
                FileOutputStream(pending).use { stream ->
                    val writer = OutputStreamWriter(stream, Charsets.UTF_8)
                    Properties().apply {
                        setProperty("file", file.name)
                        setProperty("summary", summary)
                    }.store(writer, null)
                    writer.flush()
                    stream.fd.sync()
                }
                check(pending.renameTo(marker))
                return Report(marker, file, summary)
            } catch (_: Throwable) {
                runCatching { temporary?.delete() }
                runCatching { pending?.delete() }
            }
        }
        return null
    }

    fun pending(directories: List<File>): List<Report> = directories.distinctBy { it.absolutePath }.flatMap { directory ->
        runCatching {
            directory.listFiles().orEmpty().filter { it.isFile && it.name.endsWith(".pending") }.mapNotNull { marker ->
                runCatching {
                    val properties = Properties().apply { marker.reader(Charsets.UTF_8).use { load(it) } }
                    val file = File(directory, properties.getProperty("file") ?: return@mapNotNull null)
                    if (file.canonicalFile.parentFile != directory.canonicalFile || !file.isFile || file.length() == 0L) null
                    else Report(marker, file, properties.getProperty("summary").orEmpty())
                }.getOrNull()
            }
        }.getOrDefault(emptyList())
    }.sortedBy { it.file.name }

    fun acknowledge(reports: List<Report>) {
        reports.forEach { runCatching { it.marker.delete() } }
    }
}
