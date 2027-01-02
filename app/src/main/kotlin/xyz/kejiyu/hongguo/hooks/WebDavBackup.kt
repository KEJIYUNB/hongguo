package xyz.kejiyu.hongguo.hooks

import android.content.Context
import android.content.SharedPreferences
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLDecoder
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

internal fun Hooks.reloadConfig(ctx: Context) {
    gPrefs = null
    initPrefs(ctx)
}

internal object ConfigSnapshot {
    private const val SCHEMA = 1

    class Captured(val json: String, val count: Int)

    class Snapshot(val module: String, val createdAt: Long, val entries: Map<String, Any>)

    fun capture(prefs: SharedPreferences, meta: String, now: Long): Captured {
        val all = prefs.all
        val entries = JSONObject()
        var count = 0
        for (key in all.keys.sorted()) {
            if (key.startsWith(WebDavBackupStore.KEY_PREFIX)) continue
            val value = all[key] ?: continue
            val item = JSONObject()
            when (value) {
                is Boolean -> {
                    item.put("type", "boolean")
                    item.put("value", value)
                }
                is Int -> {
                    item.put("type", "int")
                    item.put("value", value)
                }
                is Long -> {
                    item.put("type", "long")
                    item.put("value", value)
                }
                is Float -> {
                    item.put("type", "float")
                    item.put("value", value.toDouble())
                }
                is String -> {
                    item.put("type", "string")
                    item.put("value", value)
                }
                is Set<*> -> {
                    val array = JSONArray()
                    for (element in value.map { it.toString() }.sorted()) array.put(element)
                    item.put("type", "stringSet")
                    item.put("value", array)
                }
                else -> continue
            }
            entries.put(key, item)
            count++
        }
        val root = JSONObject()
        root.put("schema", SCHEMA)
        root.put("module", meta)
        root.put("createdAt", now)
        root.put("count", count)
        root.put("entries", entries)
        return Captured(root.toString(2), count)
    }

    fun parse(json: String): Snapshot? = try {
        val root = JSONObject(json)
        if (root.optInt("schema", 0) != SCHEMA) {
            null
        } else {
            val entries = root.optJSONObject("entries") ?: JSONObject()
            val values = LinkedHashMap<String, Any>()
            for (key in entries.keys()) {
                if (key.startsWith(WebDavBackupStore.KEY_PREFIX)) continue
                val item = entries.optJSONObject(key) ?: continue
                when (item.optString("type")) {
                    "boolean" -> values[key] = item.optBoolean("value", false)
                    "int" -> values[key] = item.optInt("value", 0)
                    "long" -> values[key] = item.optLong("value", 0L)
                    "float" -> values[key] = item.optDouble("value", 0.0).toFloat()
                    "string" -> values[key] = item.optString("value", "")
                    "stringSet" -> {
                        val array = item.optJSONArray("value") ?: JSONArray()
                        val set = LinkedHashSet<String>()
                        for (index in 0 until array.length()) set.add(array.optString(index, ""))
                        values[key] = set
                    }
                    else -> continue
                }
            }
            Snapshot(root.optString("module", ""), root.optLong("createdAt", 0L), values)
        }
    } catch (_: Throwable) {
        null
    }

    fun apply(prefs: SharedPreferences, snapshot: Snapshot): Int {
        val kept = LinkedHashMap<String, Any>()
        for ((key, value) in prefs.all) {
            if (value != null && key.startsWith(WebDavBackupStore.KEY_PREFIX)) kept[key] = value
        }
        val editor = prefs.edit().clear()
        for ((key, value) in kept) put(editor, key, value)
        for ((key, value) in snapshot.entries) put(editor, key, value)
        editor.commit()
        return snapshot.entries.size
    }

    private fun put(editor: SharedPreferences.Editor, key: String, value: Any) {
        when (value) {
            is Boolean -> editor.putBoolean(key, value)
            is Int -> editor.putInt(key, value)
            is Long -> editor.putLong(key, value)
            is Float -> editor.putFloat(key, value)
            is String -> editor.putString(key, value)
            is Set<*> -> editor.putStringSet(key, value.map { it.toString() }.toSet())
        }
    }
}

internal object WebDavBackup {
    const val LATEST_NAME = "hongguo_config.json"
    private const val HISTORY_PREFIX = "hongguo_config_"
    private const val HISTORY_KEEP = 10
    private val HISTORY_NAME = Regex("^hongguo_config_\\d{8}_\\d{6}\\.json$")
    private val HREF = Regex("<[^>]*href[^>]*>([^<]+)</[^>]*>", RegexOption.IGNORE_CASE)
    private val uploading = java.util.concurrent.atomic.AtomicBoolean(false)

    fun upload(prefs: SharedPreferences, meta: String, onDone: (Boolean, String) -> Unit) {
        if (!WebDavBackupStore.validUrl(WebDavBackupStore.url)) {
            onDone(false, "请先填写 WebDAV 服务器地址")
            return
        }
        if (!uploading.compareAndSet(false, true)) {
            onDone(false, "正在备份中，请稍候")
            return
        }
        val captured = ConfigSnapshot.capture(prefs, meta, System.currentTimeMillis())
        val payload = captured.json.toByteArray(Charsets.UTF_8)
        val user = WebDavBackupStore.user
        val password = WebDavBackupStore.password
        try {
            Thread({
                var ok = false
                var message: String
                try {
                    var note = ensureDirectory(user, password)
                    var response = WebDavClient.put(fileUrl(LATEST_NAME), user, password, payload)
                    if (!response.ok && (response.code == 404 || response.code == 409)) {
                        note = ensureDirectory(user, password)
                        response = WebDavClient.put(fileUrl(LATEST_NAME), user, password, payload)
                    }
                    if (!response.ok) {
                        message = "备份失败：HTTP ${response.code}${hint(response.code)}$note"
                    } else {
                        if (WebDavBackupStore.history) runCatching { uploadHistory(payload, user, password) }
                        WebDavBackupStore.markBackup(prefs, System.currentTimeMillis())
                        ok = true
                        message = "已备份 ${captured.count} 项配置"
                    }
                } catch (e: Throwable) {
                    message = "备份失败：${failure(e)}"
                }
                uploading.set(false)
                onDone(ok, message)
            }, "KEJIYU-WebDavBackup").start()
        } catch (e: Throwable) {
            uploading.set(false)
            onDone(false, "备份失败：${failure(e)}")
        }
    }

    fun download(prefs: SharedPreferences, onDone: (Boolean, String) -> Unit) {
        if (!WebDavBackupStore.validUrl(WebDavBackupStore.url)) {
            onDone(false, "请先填写 WebDAV 服务器地址")
            return
        }
        val user = WebDavBackupStore.user
        val password = WebDavBackupStore.password
        Thread({
            var ok = false
            var message: String
            try {
                var response = WebDavClient.get(fileUrl(LATEST_NAME), user, password)
                if (response.code == 404 || response.code == 410) {
                    val newest = historyNames(user, password).lastOrNull()
                    if (newest != null) response = WebDavClient.get(fileUrl(newest), user, password)
                }
                if (!response.ok) {
                    message = if (response.code == 404 || response.code == 410) {
                        "云端没有找到备份文件"
                    } else {
                        "恢复失败：HTTP ${response.code}${hint(response.code)}"
                    }
                } else {
                    val snapshot = ConfigSnapshot.parse(response.body)
                    if (snapshot == null) {
                        message = "恢复失败：备份文件无法解析"
                    } else {
                        val count = ConfigSnapshot.apply(prefs, snapshot)
                        WebDavBackupStore.markRestore(prefs, System.currentTimeMillis())
                        WebDavAutoBackup.suppressChange()
                        ok = true
                        message = "已恢复 $count 项配置"
                    }
                }
            } catch (e: Throwable) {
                message = "恢复失败：${failure(e)}"
            }
            onDone(ok, message)
        }, "KEJIYU-WebDavRestore").start()
    }

    private fun ensureDirectory(user: String, password: String): String {
        val segments = dirSegments()
        if (segments.isEmpty()) return ""
        val url = StringBuilder(baseUrl())
        var note = ""
        for (segment in segments) {
            url.append('/').append(segment)
            val target = url.toString()
            var response = runCatching { WebDavClient.mkcol(target, user, password) }.getOrNull()
            if (response == null || (response.code !in 200..299 && response.code != 405)) {
                val slashed = runCatching { WebDavClient.mkcol("$target/", user, password) }.getOrNull()
                if (slashed != null && (slashed.code in 200..299 || slashed.code == 405)) response = slashed
            }
            note = when {
                response == null -> "（建目录无响应）"
                response.code in 200..299 || response.code == 405 -> ""
                else -> "（建目录 HTTP ${response.code}）"
            }
        }
        return note
    }

    fun ping(onDone: (Boolean, String) -> Unit) {
        if (!WebDavBackupStore.validUrl(WebDavBackupStore.url)) {
            onDone(false, "请先填写 WebDAV 服务器地址")
            return
        }
        val user = WebDavBackupStore.user
        val password = WebDavBackupStore.password
        Thread({
            var ok = false
            var message: String
            try {
                val root = WebDavClient.list(baseUrl() + "/", user, password)
                when {
                    root.code == 401 || root.code == 403 -> message = "账号或密码不正确（HTTP ${root.code}）"
                    root.code == 404 -> message = "地址不对，找不到 WebDAV 根目录（HTTP 404）"
                    root.code !in 200..299 -> message = "连接异常：HTTP ${root.code}"
                    dirSegments().isEmpty() -> {
                        ok = true
                        message = "连接正常 · 账号可用（HTTP ${root.code}）"
                    }
                    else -> {
                        val dir = WebDavClient.list(dirUrl() + "/", user, password)
                        ok = true
                        message = if (dir.code in 200..299) {
                            "连接正常 · 账号可用 · 远程目录已存在"
                        } else {
                            "连接正常 · 账号可用 · 远程目录还不存在，备份时会自动创建"
                        }
                    }
                }
            } catch (e: Throwable) {
                message = "连接失败：${failure(e)}"
            }
            onDone(ok, message)
        }, "KEJIYU-WebDavPing").start()
    }

    private fun uploadHistory(payload: ByteArray, user: String, password: String) {
        val stamp = SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date())
        WebDavClient.put(fileUrl("$HISTORY_PREFIX$stamp.json"), user, password, payload)
        val names = historyNames(user, password)
        if (names.size <= HISTORY_KEEP) return
        for (name in names.take(names.size - HISTORY_KEEP)) runCatching { WebDavClient.delete(fileUrl(name), user, password) }
    }

    private fun historyNames(user: String, password: String): List<String> = try {
        val response = WebDavClient.list(dirUrl(), user, password)
        if (response.code != 207 && response.code != 200) {
            emptyList()
        } else {
            val names = LinkedHashSet<String>()
            for (match in HREF.findAll(response.body)) {
                val name = decode(match.groupValues[1].trim().substringAfterLast('/'))
                if (HISTORY_NAME.matches(name)) names.add(name)
            }
            names.sorted()
        }
    } catch (_: Throwable) {
        emptyList()
    }

    private fun baseUrl(): String = WebDavBackupStore.url.trim().trimEnd('/')

    private fun dirSegments(): List<String> =
        WebDavBackupStore.dir.split('/').map { it.trim() }.filter { it.isNotEmpty() }.map { encode(it) }

    private fun dirUrl(): String {
        val segments = dirSegments()
        return if (segments.isEmpty()) baseUrl() else baseUrl() + "/" + segments.joinToString("/")
    }

    private fun fileUrl(name: String): String = dirUrl() + "/" + encode(name)

    private fun encode(value: String): String = try {
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")
    } catch (_: Throwable) {
        value
    }

    private fun decode(value: String): String = try {
        URLDecoder.decode(value, "UTF-8")
    } catch (_: Throwable) {
        value
    }

    private fun hint(code: Int): String = when (code) {
        401, 403 -> "，请检查账号和密码"
        404 -> "，请检查远程目录"
        405 -> "，服务器不支持该操作"
        409 -> "，远程目录不存在"
        else -> ""
    }

    private fun failure(e: Throwable): String {
        val detail = e.message?.trim().orEmpty()
        return if (detail.isEmpty()) e.javaClass.simpleName else "${e.javaClass.simpleName} $detail"
    }
}
