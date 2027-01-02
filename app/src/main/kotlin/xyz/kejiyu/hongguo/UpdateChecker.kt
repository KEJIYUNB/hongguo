package xyz.kejiyu.hongguo

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.Handler
import android.os.Looper
import java.net.HttpURLConnection
import java.net.URL

object UpdateChecker {

    const val REPO_URL = "https://github.com/KEJIYUNB/hongguo"
    const val RELEASES_URL = "$REPO_URL/releases/latest"
    const val TG_CHANNEL_URL = "https://t.me/Kmodify"
    const val QQ_CHANNEL_URL = "https://pd.qq.com/s/1nhir3hbws?b=9"
    const val QQ_GROUP_URL =
        "https://qun.qq.com/universal-share/share?ac=1&authKey=g%2BJqD2osPqwXORaLt6fzBJOYFHLorr1sDe2hfzDiOv6rFP0t%2FMHbOP64S7%2B7TJTZ&busi_data=eyJncm91cENvZGUiOiI0Njg1NTc4NjUiLCJ0b2tlbiI6ImwrbUdGRnZqRVRHRlB0WlV2dmJOdGdMdi9mNmw0eVR1RmhZOFM1ZU9Ob3VmZW9KZDBuQ0RIWk55d0VwUDNZb1QiLCJ1aW4iOiIyNTYxNDg4MzkyIn0%3D&data=AV67GZIZNTPGjY8b3NlazX-rAkYaFI9pqaucIXOMvFOrgPbjDLOEthv74guC_kQZ4wiD5nO1cB2N6Y9GBET0Ag&svctype=4&tempid=h5_group_info"

    @Volatile var currentVersion: String = ""
        private set
    @Volatile var latestVersion: String? = null
        private set
    @Volatile var hasUpdate: Boolean = false
        private set
    @Volatile var latestNotes: String? = null
        private set
    @Volatile var checking: Boolean = false
        private set
    @Volatile var lastError: String? = null
        private set

    @Volatile private var shownOnce = false

    private val callbacks = mutableListOf<(String?) -> Unit>()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val targetCallbacks = mutableMapOf<String, MutableList<(String?) -> Unit>>()
    private val targetChecking = mutableSetOf<String>()
    private val targetChecked = mutableSetOf<String>()
    private val targetLatest = mutableMapOf<String, String?>()
    private val targetHasUpdate = mutableMapOf<String, Boolean>()
    private val targetShown = mutableSetOf<String>()
    private val targetLock = Any()

    fun checkUpdate(version: String, onResult: ((String?) -> Unit)? = null) {
        if (currentVersion.isEmpty()) currentVersion = normalizeVersion(version)
        if (onResult != null) synchronized(callbacks) { callbacks.add(onResult) }
        if (checking) return
        checking = true
        Thread({
            var newer: String? = null
            try {
                val tag = fetchLatestTag()
                latestVersion = tag
                lastError = null
                if (tag != null && compareVersions(tag, version) > 0) {
                    hasUpdate = true
                    newer = tag
                    val notes = try { fetchReleaseNotes(tag) } catch (e: Exception) {
                        LogUtil.warn("更新文案获取失败 | tag=$tag | error=${e.javaClass.simpleName}: ${e.message}")
                        null
                    }
                    latestNotes = notes
                    LogUtil.info("模块更新触发 | 当前=$version | 最新=$tag | 文案=${noteSummary(notes)}")
                } else {
                    hasUpdate = false
                    latestNotes = null
                    LogUtil.info("模块更新检查 | 当前=$version | 最新=${tag ?: "(未知)"} | 无需更新")
                }
            } catch (e: Exception) {
                lastError = e.message ?: "网络错误"
                hasUpdate = false
            } finally {
                checking = false
            }
            mainHandler.post {
                val list = synchronized(callbacks) { callbacks.toList().also { callbacks.clear() } }
                list.forEach { it(newer) }
            }
        }, "KEJIYU-ModuleUpdate").start()
    }

    fun checkTargetUpdate(
        context: Context,
        packageName: String,
        current: String,
        onResult: ((String?) -> Unit)? = null,
    ) {
        val appContext = context.applicationContext
        val key = packageName.ifBlank { appContext.packageName }
        var cachedResult: String? = null
        var useCachedResult = false
        synchronized(targetLock) {
            if (key in targetChecked) {
                cachedResult = if (targetHasUpdate[key] == true) targetLatest[key] else null
                useCachedResult = true
            } else if (key !in targetChecking) {
                targetChecking.add(key)
                if (onResult != null) targetCallbacks.getOrPut(key) { mutableListOf() }.add(onResult)
            } else if (onResult != null) {
                targetCallbacks.getOrPut(key) { mutableListOf() }.add(onResult)
            }
        }
        if (useCachedResult) {
            if (onResult != null) mainHandler.post { onResult(cachedResult) }
            return
        }
        val currentBase = normalizeVersion(current)
        Thread({
            var newer: String? = null
            var error: String? = null
            try {
                val tag = fetchLatestTag()
                val ignored = appContext.getSharedPreferences("kejiyu_target_update", Context.MODE_PRIVATE)
                    .getString("ignored_$key", null)
                if (tag != null && compareVersions(tag, currentBase) > 0 &&
                    (ignored.isNullOrBlank() || compareVersions(tag, ignored) > 0)
                ) {
                    newer = tag
                }
                synchronized(targetLock) {
                    targetLatest[key] = tag
                    targetHasUpdate[key] = newer != null
                }
            } catch (e: Exception) {
                error = e.message ?: "网络错误"
                synchronized(targetLock) {
                    targetLatest[key] = null
                    targetHasUpdate[key] = false
                }
            } finally {
                synchronized(targetLock) {
                    targetChecking.remove(key)
                    targetChecked.add(key)
                }
            }
            if (error != null) LogUtil.warn("目标应用更新检查失败 | package=$key | error=$error")
            mainHandler.post {
                val list = synchronized(targetLock) {
                    targetCallbacks.remove(key)?.toList().orEmpty()
                }
                list.forEach { it(newer) }
            }
        }, "KEJIYU-TargetUpdate").start()
    }

    fun showUpdateDialogIfNeeded(ctx: Context) {
        if (!hasUpdate) return
        val latest = latestVersion ?: return
        if (ctx !is Activity || ctx.isFinishing) return
        if (shownOnce) return
        shownOnce = true
        LogUtil.info("更新弹窗触发 | 当前=${currentVersion.ifEmpty { "未知" }} | 最新=$latest")
        showUpdateDialog(ctx, currentVersion.ifEmpty { "未知" }, latest)
    }

    fun resetShown() { shownOnce = false }

    fun showUpdateDialog(ctx: Context, current: String, latest: String) {
        try {
            if (ctx !is Activity) return
            ModernDialog.showConfirm(
                activity = ctx,
                title = "发现新版本",
                message = "当前版本：$current\n最新版本：$latest\n\n是否前往 GitHub 下载更新？",
                positiveText = "去更新",
            ) {
                openUrl(ctx, RELEASES_URL)
            }
        } catch (e: Exception) {
            LogUtil.error("更新弹窗失败", e)
        }
    }

    fun ignoreTargetVersion(context: Context, packageName: String, version: String) {
        context.applicationContext.getSharedPreferences("kejiyu_target_update", Context.MODE_PRIVATE)
            .edit()
            .putString("ignored_$packageName", normalizeVersion(version))
            .apply()
        synchronized(targetLock) {
            targetHasUpdate[packageName] = false
        }
        LogUtil.info("已忽略目标应用更新 | package=$packageName | version=${normalizeVersion(version)}")
    }

    private fun normalizeVersion(version: String): String = version
        .trim()
        .removePrefix("v")
        .substringBefore('(')
        .substringBefore('-')
        .trim()

    private fun fetchLatestTag(): String? {
        val conn = URL(RELEASES_URL).openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.instanceFollowRedirects = false
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
            conn.requestMethod = "GET"
            val status = conn.responseCode
            val loc = conn.getHeaderField("Location")?.trim()?.trimEnd('/')
            if (status in 300..399 && !loc.isNullOrEmpty()) {
                return normalizeVersion(loc.substringAfterLast('/'))
            }
            val html = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            return Regex("""/KEJIYUNB/hongguo/releases/tag/([^"'\s<>?]+)""").find(html)
                ?.groupValues?.get(1)?.let(::normalizeVersion)
        } finally {
            conn.disconnect()
        }
    }

    private fun noteSummary(notes: String?): String {
        val lines = notes?.lines()?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
        if (lines.isEmpty()) return "(未获取)"
        val flat = lines.joinToString(" / ")
        val head = if (flat.length > 800) flat.take(800) + "…(已截断)" else flat
        return "(${lines.size}行/${notes?.length ?: 0}字) $head"
    }

    private fun fetchReleaseNotes(tag: String?): String? {
        val conn = URL("$REPO_URL/releases.atom").openConnection() as HttpURLConnection
        try {
            conn.connectTimeout = 8000
            conn.readTimeout = 8000
            conn.setRequestProperty("User-Agent", "Mozilla/5.0 (Linux; Android 10) AppleWebKit/537.36")
            conn.requestMethod = "GET"
            if (conn.responseCode !in 200..299) return null
            val xml = conn.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            for (entry in Regex("<entry>(.*?)</entry>", RegexOption.DOT_MATCHES_ALL).findAll(xml)) {
                val body = entry.groupValues[1]
                val title = Regex("<title>(.*?)</title>", RegexOption.DOT_MATCHES_ALL)
                    .find(body)?.groupValues?.get(1)?.let(::normalizeVersion)
                if (tag != null && title != tag) continue
                val raw = Regex("<content type=\"html\">(.*?)</content>", RegexOption.DOT_MATCHES_ALL)
                    .find(body)?.groupValues?.get(1) ?: continue
                return plainNotes(raw)
            }
            return null
        } finally {
            conn.disconnect()
        }
    }

    private fun plainNotes(raw: String): String {
        val html = raw.replace("&lt;", "<").replace("&gt;", ">")
            .replace("&quot;", "\"").replace("&#39;", "'").replace("&amp;", "&")
        val text = html.replace(Regex("<br\\s*/?>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("</p>", RegexOption.IGNORE_CASE), "\n")
            .replace(Regex("<[^>]+>"), "")
        return text.lines().map { it.trim() }.filter { it.isNotEmpty() }.joinToString("\n").take(4000)
    }

    fun compareVersions(a: String, b: String): Int {
        fun parse(s: String): List<Int> = Regex("\\d+")
            .findAll(normalizeVersion(s))
            .map { it.value.toIntOrNull() ?: 0 }
            .toList()
        val pa = parse(a)
        val pb = parse(b)
        for (i in 0 until maxOf(pa.size, pb.size)) {
            val x = pa.getOrNull(i) ?: 0
            val y = pb.getOrNull(i) ?: 0
            if (x != y) return x.compareTo(y)
        }
        return 0
    }

    fun openUrl(ctx: Context, url: String) {
        try {
            val i = Intent(Intent.ACTION_VIEW, Uri.parse(url))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            ctx.applicationContext.startActivity(i)
        } catch (e: Exception) {
            LogUtil.error("打开链接失败 $url", e)
        }
    }
}
