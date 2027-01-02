package xyz.kejiyu.hongguo.hooks

import android.content.SharedPreferences
import java.net.URI
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal object WebDavBackupStore {
    const val KEY_PREFIX = "webdav_backup_"
    const val DEFAULT_DIR = "hongguo"
    const val AUTO_OFF = "off"
    const val AUTO_TIMED = "timed"
    const val AUTO_CHANGE = "change"
    const val AUTO_MIN_MINUTES = 5
    const val AUTO_MAX_MINUTES = 10080
    const val AUTO_DEFAULT_MINUTES = 60
    private const val KEY_URL = KEY_PREFIX + "url"
    private const val KEY_USER = KEY_PREFIX + "user"
    private const val KEY_PASSWORD = KEY_PREFIX + "password"
    private const val KEY_DIR = KEY_PREFIX + "dir"
    private const val KEY_HISTORY = KEY_PREFIX + "history"
    private const val KEY_LAST_BACKUP = KEY_PREFIX + "last_backup_at"
    private const val KEY_LAST_RESTORE = KEY_PREFIX + "last_restore_at"
    private const val KEY_AUTO_MODE = KEY_PREFIX + "auto_mode"
    private const val KEY_AUTO_MINUTES = KEY_PREFIX + "auto_minutes"

    @Volatile internal var url: String = ""
    @Volatile internal var user: String = ""
    @Volatile internal var password: String = ""
    @Volatile internal var dir: String = DEFAULT_DIR
    @Volatile internal var history: Boolean = true
    @Volatile internal var lastBackupAt: Long = 0L
    @Volatile internal var lastRestoreAt: Long = 0L
    @Volatile internal var autoMode: String = AUTO_OFF
    @Volatile internal var autoMinutes: Int = AUTO_DEFAULT_MINUTES

    fun load(prefs: SharedPreferences) {
        url = prefs.getString(KEY_URL, "").orEmpty().trim()
        user = prefs.getString(KEY_USER, "").orEmpty().trim()
        password = prefs.getString(KEY_PASSWORD, "").orEmpty()
        dir = prefs.getString(KEY_DIR, DEFAULT_DIR).orEmpty().trim().ifEmpty { DEFAULT_DIR }
        history = prefs.getBoolean(KEY_HISTORY, true)
        lastBackupAt = prefs.getLong(KEY_LAST_BACKUP, 0L)
        lastRestoreAt = prefs.getLong(KEY_LAST_RESTORE, 0L)
        autoMode = normalizeMode(prefs.getString(KEY_AUTO_MODE, AUTO_OFF))
        autoMinutes = clampMinutes(prefs.getInt(KEY_AUTO_MINUTES, AUTO_DEFAULT_MINUTES))
    }

    fun save(prefs: SharedPreferences?, url: String, user: String, password: String, dir: String, history: Boolean) {
        val editor = prefs?.edit() ?: return
        editor
            .putString(KEY_URL, url.trim())
            .putString(KEY_USER, user.trim())
            .putString(KEY_PASSWORD, password)
            .putString(KEY_DIR, dir.trim().ifEmpty { DEFAULT_DIR })
            .putBoolean(KEY_HISTORY, history)
            .apply()
        load(prefs)
    }

    fun markBackup(prefs: SharedPreferences?, now: Long) {
        prefs?.edit()?.putLong(KEY_LAST_BACKUP, now)?.apply()
        lastBackupAt = now
    }

    fun markRestore(prefs: SharedPreferences?, now: Long) {
        prefs?.edit()?.putLong(KEY_LAST_RESTORE, now)?.apply()
        lastRestoreAt = now
    }

    fun saveAuto(prefs: SharedPreferences?, mode: String, minutes: Int) {
        val safeMode = normalizeMode(mode)
        val safeMinutes = clampMinutes(minutes)
        autoMode = safeMode
        autoMinutes = safeMinutes
        prefs?.edit()?.putString(KEY_AUTO_MODE, safeMode)?.putInt(KEY_AUTO_MINUTES, safeMinutes)?.apply()
    }

    fun autoSummary(): String = when (autoMode) {
        AUTO_TIMED -> "按时间 · 每 ${intervalText(autoMinutes)} 一次"
        AUTO_CHANGE -> "修改后 · 开关改动后自动备份"
        else -> "关闭 · 仅手动备份"
    }

    fun intervalText(minutes: Int): String = when {
        minutes % 1440 == 0 -> "${minutes / 1440} 天"
        minutes % 60 == 0 -> "${minutes / 60} 小时"
        else -> "$minutes 分钟"
    }

    private fun normalizeMode(value: String?): String = when (value) {
        AUTO_TIMED -> AUTO_TIMED
        AUTO_CHANGE -> AUTO_CHANGE
        else -> AUTO_OFF
    }

    private fun clampMinutes(value: Int): Int = value.coerceIn(AUTO_MIN_MINUTES, AUTO_MAX_MINUTES)

    fun validUrl(value: String): Boolean {
        val text = value.trim()
        if (text.length <= 8) return false
        if (!text.startsWith("https://", true) && !text.startsWith("http://", true)) return false
        return hostOf(text).isNotEmpty()
    }

    fun summary(): String {
        if (url.isBlank()) return "未配置 · 点开填写 WebDAV 地址、账号和密码"
        val host = hostOf(url)
        return when {
            lastBackupAt > 0L -> "已配置 $host · 上次备份 ${time(lastBackupAt)}"
            lastRestoreAt > 0L -> "已配置 $host · 上次恢复 ${time(lastRestoreAt)}"
            else -> "已配置 $host · 尚未备份"
        }
    }

    fun statusText(): String {
        val lines = ArrayList<String>()
        lines.add(if (url.isBlank()) "尚未配置服务器地址" else "服务器：$url")
        if (dir.isNotBlank()) lines.add("远程目录：$dir")
        if (autoMode != AUTO_OFF) lines.add("自动备份：${autoSummary()}")
        if (lastBackupAt > 0L) lines.add("上次备份：${time(lastBackupAt)}")
        if (lastRestoreAt > 0L) lines.add("上次恢复：${time(lastRestoreAt)}")
        return lines.joinToString("\n")
    }

    private fun hostOf(value: String): String = try {
        URI(value.trim()).host.orEmpty()
    } catch (_: Throwable) {
        ""
    }

    private fun time(value: Long): String = try {
        SimpleDateFormat("MM-dd HH:mm", Locale.CHINA).format(Date(value))
    } catch (_: Throwable) {
        value.toString()
    }
}
