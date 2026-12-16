package xyz.kejiyu.hongguo

import android.content.ContentResolver
import android.content.ContentValues
import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.net.Network
import android.os.Environment
import android.provider.MediaStore
import android.provider.OpenableColumns
import java.io.IOException
import java.io.InputStream
import java.net.InetAddress
import java.net.URI
import javax.net.ssl.HttpsURLConnection

internal class VideoSaveTransfer(context: Context) {
    private companion object {
        val writing = java.util.concurrent.ConcurrentHashMap.newKeySet<String>()
    }

    private val resolver = context.applicationContext.contentResolver
    private val videos = MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)

    private fun quality(uri: Uri): Int {
        val media = MediaExtractor()
        try {
            resolver.openFileDescriptor(uri, "r")?.use { media.setDataSource(it.fileDescriptor) }
                ?: throw IOException("无法打开视频")
            require(media.drmInitData == null) { "不支持受保护的视频" }
            for (i in 0 until media.trackCount) {
                val format = media.getTrackFormat(i)
                if (!format.getString(MediaFormat.KEY_MIME).orEmpty().startsWith("video/")) continue
                val side = minOf(format.getInteger(MediaFormat.KEY_WIDTH), format.getInteger(MediaFormat.KEY_HEIGHT))
                if (side > 0) return side
            }
            throw IllegalArgumentException("文件中没有可用的视频轨道")
        } finally { media.release() }
    }

    fun local(uris: List<Uri>): List<VideoSource> {
        require(uris.size in 1..VideoSavePlan.MAX) { "请一次选择 1 至 ${VideoSavePlan.MAX} 个 MP4" }
        val sources = uris.mapIndexed { index, uri ->
            require(uri.scheme == ContentResolver.SCHEME_CONTENT && !uri.authority.isNullOrBlank()) { "不支持该文件来源" }
            val cols = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
            val info = resolver.query(uri, cols, null, null, null)?.use { c ->
                if (!c.moveToFirst()) null else c.getString(0).orEmpty() to (if (c.isNull(1)) -1L else c.getLong(1))
            } ?: throw IOException("无法读取文件信息")
            require(info.first.endsWith(".mp4", true) || resolver.getType(uri) == "video/mp4") { "请选择 MP4 原片" }
            VideoSource(VideoSavePlan.number(info.first) ?: index + 1, quality(uri), uri.toString(), info.second)
        }
        return VideoSavePlan.validate(sources)
    }

    private fun fetch(address: URI, network: Network?, consume: (InputStream, Long) -> Unit) {
        var uri = address
        repeat(5) {
            val ips = network?.getAllByName(uri.host) ?: InetAddress.getAllByName(uri.host)
            require(ips.isNotEmpty() && ips.none { ip ->
                ip.isAnyLocalAddress || ip.isLoopbackAddress || ip.isLinkLocalAddress || ip.isSiteLocalAddress || ip.isMulticastAddress ||
                    (ip.address.size == 16 && (ip.address[0].toInt() and 254) == 252)
            }) { "请使用公开的 HTTPS 视频文件地址" }
            val connection = (network?.openConnection(uri.toURL()) ?: uri.toURL().openConnection()) as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 12000
                connection.readTimeout = 20000
                connection.useCaches = false
                connection.setRequestProperty("Accept-Encoding", "identity")
                when (val code = connection.responseCode) {
                    301,302,303,307,308 -> {
                        val next = connection.getHeaderField("Location") ?: throw IOException()
                        uri = VideoSavePlan.https(uri.resolve(next).toString())
                    }
                    200 -> {
                        require(!connection.contentType.orEmpty().startsWith("text/", true)) { "返回的是网页，请提供 MP4 直链" }
                        connection.inputStream.use { consume(it, connection.contentLengthLong) }
                        return
                    }
                    else -> throw IllegalArgumentException("服务器返回 $code，请核对文件权限或链接有效期")
                }
            } finally { connection.disconnect() }
        }
        throw IllegalArgumentException("链接跳转次数过多")
    }

    fun save(title: String, source: VideoSource, network: Network?, progress: (Long, Long) -> Unit): Boolean {
        val safe = VideoSavePlan.safeTitle(title)
        val directory = "${Environment.DIRECTORY_MOVIES}/红果短剧/$safe/"
        val file = source.fileName(safe)
        val key = directory + file
        require(writing.add(key)) { "该集正在保存，请稍后再试" }
        try {
            return publish(directory, file, source, network, progress)
        } finally { writing.remove(key) }
    }

    private fun publish(directory: String, file: String, source: VideoSource, network: Network?, progress: (Long, Long) -> Unit): Boolean {
        val values = ContentValues().apply {
            put(MediaStore.MediaColumns.DISPLAY_NAME, file)
            put(MediaStore.MediaColumns.RELATIVE_PATH, directory)
            put(MediaStore.MediaColumns.MIME_TYPE, "video/mp4")
            put(MediaStore.MediaColumns.IS_PENDING, 1)
        }
        val filter = "${MediaStore.MediaColumns.DISPLAY_NAME}=? AND ${MediaStore.MediaColumns.RELATIVE_PATH}=? AND ${MediaStore.MediaColumns.IS_PENDING}=0"
        resolver.query(videos, arrayOf(MediaStore.MediaColumns._ID), filter, arrayOf(file,directory), null)?.use {
            if (it.moveToFirst()) return false
        }
        val target = resolver.insert(videos,values) ?: throw IOException("无法创建相册文件")
        var published = false
        try {
            fun write(input: InputStream, length: Long) {
                resolver.openOutputStream(target,"w")?.use { out ->
                    VideoSavePlan.copyMp4(input,out,length) { progress(it,length) }
                } ?: throw IOException("无法写入相册")
            }
            val uri = Uri.parse(source.address)
            if (uri.scheme == ContentResolver.SCHEME_CONTENT) {
                resolver.openInputStream(uri)?.use { write(it,source.bytes) } ?: throw IOException("无法打开原文件")
            } else fetch(VideoSavePlan.https(source.address), network, ::write)
            val actual = quality(target)
            require(source.quality == 0 || source.quality == actual) { "文件实际为 ${actual}P，与标注画质不符" }
            progress(-1L,-1L)
            values.clear()
            values.put(MediaStore.MediaColumns.IS_PENDING,0)
            if (resolver.update(target,values,null,null) != 1) throw IOException("相册发布失败")
            published = true
            return true
        } finally {
            if (!published) runCatching { resolver.delete(target,null,null) }
        }
    }
}
