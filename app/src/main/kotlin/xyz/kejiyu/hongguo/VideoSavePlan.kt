package xyz.kejiyu.hongguo

import java.io.InputStream
import java.io.OutputStream
import java.net.URI
import java.util.Locale

internal data class VideoSource(val episode: Int, val quality: Int, val address: String, val bytes: Long = -1) {
    val label: String get() = if (quality == 0) "原文件" else "${quality}P"
    fun fileName(title: String) = String.format(Locale.ROOT, "%s_第%03d集_%s.mp4", title, episode, label)
    override fun toString() = "第${episode}集 · $label"
}

internal object VideoSavePlan {
    const val MAX = 300
    private val forbidden = Regex("[\\p{Cntrl}\\\\/:*?\"<>|\\u202a-\\u202e\\u2066-\\u2069]")
    private val numbered = Regex("(?:第\\s*(\\d{1,4})\\s*集|(?:^|[^a-z])ep?(\\d{1,4})(?!\\d)|^(\\d{1,4})(?=[._ -]|$))", RegexOption.IGNORE_CASE)
    private val manual = Regex("(\\d{1,4})[\\s,，|]+(原片|原画|原文件|[0-9]{2,4}[Pp]?)[\\s,，|]+(\\S+)")

    fun safeTitle(raw: String): String {
        val result = raw.replace(forbidden, "_").trim { it.isWhitespace() || it == '.' }
        require(result.isNotBlank() && result.length <= 48) { "请填写 1 至 48 字的剧名" }
        return result
    }

    fun number(name: String): Int? = numbered.find(name)?.groupValues?.drop(1)
        ?.firstOrNull { it.isNotBlank() }?.toIntOrNull()?.takeIf { it > 0 }

    fun https(value: String): URI {
        val uri = try { URI(value) } catch (_: Exception) { throw IllegalArgumentException("链接格式无效") }
        require(uri.scheme.equals("https", true) && !uri.host.orEmpty().equals("localhost", true) && !uri.host.isNullOrEmpty() && uri.userInfo == null &&
            uri.port in listOf(-1, 443) && uri.fragment == null && value.length <= 8192) { "仅支持 HTTPS 视频文件直链" }
        val suffix = uri.path.orEmpty().substringAfterLast('.', "").lowercase(Locale.ROOT)
        require(suffix !in setOf("m3u8", "mpd", "html", "htm")) { "请选择 MP4 文件而非播放页或播放列表" }
        return uri
    }

    fun parse(text: String): List<VideoSource> {
        val lines = text.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
        require(lines.size in 1..MAX) { "请提供 1 至 $MAX 行视频链接" }
        val sources = lines.mapIndexed { index, line ->
            val parts = manual.matchEntire(line)?.groupValues
            val episode = parts?.get(1)?.toInt() ?: (index + 1)
            val quality = parts?.get(2)?.takeWhile(Char::isDigit)?.toIntOrNull() ?: 0
            require(quality > 0 || parts == null || !parts[2].first().isDigit()) { "第 ${index + 1} 行画质无效" }
            val url = parts?.get(3) ?: line
            require(episode > 0 && (quality == 0 || quality in 120..8640)) { "第 ${index + 1} 行集数或画质无效" }
            try { https(url) } catch (e: IllegalArgumentException) {
                throw IllegalArgumentException("第 ${index + 1} 行：${e.message}")
            }
            VideoSource(episode,quality,url)
        }
        return validate(sources)
    }

    fun validate(sources: List<VideoSource>): List<VideoSource> {
        require(sources.size in 1..MAX) { "每批最多 $MAX 个视频文件" }
        val keys = HashSet<Pair<Int,Int>>()
        val addresses = HashSet<String>()
        for (source in sources) {
            require(source.episode in 1..9999) { "集数必须在 1 至 9999 之间" }
            require(addresses.add(source.address)) { "有重复的视频来源，请检查第 ${source.episode} 集" }
            require(keys.add(source.episode to source.quality)) { "第 ${source.episode} 集的${source.label}重复，请检查文件名或清单" }
        }
        return sources.sortedBy { it.episode }
    }

    fun episodes(raw: String, available: Set<Int>): Set<Int> {
        val selected = sortedSetOf<Int>()
        for (token in raw.replace('，', ',').replace('～','-').replace('~','-').split(',')) {
            val parts = token.split('-').map { it.trim().toIntOrNull() ?: 0 }
            require(parts.size in 1..2 && parts.first() in 1..9999 && parts.last() in parts.first()..9999) { "范围示例：1-3,5,8" }
            for (n in parts.first()..parts.last()) {
                require(n in available) { "没有第 $n 集，请核对范围" }
                selected.add(n)
            }
        }
        return selected
    }

    fun select(sources: List<VideoSource>, selected: Set<Int>, quality: Int?): List<VideoSource> {
        require(selected.isNotEmpty()) { "请至少选择一集" }
        val grouped = sources.groupBy { it.episode }
        return selected.sorted().map { n ->
            val variants = grouped[n] ?: error("未提供第 $n 集")
            if (quality == null) variants.firstOrNull { it.quality == 0 } ?: variants.maxBy { it.quality }
            else variants.singleOrNull { it.quality == quality } ?: throw IllegalArgumentException("第 $n 集没有该画质，请换画质或调整选集")
        }
    }

    fun copyMp4(input: InputStream, output: OutputStream, length: Long, progress: (Long) -> Unit): Long {
        val buffer = ByteArray(128 * 1024)
        var count = 0L
        while (count < 12) {
            val n = input.read(buffer, count.toInt(), 12 - count.toInt())
            require(n > 0) { "文件为空或数据不完整" }
            count += n
        }
        require(String(buffer,4,4,Charsets.US_ASCII) == "ftyp") { "不是 MP4 文件，请使用原片而非网页地址" }
        output.write(buffer,0,12)
        while (true) {
            progress(count)
            val n = input.read(buffer)
            if (n < 0) break
            output.write(buffer,0,n)
            count += n
        }
        require(length < 0 || count == length) { "文件传输不完整，请重试" }
        return count
    }
}
