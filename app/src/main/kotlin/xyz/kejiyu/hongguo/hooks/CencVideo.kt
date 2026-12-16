package xyz.kejiyu.hongguo.hooks

import android.util.Base64
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.ByteArrayOutputStream
import java.io.EOFException
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.io.RandomAccessFile
import javax.crypto.Cipher
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

internal object CencVideo {
    private val containers = setOf("moov", "trak", "mdia", "minf", "stbl")
    private val dropped = setOf("senc", "saio", "saiz", "sgpd", "sbgp")
    private const val BUFFER = 256 * 1024

    private class Box(val type: String, val offset: Int, val size: Int, val header: Int, val children: MutableList<Box>?)
    private class Sample(val offset: Long, val size: Int, val iv: ByteArray)

    fun deriveKey(spadeA: String?): ByteArray? {
        if (spadeA.isNullOrEmpty()) return null
        val raw = runCatching { Base64.decode(spadeA, Base64.DEFAULT) }.getOrNull() ?: return null
        val length = raw.size
        if (length < 3) return null
        val key0 = (raw[0].toInt() and 0xff) xor (raw[1].toInt() and 0xff) xor (raw[2].toInt() and 0xff)
        if (key0 - 0x30 < 2) return null
        val width = length - key0 + 0x2f
        if (width < 2 || width > length - 1) return null
        val body = ByteArray(width) { raw[1 + it] }
        var left = 0x55
        var right = 0xfa
        for (i in body.indices) {
            val value = body[i].toInt() and 0xff
            val seed = if (i and 1 == 0) right else left
            if (i and 1 == 1) left = value else right = value
            body[i] = (((0xeb - Integer.bitCount(i)) + (seed xor value)) and 0xff).toByte()
        }
        val head = body[0].toInt() and 0xff
        val prefix = when (head) {
            in 0x30..0x39 -> head - 0x30
            in 0x61..0x7a -> head - 0x57
            else -> return null
        }
        val span = width - prefix
        if (span < 2 || span > body.size) return null
        val text = String(body, 1, span - 1, Charsets.US_ASCII)
        if (text.length != 32) return null
        val key = ByteArray(16)
        for (i in 0 until 16) {
            val high = digit(text[i * 2])
            val low = digit(text[i * 2 + 1])
            if (high < 0 || low < 0) return null
            key[i] = ((high shl 4) or low).toByte()
        }
        return key
    }

    private fun digit(c: Char): Int = when (c) {
        in '0'..'9' -> c - '0'
        in 'a'..'f' -> c - 'a' + 10
        in 'A'..'F' -> c - 'A' + 10
        else -> -1
    }

    fun decrypt(source: File, target: File, key: ByteArray) {
        val length = source.length()
        if (length < 16L) throw IllegalArgumentException("视频文件为空")
        val header = ByteArray(16)
        var moovOffset = -1L
        var moovSize = 0
        RandomAccessFile(source, "r").use { access ->
            var pos = 0L
            while (pos + 8 <= length) {
                access.seek(pos)
                access.readFully(header, 0, 8)
                var size = u32(header, 0).toLong() and 0xffffffffL
                val type = String(header, 4, 4, Charsets.ISO_8859_1)
                var head = 8
                if (size == 1L) {
                    if (pos + 16 > length) throw IllegalArgumentException("MP4 结构无效")
                    access.readFully(header, 8, 8)
                    size = u64(header, 8)
                    head = 16
                } else if (size == 0L) {
                    size = length - pos
                }
                if (size < head || pos + size > length) throw IllegalArgumentException("MP4 结构无效")
                if (type == "moov") {
                    moovOffset = pos
                    moovSize = size.toInt()
                    break
                }
                pos += size
            }
        }
        if (moovOffset < 0 || moovSize <= 0 || moovSize > 64 * 1024 * 1024) throw IllegalArgumentException("未找到可用的 moov")
        val moov = ByteArray(moovSize)
        RandomAccessFile(source, "r").use { access ->
            access.seek(moovOffset)
            access.readFully(moov)
        }
        val root = parse(moov, 0, moovSize).firstOrNull { it.type == "moov" } ?: throw IllegalArgumentException("moov 解析失败")
        val samples = ArrayList<Sample>()
        val chunks = ArrayList<Box>()
        val stsd = ArrayList<Box>()
        walk(listOf(root)) { box ->
            when (box.type) {
                "stbl" -> samples.addAll(trackSamples(moov, box))
                "stco", "co64" -> chunks.add(box)
                "stsd" -> stsd.add(box)
            }
        }
        if (samples.isEmpty()) throw IllegalArgumentException("未找到 CENC 加密样本")
        val patches = HashMap<Int, ByteArray>()
        for (box in stsd) patches[box.offset] = rewriteStsd(moov, box)
        prune(root)
        var rebuilt = serialize(moov, root, patches)
        val delta = moov.size - rebuilt.size
        if (delta != 0) {
            for (box in chunks) {
                val count = u32(moov, box.offset + 12)
                for (i in 0 until count) {
                    if (box.type == "stco") {
                        val at = box.offset + 16 + i * 4
                        val value = u32(moov, at).toLong() and 0xffffffffL
                        if (value >= moovOffset + moovSize) put32(moov, at, (value - delta).toInt())
                    } else {
                        val at = box.offset + 16 + i * 8
                        val value = u64(moov, at)
                        if (value >= moovOffset + moovSize) put64(moov, at, value - delta)
                    }
                }
            }
            rebuilt = serialize(moov, root, patches)
        }
        val cipher = Cipher.getInstance("AES/CTR/NoPadding")
        val secret = SecretKeySpec(key, "AES")
        val buffer = ByteArray(BUFFER)
        BufferedInputStream(FileInputStream(source), BUFFER).use { input ->
            BufferedOutputStream(FileOutputStream(target), BUFFER).use { out ->
                copy(input, out, moovOffset, buffer)
                out.write(rebuilt)
                skip(input, moovSize.toLong(), buffer)
                var pos = moovOffset + moovSize
                for (sample in samples.sortedBy { it.offset }) {
                    val gap = sample.offset - pos
                    if (gap < 0) continue
                    copy(input, out, gap, buffer)
                    val data = ByteArray(sample.size)
                    readFully(input, data)
                    val iv = ByteArray(16)
                    System.arraycopy(sample.iv, 0, iv, 0, minOf(16, sample.iv.size))
                    cipher.init(Cipher.DECRYPT_MODE, secret, IvParameterSpec(iv))
                    out.write(cipher.doFinal(data))
                    pos = sample.offset + sample.size
                }
                val tail = length - pos
                if (tail > 0) copy(input, out, tail, buffer)
            }
        }
    }

    private fun trackSamples(data: ByteArray, stbl: Box): List<Sample> {
        val kids = stbl.children ?: return emptyList()
        val stsd = kids.firstOrNull { it.type == "stsd" } ?: return emptyList()
        if (!encrypted(data, stsd)) return emptyList()
        val stsz = kids.firstOrNull { it.type == "stsz" } ?: return emptyList()
        val stsc = kids.firstOrNull { it.type == "stsc" } ?: return emptyList()
        val stco = kids.firstOrNull { it.type == "stco" } ?: return emptyList()
        val senc = kids.firstOrNull { it.type == "senc" } ?: throw IllegalArgumentException("缺少加密样本信息")
        if (u32(data, senc.offset + 8) and 0xffffff != 0) throw IllegalArgumentException("不支持子样本加密")
        val ivSize = ivSizeOf(data, stsd, senc)
        val fixed = u32(data, stsz.offset + 12)
        val count = u32(data, stsz.offset + 16)
        if (count <= 0 || count > 4_000_000) throw IllegalArgumentException("样本数量异常")
        val sizes = IntArray(count) { if (fixed != 0) fixed else u32(data, stsz.offset + 20 + it * 4) }
        val chunkCount = u32(data, stco.offset + 12)
        val chunkOffsets = LongArray(chunkCount) { u32(data, stco.offset + 16 + it * 4).toLong() and 0xffffffffL }
        val entries = u32(data, stsc.offset + 12)
        val perChunk = IntArray(chunkCount) { 1 }
        for (i in 0 until entries) {
            val first = u32(data, stsc.offset + 16 + i * 12)
            val share = u32(data, stsc.offset + 20 + i * 12)
            val next = if (i + 1 < entries) u32(data, stsc.offset + 16 + (i + 1) * 12) else chunkCount + 1
            for (ci in (first - 1) until (next - 1)) if (ci in perChunk.indices) perChunk[ci] = share
        }
        val ivCount = u32(data, senc.offset + 12)
        val base = senc.offset + 16
        val out = ArrayList<Sample>(count)
        var index = 0
        for (ci in 0 until chunkCount) {
            var offset = chunkOffsets[ci]
            val share = perChunk[ci]
            for (slot in 0 until share) {
                if (index >= count) break
                val size = sizes[index]
                if (index < ivCount) {
                    val at = base + index * ivSize
                    if (at + ivSize <= data.size) out.add(Sample(offset, size, data.copyOfRange(at, at + ivSize)))
                }
                offset += size
                index++
            }
        }
        return out
    }

    private fun encrypted(data: ByteArray, stsd: Box): Boolean {
        val content = stsd.offset + 8
        if (content + 8 > stsd.offset + stsd.size) return false
        val count = u32(data, content + 4)
        var pos = content + 8
        for (i in 0 until count) {
            if (pos + 8 > stsd.offset + stsd.size) break
            val size = u32(data, pos)
            if (size < 8) break
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            if (type == "encv" || type == "enca") return true
            pos += size
        }
        return false
    }

    private fun ivSizeOf(data: ByteArray, stsd: Box, senc: Box): Int {
        val content = stsd.offset + 8
        val count = u32(data, content + 4)
        var pos = content + 8
        for (i in 0 until count) {
            if (pos + 8 > stsd.offset + stsd.size) break
            val size = u32(data, pos)
            if (size < 8) break
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            if (type == "encv" || type == "enca") {
                val fixed = if (type == "encv") 78 else 28
                var next = pos + 8 + fixed
                while (next + 8 <= pos + size) {
                    val inner = u32(data, next)
                    if (inner < 8) break
                    val label = String(data, next + 4, 4, Charsets.ISO_8859_1)
                    if (label == "tenc" && next + 12 <= pos + size) {
                        val value = data[next + 11].toInt() and 0xff
                        if (value == 8 || value == 16) return value
                    }
                    next += inner
                }
            }
            pos += size
        }
        val ivCount = u32(data, senc.offset + 12)
        val body = senc.size - 16
        if (ivCount > 0 && body >= ivCount * 16) return 16
        return 8
    }

    private fun rewriteStsd(data: ByteArray, box: Box): ByteArray {
        val content = box.offset + 8
        val count = u32(data, content + 4)
        val out = ByteArrayOutputStream()
        out.write(data, box.offset, 16)
        var pos = content + 8
        val limit = box.offset + box.size
        for (i in 0 until count) {
            if (pos + 8 > limit) break
            val size = u32(data, pos)
            if (size < 8) break
            val type = String(data, pos + 4, 4, Charsets.ISO_8859_1)
            if (type == "encv" || type == "enca") {
                val fixed = if (type == "encv") 78 else 28
                val body = ByteArrayOutputStream()
                body.write(data, pos + 8, fixed)
                val rest = ByteArrayOutputStream()
                var original: String? = null
                var next = pos + 8 + fixed
                while (next + 8 <= pos + size) {
                    val inner = u32(data, next)
                    if (inner < 8) break
                    val label = String(data, next + 4, 4, Charsets.ISO_8859_1)
                    if (label == "sinf") {
                        var probe = next + 8
                        while (probe + 12 <= next + inner) {
                            if (String(data, probe + 4, 4, Charsets.ISO_8859_1) == "frma") {
                                original = String(data, probe + 8, 4, Charsets.ISO_8859_1)
                                break
                            }
                            val step = u32(data, probe)
                            if (step < 8) break
                            probe += step
                        }
                    } else {
                        rest.write(data, next, inner)
                    }
                    next += inner
                }
                val tail = rest.toByteArray()
                val carried = original?.takeIf { text -> text.length == 4 && text.all { it.code in 0x20..0x7e } }
                val label = if (!carried.isNullOrBlank()) carried else {
                    val text = String(tail, Charsets.ISO_8859_1)
                    when {
                        type == "enca" -> "mp4a"
                        text.contains("hvcC") -> "hvc1"
                        text.contains("avcC") -> "avc1"
                        text.contains("bv2C") -> "bvc2"
                        text.contains("bv1C") -> "bvc1"
                        else -> "hvc1"
                    }
                }
                val payload = body.toByteArray()
                val total = 8 + payload.size + tail.size
                out.write(byteArrayOf((total ushr 24).toByte(), (total ushr 16).toByte(), (total ushr 8).toByte(), total.toByte()))
                out.write(label.toByteArray(Charsets.ISO_8859_1))
                out.write(payload)
                out.write(tail)
            } else {
                out.write(data, pos, size)
            }
            pos += size
        }
        val result = out.toByteArray()
        put32(result, 0, result.size)
        return result
    }

    private fun prune(box: Box) {
        val kids = box.children ?: return
        kids.removeAll { it.type in dropped }
        for (child in kids) prune(child)
    }

    private fun serialize(data: ByteArray, box: Box, patches: Map<Int, ByteArray>): ByteArray {
        val kids = box.children
        if (kids == null) return patches[box.offset] ?: data.copyOfRange(box.offset, box.offset + box.size)
        val body = ByteArrayOutputStream()
        for (child in kids) body.write(serialize(data, child, patches))
        val payload = body.toByteArray()
        val header = data.copyOfRange(box.offset, box.offset + box.header)
        if (box.header == 8) {
            put32(header, 0, 8 + payload.size)
        } else {
            put32(header, 0, 1)
            put64(header, 8, 16L + payload.size)
        }
        val out = ByteArray(header.size + payload.size)
        System.arraycopy(header, 0, out, 0, header.size)
        System.arraycopy(payload, 0, out, header.size, payload.size)
        return out
    }

    private fun parse(data: ByteArray, start: Int, end: Int): MutableList<Box> {
        val out = ArrayList<Box>()
        var offset = start
        while (offset + 8 <= end) {
            var size = u32(data, offset)
            val type = String(data, offset + 4, 4, Charsets.ISO_8859_1)
            var header = 8
            if (size == 1) {
                if (offset + 16 > end) break
                val large = u64(data, offset + 8)
                if (large > Int.MAX_VALUE) break
                size = large.toInt()
                header = 16
            } else if (size == 0) {
                size = end - offset
            }
            if (size < header || offset + size > end) break
            val children = if (type in containers) parse(data, offset + header, offset + size) else null
            out.add(Box(type, offset, size, header, children))
            offset += size
        }
        return out
    }

    private fun walk(boxes: List<Box>, action: (Box) -> Unit) {
        for (box in boxes) {
            action(box)
            box.children?.let { walk(it, action) }
        }
    }

    private fun copy(input: InputStream, out: OutputStream, count: Long, buffer: ByteArray) {
        var left = count
        while (left > 0) {
            val want = minOf(buffer.size.toLong(), left).toInt()
            val read = input.read(buffer, 0, want)
            if (read <= 0) throw EOFException()
            out.write(buffer, 0, read)
            left -= read
        }
    }

    private fun skip(input: InputStream, count: Long, buffer: ByteArray) {
        var left = count
        while (left > 0) {
            val want = minOf(buffer.size.toLong(), left).toInt()
            val read = input.read(buffer, 0, want)
            if (read <= 0) throw EOFException()
            left -= read
        }
    }

    private fun readFully(input: InputStream, into: ByteArray) {
        var offset = 0
        while (offset < into.size) {
            val read = input.read(into, offset, into.size - offset)
            if (read <= 0) throw EOFException()
            offset += read
        }
    }

    private fun u32(data: ByteArray, offset: Int): Int =
        ((data[offset].toInt() and 0xff) shl 24) or ((data[offset + 1].toInt() and 0xff) shl 16) or
            ((data[offset + 2].toInt() and 0xff) shl 8) or (data[offset + 3].toInt() and 0xff)

    private fun u64(data: ByteArray, offset: Int): Long =
        ((data[offset].toLong() and 0xff) shl 56) or ((data[offset + 1].toLong() and 0xff) shl 48) or
            ((data[offset + 2].toLong() and 0xff) shl 40) or ((data[offset + 3].toLong() and 0xff) shl 32) or
            ((data[offset + 4].toLong() and 0xff) shl 24) or ((data[offset + 5].toLong() and 0xff) shl 16) or
            ((data[offset + 6].toLong() and 0xff) shl 8) or (data[offset + 7].toLong() and 0xff)

    private fun put32(data: ByteArray, offset: Int, value: Int) {
        data[offset] = (value ushr 24).toByte()
        data[offset + 1] = (value ushr 16).toByte()
        data[offset + 2] = (value ushr 8).toByte()
        data[offset + 3] = value.toByte()
    }

    private fun put64(data: ByteArray, offset: Int, value: Long) {
        for (i in 0 until 8) data[offset + i] = (value ushr (56 - i * 8)).toByte()
    }
}
