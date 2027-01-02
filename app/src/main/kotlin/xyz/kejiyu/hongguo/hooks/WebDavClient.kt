package xyz.kejiyu.hongguo.hooks

import android.util.Base64
import java.io.BufferedInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.net.URI
import javax.net.ssl.SSLSocket
import javax.net.ssl.SSLSocketFactory

internal object WebDavClient {
    private const val MAX_BODY = 262144
    private const val CONNECT_TIMEOUT = 15000
    private const val READ_TIMEOUT = 20000
    private const val PROPFIND_BODY =
        "<?xml version=\"1.0\" encoding=\"utf-8\"?><d:propfind xmlns:d=\"DAV:\"><d:prop><d:resourcetype/></d:prop></d:propfind>"

    class Response(val code: Int, val body: String) {
        val ok: Boolean get() = code in 200..299
    }

    private class Target(val scheme: String, val host: String, val port: Int, val path: String) {
        private val standardPort: Boolean
            get() = (scheme == "https" && port == 443) || (scheme == "http" && port == 80)

        val hostHeader: String get() = if (standardPort) host else "$host:$port"
    }

    private class Raw(val code: Int, val location: String, val body: String)

    fun put(url: String, user: String, password: String, payload: ByteArray): Response =
        request("PUT", url, user, password, payload, "application/json; charset=utf-8", null)

    fun get(url: String, user: String, password: String): Response =
        request("GET", url, user, password, null, null, null)

    fun mkcol(url: String, user: String, password: String): Response =
        request("MKCOL", url, user, password, null, null, null)

    fun delete(url: String, user: String, password: String): Response =
        request("DELETE", url, user, password, null, null, null)

    fun list(url: String, user: String, password: String): Response =
        request(
            "PROPFIND", url, user, password, PROPFIND_BODY.toByteArray(Charsets.UTF_8),
            "application/xml; charset=utf-8", "1",
        )

    private fun request(
        method: String,
        url: String,
        user: String,
        password: String,
        payload: ByteArray?,
        contentType: String?,
        depth: String?,
    ): Response {
        var current = url
        var redirects = 0
        while (true) {
            val target = parse(current) ?: throw IllegalArgumentException("地址格式不正确：$current")
            val raw = exchange(method, target, user, password, payload, contentType, depth)
            if (raw.code in 300..399 && raw.code != 304 && raw.location.isNotEmpty() && redirects < 3) {
                current = resolve(target, raw.location)
                redirects++
                continue
            }
            return Response(raw.code, raw.body)
        }
    }

    private fun exchange(
        method: String,
        target: Target,
        user: String,
        password: String,
        payload: ByteArray?,
        contentType: String?,
        depth: String?,
    ): Raw {
        val socket: Socket = connect(target)
        try {
            val head = StringBuilder()
            head.append(method).append(' ').append(target.path).append(" HTTP/1.1\r\n")
            head.append("Host: ").append(target.hostHeader).append("\r\n")
            head.append("Connection: close\r\n")
            head.append("Accept-Encoding: identity\r\n")
            if (user.isNotEmpty() || password.isNotEmpty()) {
                head.append("Authorization: Basic ")
                    .append(Base64.encodeToString("$user:$password".toByteArray(Charsets.UTF_8), Base64.NO_WRAP))
                    .append("\r\n")
            }
            if (depth != null) head.append("Depth: ").append(depth).append("\r\n")
            if (payload != null) {
                if (contentType != null) head.append("Content-Type: ").append(contentType).append("\r\n")
                head.append("Content-Length: ").append(payload.size).append("\r\n")
            }
            head.append("\r\n")
            val out = socket.getOutputStream()
            out.write(head.toString().toByteArray(Charsets.ISO_8859_1))
            if (payload != null) out.write(payload)
            out.flush()

            val input = BufferedInputStream(socket.getInputStream())
            val status = readLine(input) ?: throw IllegalStateException("服务器没有响应")
            val code = status.split(' ').getOrNull(1)?.toIntOrNull()
                ?: throw IllegalStateException("服务器响应异常：$status")
            var location = ""
            var contentLength = -1
            var chunked = false
            while (true) {
                val line = readLine(input) ?: break
                if (line.isEmpty()) break
                val colon = line.indexOf(':')
                if (colon <= 0) continue
                val name = line.substring(0, colon).trim().lowercase()
                val value = line.substring(colon + 1).trim()
                when (name) {
                    "location" -> location = value
                    "content-length" -> contentLength = value.toIntOrNull() ?: -1
                    "transfer-encoding" -> if (value.contains("chunked", true)) chunked = true
                }
            }
            val body = when {
                chunked -> readChunked(input)
                contentLength > 0 -> readFixed(input, contentLength)
                else -> readToEnd(input)
            }
            return Raw(code, location, body)
        } finally {
            try {
                socket.close()
            } catch (_: Throwable) {
            }
        }
    }

    private fun connect(target: Target): Socket {
        if (target.scheme != "https") {
            val plain = Socket()
            plain.connect(InetSocketAddress(target.host, target.port), CONNECT_TIMEOUT)
            plain.soTimeout = READ_TIMEOUT
            return plain
        }
        val plain = Socket()
        plain.connect(InetSocketAddress(target.host, target.port), CONNECT_TIMEOUT)
        plain.soTimeout = READ_TIMEOUT
        val factory = SSLSocketFactory.getDefault() as SSLSocketFactory
        val ssl = factory.createSocket(plain, target.host, target.port, true) as SSLSocket
        ssl.sslParameters = ssl.sslParameters.apply { endpointIdentificationAlgorithm = "HTTPS" }
        return ssl
    }

    private fun readLine(input: InputStream): String? {
        val buffer = ByteArrayOutputStream()
        while (true) {
            val value = input.read()
            if (value < 0) {
                if (buffer.size() == 0) return null
                break
            }
            if (value == '\n'.code) break
            if (value == '\r'.code) continue
            buffer.write(value)
        }
        return String(buffer.toByteArray(), Charsets.ISO_8859_1)
    }

    private fun readFixed(input: InputStream, length: Int): String {
        val limit = if (length > MAX_BODY) MAX_BODY else length
        val buffer = ByteArray(limit)
        var total = 0
        while (total < limit) {
            val read = input.read(buffer, total, limit - total)
            if (read <= 0) break
            total += read
        }
        return String(buffer, 0, total, Charsets.UTF_8)
    }

    private fun readToEnd(input: InputStream): String {
        val out = ByteArrayOutputStream()
        val buffer = ByteArray(4096)
        var total = 0
        while (total < MAX_BODY) {
            val read = input.read(buffer)
            if (read <= 0) break
            out.write(buffer, 0, read)
            total += read
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun readChunked(input: InputStream): String {
        val out = ByteArrayOutputStream()
        var total = 0
        while (true) {
            val header = readLine(input) ?: break
            val size = header.trim().substringBefore(';').toIntOrNull(16) ?: break
            if (size <= 0) break
            val buffer = ByteArray(size)
            var read = 0
            while (read < size) {
                val chunk = input.read(buffer, read, size - read)
                if (chunk <= 0) break
                read += chunk
            }
            if (read <= 0) break
            if (total + read > MAX_BODY) break
            out.write(buffer, 0, read)
            total += read
            readLine(input)
        }
        return String(out.toByteArray(), Charsets.UTF_8)
    }

    private fun parse(value: String): Target? {
        val uri = try {
            URI(value.trim())
        } catch (_: Throwable) {
            return null
        }
        val scheme = uri.scheme?.lowercase() ?: return null
        if (scheme != "http" && scheme != "https") return null
        val host = uri.host?.lowercase() ?: return null
        val port = if (uri.port > 0) uri.port else if (scheme == "https") 443 else 80
        val raw = uri.rawPath.orEmpty()
        val path = if (raw.isEmpty()) "/" else raw
        return Target(scheme, host, port, path)
    }

    private fun resolve(from: Target, location: String): String {
        val value = location.trim()
        if (value.startsWith("http://", true) || value.startsWith("https://", true)) return value
        if (value.startsWith("/")) return "${from.scheme}://${from.hostHeader}$value"
        val base = from.path.substringBeforeLast('/', "")
        return "${from.scheme}://${from.hostHeader}$base/$value"
    }
}
