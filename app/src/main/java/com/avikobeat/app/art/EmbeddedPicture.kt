package com.avikobeat.app.art

import com.avikobeat.app.lyrics.ByteSource

// The picture stored inside an audio file, read from its bytes without
// Android, for files where MediaMetadataRetriever / MediaStore find none
// (1.5.8, owner report: phone songs with a cover showed none). Covers:
//  - ID3v2.2/2.3/2.4 (MP3, also before a FLAC stream): PIC / APIC of ANY
//    picture type (front cover preferred, then "other", then the first);
//    tag and frame unsynchronisation; compressed or encrypted frames skipped.
//  - FLAC: the PICTURE metadata block, and Vorbis comments
//    METADATA_BLOCK_PICTURE (base64) or the old COVERART.
//  - Ogg Vorbis / Opus: the same comments in the comment packet (pages put
//    back together).
//  - MP4 / M4A: moov/udta/meta/ilst/covr/data.
// Returns the image bytes (JPEG, PNG, WebP, ...) or null. Never throws;
// pictures larger than MAX_PICTURE are left out (no OOM on a 3 GB phone).
object EmbeddedPicture {
    const val MAX_PICTURE = 12 * 1024 * 1024
    private const val FRONT = 3
    private const val OTHER = 0

    fun find(src: ByteSource): ByteArray? = try {
        val head = src.read(0, 12)
        when {
            head.size >= 10 && head[0] == 'I'.code.toByte() && head[1] == 'D'.code.toByte() && head[2] == '3'.code.toByte() -> {
                val (pic, end) = id3(src)
                // FLAC with an ID3 tag in front: look at the FLAC blocks too.
                pic ?: if (ascii(src.read(end, 4)) == "fLaC") flac(src, end) else null
            }
            head.size >= 4 && ascii(head, 0, 4) == "fLaC" -> flac(src, 0)
            head.size >= 4 && ascii(head, 0, 4) == "OggS" -> ogg(src)
            head.size >= 8 && ascii(head, 4, 4) == "ftyp" -> mp4(src)
            else -> null
        }?.takeIf { looksLikeImage(it) }
    } catch (_: Exception) {
        null
    } catch (_: OutOfMemoryError) {
        null
    }

    // A known image signature: JPEG, PNG, GIF, WebP, BMP.
    fun looksLikeImage(b: ByteArray): Boolean {
        if (b.size < 12) return false
        val u = { i: Int -> b[i].toInt() and 0xff }
        return (u(0) == 0xFF && u(1) == 0xD8) ||
            (u(0) == 0x89 && b[1] == 'P'.code.toByte() && b[2] == 'N'.code.toByte() && b[3] == 'G'.code.toByte()) ||
            ascii(b, 0, 3) == "GIF" ||
            (ascii(b, 0, 4) == "RIFF" && ascii(b, 8, 4) == "WEBP") ||
            ascii(b, 0, 2) == "BM"
    }

    // Keeps the best of several pictures: front cover, then other, then the first.
    private class Pick {
        var bytes: ByteArray? = null
        private var rank = Int.MAX_VALUE
        fun offer(type: Int, data: ByteArray?) {
            if (data == null || data.isEmpty() || !looksLikeImage(data)) return
            val r = when (type) { FRONT -> 0; OTHER -> 1; else -> 2 }
            if (r < rank) { rank = r; bytes = data }
        }
        val done get() = rank == 0
    }

    // ---------- ID3v2 ----------
    // The picture and where the tag ends.
    private fun id3(src: ByteSource): Pair<ByteArray?, Long> {
        val h = src.read(0, 10)
        val major = h[3].toInt()
        val flags = h[5].toInt()
        val tagSize = syncsafe(h, 6)
        val tagEnd = 10L + tagSize + (if (flags and 0x10 != 0) 10 else 0)
        if (major !in 2..4 || tagSize <= 0) return null to tagEnd
        // Whole-tag unsynchronisation (v2.2/2.3; in 2.4 it is per frame).
        val tagUnsync = flags and 0x80 != 0
        val body: ByteSource = if (tagUnsync && major < 4) {
            if (tagSize > MAX_PICTURE * 2) return null to tagEnd
            com.avikobeat.app.lyrics.ArraySource(unsync(src.read(10, tagSize)).let { ByteArray(10) + it })
        } else src
        val end = minOf(10L + (if (tagUnsync && major < 4) body.size - 10 else tagSize.toLong()), body.size)
        var pos = 10L
        if (flags and 0x40 != 0 && major >= 3) {
            val e = body.read(pos, 4)
            if (e.size < 4) return null to tagEnd
            pos += if (major == 4) syncsafe(e, 0) else (be32(e, 0) + 4)
        }
        val pick = Pick()
        val headLen = if (major == 2) 6 else 10
        while (pos + headLen <= end && !pick.done) {
            val fh = body.read(pos, headLen)
            if (fh.size < headLen || fh[0].toInt() == 0) break
            val id = ascii(fh, 0, if (major == 2) 3 else 4)
            val size = when (major) {
                2 -> ((fh[3].toInt() and 0xff) shl 16) or ((fh[4].toInt() and 0xff) shl 8) or (fh[5].toInt() and 0xff)
                4 -> syncsafe(fh, 4)
                else -> be32(fh, 4)
            }
            val dataPos = pos + headLen
            if (size <= 0 || dataPos + size > end) break
            if ((id == "APIC" || id == "PIC") && size <= MAX_PICTURE + 1024) {
                val fmt = if (major == 2) 0 else (fh[9].toInt() and 0xff)
                // v2.3: 0x80 compressed, 0x40 encrypted; v2.4: 0x08 compressed, 0x04 encrypted.
                val skip = if (major == 3) fmt and 0xC0 != 0 else if (major == 4) fmt and 0x0C != 0 else false
                if (!skip) {
                    var data = body.read(dataPos, size)
                    var start = 0
                    if (major == 4) {
                        // Data length indicator (4 bytes) first when flagged.
                        if (fmt and 0x01 != 0) start = 4
                        if (fmt and 0x02 != 0) data = unsync(data.copyOfRange(start, data.size)).also { start = 0 }
                    }
                    val (type, img) = apic(data, start, major == 2)
                    pick.offer(type, img)
                }
            }
            pos = dataPos + size
        }
        return pick.bytes to tagEnd
    }

    // APIC: encoding, mime (v2.2: 3-letter format), type, description, data.
    private fun apic(b: ByteArray, from: Int, v22: Boolean): Pair<Int, ByteArray?> {
        if (b.size < from + 4) return -1 to null
        val enc = b[from].toInt() and 0xff
        var i = from + 1
        if (v22) {
            i += 3
        } else {
            while (i < b.size && b[i].toInt() != 0) i++
            i++ // the mime's end
        }
        if (i >= b.size) return -1 to null
        val mimeOrUrl = if (v22) ascii(b, from + 1, 3) else ascii(b, from + 1, (i - from - 2).coerceAtLeast(0))
        if (mimeOrUrl == "-->") return -1 to null // a link, not a picture
        val type = b[i].toInt() and 0xff
        i++
        // Description, ended by one zero (Latin-1/UTF-8) or two (UTF-16).
        if (enc == 1 || enc == 2) {
            while (i + 1 < b.size && !(b[i].toInt() == 0 && b[i + 1].toInt() == 0)) i += 2
            i += 2
        } else {
            while (i < b.size && b[i].toInt() != 0) i++
            i++
        }
        if (i >= b.size) return type to null
        var data = b.copyOfRange(i, b.size)
        // Some taggers leave an extra zero before the image.
        if (!looksLikeImage(data) && data.size > 1 && data[0].toInt() == 0) data = data.copyOfRange(1, data.size)
        return type to data
    }

    private fun unsync(b: ByteArray): ByteArray {
        val out = java.io.ByteArrayOutputStream(b.size)
        var i = 0
        while (i < b.size) {
            out.write(b[i].toInt())
            if ((b[i].toInt() and 0xff) == 0xFF && i + 1 < b.size && b[i + 1].toInt() == 0) i++
            i++
        }
        return out.toByteArray()
    }

    // ---------- FLAC ----------
    private fun flac(src: ByteSource, start: Long): ByteArray? {
        var pos = start + 4
        val pick = Pick()
        while (pos + 4 <= src.size && !pick.done) {
            val h = src.read(pos, 4)
            if (h.size < 4) break
            val last = h[0].toInt() and 0x80 != 0
            val type = h[0].toInt() and 0x7f
            val len = ((h[1].toInt() and 0xff) shl 16) or ((h[2].toInt() and 0xff) shl 8) or (h[3].toInt() and 0xff)
            if (type == 6 && len in 32..(MAX_PICTURE + 4096)) {
                picture(src.read(pos + 4, len))?.let { (t, d) -> pick.offer(t, d) }
            } else if (type == 4 && len in 8..(MAX_PICTURE * 2)) {
                comments(src.read(pos + 4, len), 0, pick)
            }
            pos += 4 + len
            if (last) break
        }
        return pick.bytes
    }

    // The FLAC PICTURE structure (also the base64 of METADATA_BLOCK_PICTURE).
    internal fun picture(b: ByteArray): Pair<Int, ByteArray>? {
        if (b.size < 32) return null
        var i = 0
        val type = be32(b, i); i += 4
        val mimeLen = be32(b, i); i += 4
        if (mimeLen < 0 || i + mimeLen > b.size) return null
        i += mimeLen
        val descLen = be32(b, i); i += 4
        if (descLen < 0 || i + descLen > b.size) return null
        i += descLen
        i += 16 // width, height, depth, colours
        if (i + 4 > b.size) return null
        val len = be32(b, i); i += 4
        if (len <= 0 || len > MAX_PICTURE || i + len > b.size) return null
        return type to b.copyOfRange(i, i + len)
    }

    // Vorbis comments starting at from (vendor, count, entries).
    private fun comments(b: ByteArray, from: Int, pick: Pick) {
        var i = from
        if (i + 4 > b.size) return
        val vendorLen = le32(b, i); i += 4
        if (vendorLen < 0 || i + vendorLen + 4 > b.size) return
        i += vendorLen
        val count = le32(b, i); i += 4
        repeat(count.coerceAtMost(10_000)) {
            if (i + 4 > b.size) return
            val len = le32(b, i); i += 4
            if (len < 0 || i + len > b.size) return
            val eq = (i until i + len).firstOrNull { b[it] == '='.code.toByte() } ?: run { i += len; return@repeat }
            val key = ascii(b, i, eq - i).uppercase()
            if (key == "METADATA_BLOCK_PICTURE" || key == "COVERART") {
                val raw = runCatching { java.util.Base64.getMimeDecoder().decode(b.copyOfRange(eq + 1, i + len)) }.getOrNull()
                if (raw != null) {
                    if (key == "METADATA_BLOCK_PICTURE") picture(raw)?.let { (t, d) -> pick.offer(t, d) }
                    else pick.offer(OTHER, raw)
                }
            }
            i += len
            if (pick.done) return
        }
    }

    // ---------- Ogg (Vorbis, Opus) ----------
    private fun ogg(src: ByteSource): ByteArray? {
        var pos = 0L
        val packet = java.io.ByteArrayOutputStream()
        var packets = 0
        var pages = 0
        // The comment packet is the second one; it may span many pages.
        while (pos + 27 <= src.size && pages < 4096) {
            val h = src.read(pos, 27)
            if (h.size < 27 || ascii(h, 0, 4) != "OggS") return null
            val segs = h[26].toInt() and 0xff
            val table = src.read(pos + 27, segs)
            if (table.size < segs) return null
            var dataPos = pos + 27 + segs
            for (s in 0 until segs) {
                val len = table[s].toInt() and 0xff
                if (packets == 1) {
                    packet.write(src.read(dataPos, len))
                    if (packet.size() > MAX_PICTURE * 2) return null
                }
                dataPos += len
                if (len < 255) {
                    packets++
                    if (packets == 2) return oggComments(packet.toByteArray())
                }
            }
            pos = dataPos
            pages++
        }
        return null
    }

    private fun oggComments(p: ByteArray): ByteArray? {
        val pick = Pick()
        when {
            p.size > 7 && p[0].toInt() == 3 && ascii(p, 1, 6) == "vorbis" -> comments(p, 7, pick)
            p.size > 8 && ascii(p, 0, 8) == "OpusTags" -> comments(p, 8, pick)
        }
        return pick.bytes
    }

    // ---------- MP4 ----------
    private val containers = setOf("moov", "udta", "meta", "ilst", "covr")

    private fun mp4(src: ByteSource): ByteArray? = atoms(src, 0, src.size, 0, false)

    private fun atoms(src: ByteSource, from: Long, to: Long, depth: Int, inCovr: Boolean): ByteArray? {
        if (depth > 8) return null
        var pos = from
        while (pos + 8 <= to) {
            val h = src.read(pos, 16)
            if (h.size < 8) return null
            var size = be32(h, 0).toLong() and 0xffffffffL
            val type = ascii(h, 4, 4)
            var header = 8L
            if (size == 1L && h.size >= 16) { size = be64(h, 8); header = 16 }
            if (size == 0L) size = to - pos
            if (size < header || pos + size > to) return null
            if (inCovr && type == "data") {
                val len = size - header - 8
                if (len in 12..MAX_PICTURE.toLong()) {
                    val img = src.read(pos + header + 8, len.toInt())
                    if (looksLikeImage(img)) return img
                }
            } else if (type in containers) {
                val skip = if (type == "meta") 4 else 0
                atoms(src, pos + header + skip, pos + size, depth + 1, type == "covr")?.let { return it }
            }
            pos += size
        }
        return null
    }

    // ---------- bytes ----------
    private fun ascii(b: ByteArray, from: Int = 0, len: Int = b.size): String =
        if (from < 0 || len <= 0 || from + len > b.size) "" else String(b, from, len, Charsets.ISO_8859_1)

    private fun syncsafe(b: ByteArray, i: Int) =
        ((b[i].toInt() and 0x7f) shl 21) or ((b[i + 1].toInt() and 0x7f) shl 14) or
            ((b[i + 2].toInt() and 0x7f) shl 7) or (b[i + 3].toInt() and 0x7f)

    private fun be32(b: ByteArray, i: Int) =
        ((b[i].toInt() and 0xff) shl 24) or ((b[i + 1].toInt() and 0xff) shl 16) or
            ((b[i + 2].toInt() and 0xff) shl 8) or (b[i + 3].toInt() and 0xff)

    private fun be64(b: ByteArray, i: Int): Long =
        (be32(b, i).toLong() shl 32) or (be32(b, i + 4).toLong() and 0xffffffffL)

    private fun le32(b: ByteArray, i: Int) =
        (b[i].toInt() and 0xff) or ((b[i + 1].toInt() and 0xff) shl 8) or
            ((b[i + 2].toInt() and 0xff) shl 16) or ((b[i + 3].toInt() and 0xff) shl 24)
}
