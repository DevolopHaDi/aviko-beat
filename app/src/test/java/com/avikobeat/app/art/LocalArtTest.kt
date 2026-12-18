package com.avikobeat.app.art

import android.graphics.Bitmap
import com.avikobeat.app.data.Song
import com.avikobeat.app.lyrics.ArraySource
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.ByteArrayOutputStream

// Phone-song covers (1.5.8): pictures Android's parsers miss are read from
// the file itself (ID3 APIC of any type, FLAC and Ogg pictures, MP4 covr),
// then the album's MediaStore picture, then a folder image; "none" is only
// remembered when every step answered.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LocalArtTest {
    @get:Rule val tmp = TemporaryFolder()

    private fun jpeg(tag: Int) = byteArrayOf(0xFF.toByte(), 0xD8.toByte(), 0xFF.toByte(), 0xE0.toByte()) + ByteArray(28) { (tag + it).toByte() }
    private fun png() = byteArrayOf(0x89.toByte(), 'P'.code.toByte(), 'N'.code.toByte(), 'G'.code.toByte(), 13, 10, 26, 10) + ByteArray(24) { 1 }

    private fun be32(v: Int) = byteArrayOf((v ushr 24).toByte(), (v ushr 16).toByte(), (v ushr 8).toByte(), v.toByte())
    private fun le32(v: Int) = byteArrayOf(v.toByte(), (v ushr 8).toByte(), (v ushr 16).toByte(), (v ushr 24).toByte())
    private fun syncsafe(v: Int) = byteArrayOf(((v ushr 21) and 0x7f).toByte(), ((v ushr 14) and 0x7f).toByte(), ((v ushr 7) and 0x7f).toByte(), (v and 0x7f).toByte())

    // ---- builders ----
    private fun apic(type: Int, img: ByteArray, desc: String = "") =
        byteArrayOf(0) + "image/jpeg".toByteArray() + byteArrayOf(0, type.toByte()) + desc.toByteArray() + byteArrayOf(0) + img

    private fun id3v23(vararg frames: Pair<String, ByteArray>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((id, data) in frames) { body.write(id.toByteArray()); body.write(be32(data.size)); body.write(byteArrayOf(0, 0)); body.write(data) }
        body.write(ByteArray(16)) // padding
        val b = body.toByteArray()
        return "ID3".toByteArray() + byteArrayOf(3, 0, 0) + syncsafe(b.size) + b + ByteArray(64) { 0x55 } // then "audio"
    }

    private fun id3v24(vararg frames: Pair<String, ByteArray>): ByteArray {
        val body = ByteArrayOutputStream()
        for ((id, data) in frames) { body.write(id.toByteArray()); body.write(syncsafe(data.size)); body.write(byteArrayOf(0, 0)); body.write(data) }
        val b = body.toByteArray()
        return "ID3".toByteArray() + byteArrayOf(4, 0, 0) + syncsafe(b.size) + b
    }

    private fun pictureStruct(type: Int, img: ByteArray): ByteArray {
        val mime = "image/png".toByteArray()
        return be32(type) + be32(mime.size) + mime + be32(0) + be32(500) + be32(500) + be32(24) + be32(0) + be32(img.size) + img
    }

    private fun vorbisComments(vararg entries: String): ByteArray {
        val vendor = "test".toByteArray()
        val out = ByteArrayOutputStream()
        out.write(le32(vendor.size)); out.write(vendor); out.write(le32(entries.size))
        for (e in entries) { val b = e.toByteArray(); out.write(le32(b.size)); out.write(b) }
        return out.toByteArray()
    }

    private fun flac(vararg blocks: Pair<Int, ByteArray>): ByteArray {
        val out = ByteArrayOutputStream()
        out.write("fLaC".toByteArray())
        val streaminfo = ByteArray(34)
        val all = listOf(0 to streaminfo) + blocks
        all.forEachIndexed { i, (type, data) ->
            val last = if (i == all.lastIndex) 0x80 else 0
            out.write(byteArrayOf((last or type).toByte(), (data.size ushr 16).toByte(), (data.size ushr 8).toByte(), data.size.toByte()))
            out.write(data)
        }
        out.write(ByteArray(32) { 0x7f })
        return out.toByteArray()
    }

    // An Ogg stream whose comment packet is split over pages of maxSeg segments.
    private fun ogg(firstPacket: ByteArray, comment: ByteArray, maxSeg: Int = 4): ByteArray {
        val out = ByteArrayOutputStream()
        fun page(segs: List<Int>, data: ByteArray) {
            out.write("OggS".toByteArray()); out.write(ByteArray(22)); out.write(segs.size)
            segs.forEach { out.write(it) }; out.write(data)
        }
        fun lacing(len: Int): List<Int> = List(len / 255) { 255 } + (len % 255)
        page(lacing(firstPacket.size), firstPacket)
        val lace = lacing(comment.size)
        var off = 0
        lace.chunked(maxSeg).forEach { segs ->
            val n = segs.sum()
            page(segs, comment.copyOfRange(off, off + n)); off += n
        }
        return out.toByteArray()
    }

    private fun atom(type: String, body: ByteArray) = be32(8 + body.size) + type.toByteArray(Charsets.ISO_8859_1) + body

    // ---- the reader ----
    @Test fun id3NonFrontPictureIsFound() {
        val back = jpeg(4)
        val f = id3v23("TIT2" to (byteArrayOf(0) + "x".toByteArray()), "APIC" to apic(4, back, "back"))
        assertArrayEquals(back, EmbeddedPicture.find(ArraySource(f)))
    }

    @Test fun id3FrontWinsOverOtherTypes() {
        val other = jpeg(0)
        val front = jpeg(3)
        val f = id3v23("APIC" to apic(6, other), "APIC" to apic(3, front))
        assertArrayEquals(front, EmbeddedPicture.find(ArraySource(f)))
    }

    @Test fun id3v24Picture() {
        val img = png()
        assertArrayEquals(img, EmbeddedPicture.find(ArraySource(id3v24("APIC" to apic(0, img)))))
    }

    @Test fun flacPictureBlock() {
        val img = png()
        val f = flac(4 to vorbisComments("TITLE=x"), 6 to pictureStruct(3, img))
        assertArrayEquals(img, EmbeddedPicture.find(ArraySource(f)))
    }

    @Test fun flacVorbisMetadataBlockPicture() {
        val img = jpeg(9)
        val b64 = java.util.Base64.getEncoder().encodeToString(pictureStruct(3, img))
        val f = flac(4 to vorbisComments("TITLE=x", "METADATA_BLOCK_PICTURE=$b64"))
        assertArrayEquals(img, EmbeddedPicture.find(ArraySource(f)))
    }

    @Test fun flacAfterId3Tag() {
        val img = png()
        val tag = id3v23("TIT2" to (byteArrayOf(0) + "x".toByteArray())).copyOfRange(0, 10 + 10 + 2 + 16)
        val f = tag + flac(6 to pictureStruct(3, img))
        assertArrayEquals(img, EmbeddedPicture.find(ArraySource(f)))
    }

    @Test fun oggVorbisAndOpusPictureOverPages() {
        val img = jpeg(5) + ByteArray(900) { 7 }
        val b64 = java.util.Base64.getEncoder().encodeToString(pictureStruct(3, img))
        val comments = vorbisComments("ARTIST=a", "METADATA_BLOCK_PICTURE=$b64")
        val vorbis = ogg(byteArrayOf(1) + "vorbis".toByteArray() + ByteArray(23), byteArrayOf(3) + "vorbis".toByteArray() + comments + byteArrayOf(1))
        assertArrayEquals(img, EmbeddedPicture.find(ArraySource(vorbis)))
        val opus = ogg("OpusHead".toByteArray() + ByteArray(11), "OpusTags".toByteArray() + comments)
        assertArrayEquals(img, EmbeddedPicture.find(ArraySource(opus)))
    }

    @Test fun mp4Covr() {
        val img = jpeg(2)
        val data = atom("data", be32(13) + be32(0) + img)
        val ilst = atom("ilst", atom("covr", data))
        val meta = atom("meta", ByteArray(4) + atom("hdlr", ByteArray(25)) + ilst)
        val f = atom("ftyp", "M4A ".toByteArray() + ByteArray(4)) + atom("moov", atom("udta", meta)) + atom("mdat", ByteArray(40))
        assertArrayEquals(img, EmbeddedPicture.find(ArraySource(f)))
    }

    @Test fun noPictureOrBrokenFile() {
        assertNull(EmbeddedPicture.find(ArraySource(id3v23("TIT2" to (byteArrayOf(0) + "x".toByteArray())))))
        assertNull(EmbeddedPicture.find(ArraySource(flac(4 to vorbisComments("TITLE=x")))))
        assertNull(EmbeddedPicture.find(ArraySource(ByteArray(100) { 3 })))
        // A picture frame claiming more bytes than the file has.
        val broken = id3v23("APIC" to apic(3, jpeg(1))).copyOfRange(0, 30)
        assertNull(EmbeddedPicture.find(ArraySource(broken)))
        // Not an image at all inside the frame.
        assertNull(EmbeddedPicture.find(ArraySource(id3v23("APIC" to apic(3, ByteArray(40) { 1 })))))
    }

    // ---- the resolver ----
    private val bmp: Bitmap get() = Bitmap.createBitmap(4, 4, Bitmap.Config.ARGB_8888)

    private fun resolver(
        thumb: (Song, Int) -> Bitmap? = { _, _ -> null },
        retriever: (Song) -> ByteArray? = { null },
        file: ByteArray? = null,
        album: (Song, Int) -> Bitmap? = { _, _ -> null },
    ) = LocalArt(
        thumbnail = thumb,
        retriever = retriever,
        openBytes = { file?.let { bytes -> object : LocalArt.ClosableSource, com.avikobeat.app.lyrics.ByteSource by ArraySource(bytes) { override fun close() {} } } },
        albumThumbnail = album,
        decodeBytes = { b, _ -> if (EmbeddedPicture.looksLikeImage(b)) bmp else null },
        decodeFile = { f, _ -> if (f.length() > 0) bmp else null },
    )

    private fun song(path: String = "") = Song(1, "t", "a", "al", 5, durationMs = 1000, path = path, sizeBytes = 10, dateAddedSec = 5)

    @Test fun apicNonFrontWhenMediaStoreHasNone() {
        val r = resolver(thumb = { _, _ -> throw java.io.FileNotFoundException("no thumbnail") }, file = id3v23("APIC" to apic(8, jpeg(1))))
            .find(song(), 256)
        assertEquals(LocalArt.Source.TAGS, r.found?.source)
    }

    @Test fun flacPictureWhenRetrieverHasNone() {
        val r = resolver(file = flac(6 to pictureStruct(3, png()))).find(song(), 256)
        assertEquals(LocalArt.Source.TAGS, r.found?.source)
    }

    @Test fun folderJpgOnly() {
        val dir = tmp.newFolder("album")
        val audio = java.io.File(dir, "01.mp3").apply { writeBytes(ByteArray(100)) }
        java.io.File(dir, "Folder.JPG").writeBytes(jpeg(3))
        val r = resolver(file = ByteArray(100)).find(song(audio.path), 256)
        assertEquals(LocalArt.Source.FOLDER, r.found?.source)
    }

    @Test fun folderNamesInOrderAnyCase() {
        val dir = tmp.newFolder("names")
        java.io.File(dir, "AlbumArtSmall.jpg").writeBytes(jpeg(1))
        java.io.File(dir, "AlbumArt_{X}_Large.jpg").writeBytes(jpeg(1))
        assertEquals("AlbumArt_{X}_Large.jpg", LocalArt.folderImage(dir)?.name)
        java.io.File(dir, "front.PNG").writeBytes(png())
        assertEquals("front.PNG", LocalArt.folderImage(dir)?.name)
        java.io.File(dir, "COVER.webp").writeBytes(jpeg(1))
        assertEquals("COVER.webp", LocalArt.folderImage(dir)?.name)
        java.io.File(dir, "notes.txt").writeText("x")
        assertEquals("COVER.webp", LocalArt.folderImage(dir)?.name)
    }

    @Test fun noneAtAllIsDefinitiveAndNeverThrows() {
        val dir = tmp.newFolder("empty")
        val audio = java.io.File(dir, "a.ogg").apply { writeBytes(ByteArray(10)) }
        val r = resolver(thumb = { _, _ -> throw java.io.FileNotFoundException() }, file = ByteArray(64)).find(song(audio.path), 256)
        assertNull(r.found)
        assertTrue(r.definitive)
    }

    @Test fun aPassingFailureIsNotRemembered() {
        val r = resolver(thumb = { _, _ -> throw java.io.IOException("busy") }).find(song(), 256)
        assertNull(r.found)
        assertFalse(r.definitive)
    }

    @Test fun mediaStoreFirstThenAlbum() {
        assertEquals(LocalArt.Source.MEDIASTORE, resolver(thumb = { _, _ -> bmp }, file = id3v23("APIC" to apic(3, jpeg(1)))).find(song(), 256).found?.source)
        assertEquals(LocalArt.Source.ALBUM, resolver(album = { _, _ -> bmp }).find(song(), 256).found?.source)
        assertEquals(LocalArt.Source.RETRIEVER, resolver(retriever = { jpeg(1) }).find(song(), 256).found?.source)
    }

    @Test fun fingerprintFollowsTheFile() {
        val a = song("/m/a.mp3")
        assertTrue(LocalArt.fingerprint(a) != LocalArt.fingerprint(a.copy(sizeBytes = 11)))
        assertTrue(LocalArt.fingerprint(a) != LocalArt.fingerprint(a.copy(path = "/m/b.mp3")))
        assertEquals(LocalArt.albumSeed(a), LocalArt.albumSeed(a.copy(id = 2, title = "other")))
    }

    @Test fun generatedCoverIsAPicture() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        val b = GeneratedArt.draw(app, "al|a", 128)
        assertEquals(128, b.width)
    }
}

// 2.5.1: forget() cleared "no picture" marks by "<id>:", which never matched
// the "v2|<id>|..." fingerprints; the prefix is now shared.
class LocalArtFingerprintTest {
    @org.junit.Test fun prefixMatchesFingerprint() {
        val s = com.avikobeat.app.data.Song(id = 42, title = "t", artist = "a", album = "", albumId = 1, durationMs = 1000, path = "/m/x.mp3")
        org.junit.Assert.assertTrue(LocalArt.fingerprint(s).startsWith(LocalArt.fingerprintPrefix(42)))
        org.junit.Assert.assertFalse(LocalArt.fingerprint(s).startsWith(LocalArt.fingerprintPrefix(4)))
    }
}
