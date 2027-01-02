package xyz.kejiyu.hongguo.hooks

import android.content.Context
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.ConscryptMode

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [29, 34], manifest = Config.NONE)
@ConscryptMode(ConscryptMode.Mode.OFF)
class WebDavBackupTest {
    private val context: Context get() = RuntimeEnvironment.getApplication()
    private val prefs get() = context.getSharedPreferences("kejiyu", Context.MODE_PRIVATE)

    @Test fun snapshotRoundTripRestoresEveryValueTypeAndKeepsWebDavCredentials() {
        prefs.edit()
            .putBoolean("master_on", true)
            .putInt("download_limit_one_day_episode", 33)
            .putLong("last_open_at", 1700000000123L)
            .putFloat("default_speed_value", 1.75f)
            .putString("blocked_feed_tags", "都市|爱情")
            .putStringSet("blocked_feed_video_types", setOf("1004", "1007"))
            .putString("webdav_backup_url", "https://dav.jianguoyun.com/dav/")
            .putString("webdav_backup_password", "secret-password")
            .commit()
        val captured = ConfigSnapshot.capture(prefs, "1.1.2", 1700000000000L)
        assertEquals(6, captured.count)
        assertFalse(captured.json.contains("secret-password"))
        assertFalse(captured.json.contains("dav.jianguoyun.com"))
        val snapshot = ConfigSnapshot.parse(captured.json)
        assertNotNull(snapshot)
        assertEquals("1.1.2", snapshot!!.module)
        assertEquals(1700000000000L, snapshot.createdAt)
        prefs.edit().clear()
            .putBoolean("master_on", false)
            .putString("webdav_backup_url", "https://dav.example.com/dav/")
            .commit()
        val restored = ConfigSnapshot.apply(prefs, snapshot)
        assertEquals(6, restored)
        assertTrue(prefs.getBoolean("master_on", false))
        assertEquals(33, prefs.getInt("download_limit_one_day_episode", 0))
        assertEquals(1700000000123L, prefs.getLong("last_open_at", 0L))
        assertEquals(1.75f, prefs.getFloat("default_speed_value", 0f), 0.001f)
        assertEquals("都市|爱情", prefs.getString("blocked_feed_tags", ""))
        assertEquals(setOf("1004", "1007"), prefs.getStringSet("blocked_feed_video_types", emptySet()))
        assertEquals("https://dav.example.com/dav/", prefs.getString("webdav_backup_url", ""))
        assertFalse(prefs.contains("webdav_backup_password"))
    }

    @Test fun applyDropsKeysMissingFromBackup() {
        prefs.edit().putBoolean("master_on", true).putBoolean("ad_block", false).commit()
        val captured = ConfigSnapshot.capture(prefs, "1.1.2", 1L)
        prefs.edit().putBoolean("home_search_hide", true).putBoolean("master_on", false).commit()
        val snapshot = ConfigSnapshot.parse(captured.json)!!
        ConfigSnapshot.apply(prefs, snapshot)
        assertTrue(prefs.getBoolean("master_on", false))
        assertFalse(prefs.contains("home_search_hide"))
    }

    @Test fun parseRejectsForeignOrBrokenBackups() {
        assertNull(ConfigSnapshot.parse("not json"))
        assertNull(ConfigSnapshot.parse("[]"))
        assertNull(ConfigSnapshot.parse("{\"schema\":99,\"entries\":{}}"))
        val parsed = ConfigSnapshot.parse("{\"schema\":1,\"entries\":{\"master_on\":{\"type\":\"boolean\",\"value\":true}}}")
        assertNotNull(parsed)
        assertEquals(1, parsed!!.entries.size)
        assertNull(ConfigSnapshot.parse("{\"schema\":1,\"entries\":{\"webdav_backup_url\":{\"type\":\"string\",\"value\":\"https://x/\"}}}")?.entries?.get("webdav_backup_url"))
    }

    @Test fun clientSendsRawWebDavVerbsAndParsesChunkedReplies() {
        val server = java.net.ServerSocket(0)
        val port = server.localPort
        val seen = java.util.Collections.synchronizedList(ArrayList<String>())
        val worker = Thread {
            try {
                for (index in 0 until 3) {
                    val socket = server.accept()
                    val input = socket.getInputStream()
                    val head = readHead(input)
                    val blank = head.indexOf("\r\n\r\n")
                    val headText = head.substring(0, blank)
                    val length = Regex("(?i)content-length:\\s*(\\d+)").find(headText)?.groupValues?.get(1)?.toIntOrNull() ?: 0
                    var body = ""
                    var read = 0
                    val bytes = ArrayList<Byte>()
                    while (read < length) {
                        val value = input.read()
                        if (value < 0) break
                        bytes.add(value.toByte())
                        read++
                    }
                    if (bytes.isNotEmpty()) body = String(bytes.toByteArray(), Charsets.UTF_8)
                    seen.add(headText)
                    if (body.isNotEmpty()) seen.add("BODY:$body")
                    val out = socket.getOutputStream()
                    when {
                        headText.startsWith("PROPFIND") -> out.write(
                            ("HTTP/1.1 207 Multi-Status\r\nTransfer-Encoding: chunked\r\n\r\n" +
                                "5\r\nhello\r\n0\r\n\r\n").toByteArray(),
                        )
                        headText.startsWith("PUT") -> out.write("HTTP/1.1 201 Created\r\nContent-Length: 0\r\n\r\n".toByteArray())
                        else -> out.write("HTTP/1.1 201 Created\r\nContent-Length: 0\r\n\r\n".toByteArray())
                    }
                    out.flush()
                    socket.close()
                    if (index == 2) break
                }
            } catch (_: Throwable) {
            }
        }
        worker.start()
        val listed = WebDavClient.list("http://127.0.0.1:$port/dav/hongguo/", "user", "pass")
        assertEquals(207, listed.code)
        assertEquals("hello", listed.body)
        val put = WebDavClient.put("http://127.0.0.1:$port/dav/hongguo/a.json", "user", "pass", "{\"a\":1}".toByteArray())
        assertEquals(201, put.code)
        val mkcol = WebDavClient.mkcol("http://127.0.0.1:$port/dav/hongguo", "user", "pass")
        assertEquals(201, mkcol.code)
        worker.join(4000)
        server.close()
        assertTrue(seen[0].startsWith("PROPFIND /dav/hongguo/ HTTP/1.1"))
        assertTrue(seen[0].contains("Depth: 1"))
        assertTrue(seen[0].contains("Authorization: Basic "))
        assertTrue(seen.any { it.startsWith("PUT /dav/hongguo/a.json HTTP/1.1") })
        assertTrue(seen.contains("BODY:{\"a\":1}"))
        assertTrue(seen.any { it.startsWith("MKCOL /dav/hongguo HTTP/1.1") })
    }

    @Test fun storeValidatesUrlAndReportsSummary() {
        assertTrue(WebDavBackupStore.validUrl("https://dav.jianguoyun.com/dav/"))
        assertTrue(WebDavBackupStore.validUrl("http://192.168.1.2:8080/dav"))
        assertFalse(WebDavBackupStore.validUrl("dav.jianguoyun.com"))
        assertFalse(WebDavBackupStore.validUrl("https://"))
        assertFalse(WebDavBackupStore.validUrl("ftp://example.com/dav"))
        WebDavBackupStore.load(prefs)
        WebDavBackupStore.save(prefs, "https://dav.example.com/dav/", "user", "pass", "", true)
        assertEquals("https://dav.example.com/dav/", WebDavBackupStore.url)
        assertEquals("hongguo", WebDavBackupStore.dir)
        assertEquals("user", prefs.getString("webdav_backup_user", ""))
        assertTrue(WebDavBackupStore.summary().contains("dav.example.com"))
        WebDavBackupStore.markBackup(prefs, 1700000000000L)
        assertEquals(1700000000000L, prefs.getLong("webdav_backup_last_backup_at", 0L))
        assertTrue(WebDavBackupStore.summary().contains("上次备份"))
    }

    @Test fun autoBackupSettingsPersistAndSummarize() {
        WebDavBackupStore.load(prefs)
        assertEquals(WebDavBackupStore.AUTO_OFF, WebDavBackupStore.autoMode)
        assertEquals(WebDavBackupStore.AUTO_DEFAULT_MINUTES, WebDavBackupStore.autoMinutes)
        WebDavBackupStore.saveAuto(prefs, WebDavBackupStore.AUTO_TIMED, 90)
        assertEquals("timed", prefs.getString("webdav_backup_auto_mode", ""))
        assertEquals(90, prefs.getInt("webdav_backup_auto_minutes", 0))
        assertTrue(WebDavBackupStore.autoSummary().contains("90 分钟"))
        assertEquals("1 小时", WebDavBackupStore.intervalText(60))
        assertEquals("2 天", WebDavBackupStore.intervalText(2880))
        WebDavBackupStore.saveAuto(prefs, WebDavBackupStore.AUTO_CHANGE, 0)
        assertEquals(WebDavBackupStore.AUTO_CHANGE, WebDavBackupStore.autoMode)
        assertEquals(WebDavBackupStore.AUTO_MIN_MINUTES, WebDavBackupStore.autoMinutes)
        WebDavBackupStore.load(prefs)
        assertEquals(WebDavBackupStore.AUTO_CHANGE, WebDavBackupStore.autoMode)
        assertTrue(WebDavBackupStore.statusText().contains("自动备份"))
        val captured = ConfigSnapshot.capture(prefs, "1.1.2", 1L)
        assertFalse(captured.json.contains("webdav_backup_auto"))
    }

    private fun readHead(input: java.io.InputStream): String {
        val out = StringBuilder()
        while (true) {
            val value = input.read()
            if (value < 0) break
            out.append(value.toChar())
            if (out.endsWith("\r\n\r\n")) break
        }
        return out.toString()
    }

}
