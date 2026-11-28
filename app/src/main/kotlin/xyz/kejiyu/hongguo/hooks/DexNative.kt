package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.content.pm.ApplicationInfo
import android.os.Build
import android.os.Process
import xyz.kejiyu.hongguo.LogUtil
import java.io.File
import java.io.FileOutputStream
import java.util.zip.ZipFile

internal object DexNative {
    @Volatile private var loaded = false

    @Synchronized
    fun ensure(context: Context, module: ApplicationInfo): Boolean {
        if (loaded) return true
        fun attempt(path: String?, library: Boolean = false): Boolean {
            if (path.isNullOrBlank()) return false
            return try {
                if (library) System.loadLibrary(path) else System.load(path)
                loaded = true
                LogUtil.info("DEX Native：加载成功 | source=$path")
                true
            } catch (e: Throwable) {
                LogUtil.debug("DEX Native：加载尝试失败 | source=$path | ${e.javaClass.simpleName}: ${e.message}")
                false
            }
        }
        if (attempt("dexkit", true)) return true
        module.nativeLibraryDir?.let {
            val lib = File(it, "libdexkit.so")
            if (lib.isFile && attempt(lib.absolutePath)) return true
        }
        val abis = if (Process.is64Bit()) Build.SUPPORTED_64_BIT_ABIS else Build.SUPPORTED_32_BIT_ABIS
        val apk = module.sourceDir ?: return false
        try {
            ZipFile(apk).use { zip ->
                for (abi in abis) {
                    val entry = zip.getEntry("lib/$abi/libdexkit.so") ?: continue
                    if (attempt("$apk!/${entry.name}")) return true
                    val dir = File(context.codeCacheDir, "kejiyu-dexkit").apply { mkdirs() }
                    val file = File(dir, "dexkit-${entry.crc}-$abi-${Process.myPid()}.so")
                    if (!file.isFile || file.length() != entry.size) {
                        val tmp = File.createTempFile("dexkit-", ".tmp", dir)
                        try {
                            zip.getInputStream(entry).use { input ->
                                FileOutputStream(tmp).use { output -> input.copyTo(output); output.fd.sync() }
                            }
                            check(tmp.length() == entry.size && tmp.setReadOnly()) { "DEX Native文件校验/只读设置失败" }
                            check(tmp.renameTo(file)) { "DEX Native文件发布失败" }
                        } finally {
                            tmp.delete()
                        }
                    }
                    if (attempt(file.absolutePath)) return true
                }
            }
        } catch (e: Throwable) {
            LogUtil.error("DEX Native：模块APK加载兜底失败", e)
        }
        LogUtil.warn("DEX Native：所有加载方式均失败，保留固定配置")
        return false
    }
}
