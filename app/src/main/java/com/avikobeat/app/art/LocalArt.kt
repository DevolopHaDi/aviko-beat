package com.avikobeat.app.art

import android.graphics.Bitmap
import com.avikobeat.app.data.Song
import com.avikobeat.app.lyrics.ByteSource
import java.io.File
import java.io.FileNotFoundException

// Where a phone song's own cover comes from (1.5.8; owner report: some phone
// songs showed no cover although they have one). One resolver for every
// place a cover is drawn: lists, the player, mix covers, the lock screen controls and
// the media notification all go through Artwork.song, which asks this.
//
// Causes found in 1.5.7: on Android 10+ only MediaStore's thumbnail was
// asked. It misses pictures Android's own parsers do not read (Ogg/Opus
// METADATA_BLOCK_PICTURE, some ID3 pictures that are not the front cover or
// are unsynchronised, odd MP4 files), and any failure, even a passing one
// (MediaStore busy right after a scan), was written to noart.txt and never
// tried again for that file.
//
// Order, first that gives a picture wins:
//  1. MEDIASTORE: the song's MediaStore thumbnail (Android 10+; MediaStore
//     reads the embedded picture, and folder images it can see), or the album
//     art row below Android 10. Fast, the system caches it.
//  2. RETRIEVER: MediaMetadataRetriever.getEmbeddedPicture.
//  3. TAGS: our own reader (EmbeddedPicture): ID3 APIC of any type, FLAC and
//     Vorbis/Opus pictures, MP4 covr.
//  4. ALBUM: MediaStore's album thumbnail (Android 10+).
//  5. FOLDER: cover / folder / front / album / AlbumArt* .jpg .png .webp next
//     to the file. Readable directly up to Android 12; on 13+ the app has
//     only the audio permission, so this works where the file system lets
//     it, and MediaStore (1.) already covers folder images it indexed.
// Nothing found: Cover / TrackCover draw the generated cover of the album
// (GeneratedCover), and the notification gets the same as a picture
// (Artwork.generated), so no song is ever blank.
//
// "No picture" is remembered only when every step answered (no exceptions
// other than MediaStore's "no thumbnail"), keyed by the file's fingerprint,
// so a replaced or re-tagged file is looked at again.
class LocalArt(
    private val thumbnail: (Song, Int) -> Bitmap?,
    private val retriever: (Song) -> ByteArray?,
    private val openBytes: (Song) -> ClosableSource?,
    private val albumThumbnail: (Song, Int) -> Bitmap?,
    private val decodeBytes: (ByteArray, Int) -> Bitmap?,
    private val decodeFile: (File, Int) -> Bitmap?,
) {
    enum class Source { MEDIASTORE, RETRIEVER, TAGS, ALBUM, FOLDER }

    class Found(val bitmap: Bitmap, val source: Source)

    // found = the picture; definitive = every step answered, so "none" may be remembered.
    class Result(val found: Found?, val definitive: Boolean)

    interface ClosableSource : ByteSource, java.io.Closeable

    fun find(song: Song, size: Int): Result {
        var sure = true
        fun <T> step(block: () -> T?): T? = try {
            block()
        } catch (_: FileNotFoundException) {
            null // MediaStore: "no thumbnail" for this item
        } catch (_: OutOfMemoryError) {
            sure = false
            null
        } catch (_: Exception) {
            sure = false
            null
        }

        step { thumbnail(song, size) }?.let { return Result(Found(it, Source.MEDIASTORE), true) }
        step { retriever(song)?.let { decodeBytes(it, size) } }?.let { return Result(Found(it, Source.RETRIEVER), true) }
        step {
            openBytes(song)?.use { src -> EmbeddedPicture.find(src) }?.let { decodeBytes(it, size) }
        }?.let { return Result(Found(it, Source.TAGS), true) }
        step { albumThumbnail(song, size) }?.let { return Result(Found(it, Source.ALBUM), true) }
        step {
            val dir = song.path.takeIf { it.isNotBlank() }?.let { File(it).parentFile }
            dir?.let { folderImage(it) }?.let { decodeFile(it, size) }
        }?.let { return Result(Found(it, Source.FOLDER), true) }
        return Result(null, sure)
    }

    companion object {
        // Changes when the file is replaced, moved or re-tagged (size).
        fun fingerprint(song: Song): String = "${fingerprintPrefix(song.id)}${song.path}|${song.sizeBytes}|${song.dateAddedSec}"

        // The start every fingerprint of this song id has.
        fun fingerprintPrefix(songId: Long): String = "v2|$songId|"

        private val NAMES = listOf("cover", "folder", "front", "album")
        private val EXTENSIONS = setOf("jpg", "jpeg", "png", "webp")

        // The folder's own picture, best name first; case does not matter.
        fun folderImage(dir: File): File? {
            val files = dir.listFiles() ?: return null
            val images = files.filter { it.isFile && it.extension.lowercase() in EXTENSIONS && it.length() in 1..(EmbeddedPicture.MAX_PICTURE.toLong()) }
            for (n in NAMES) images.firstOrNull { it.nameWithoutExtension.equals(n, ignoreCase = true) }?.let { return it }
            // AlbumArt.jpg, AlbumArt_{GUID}_Large.jpg (Windows Media), the small one last.
            val art = images.filter { it.nameWithoutExtension.lowercase().startsWith("albumart") }
            return art.firstOrNull { !it.nameWithoutExtension.lowercase().endsWith("small") } ?: art.firstOrNull()
        }

        // The seed of an album's generated cover: every song of one album
        // gets the same colours.
        fun albumSeed(song: Song): String {
            val artist = song.albumArtist.ifBlank { song.artist }
            return if (song.album.isBlank() || com.avikobeat.app.data.LibraryGrouping.isUnknown(song.album)) "${song.title}|$artist"
            else "${song.album}|$artist"
        }
    }
}

// Random access to an opened file for EmbeddedPicture.
class ChannelBytes(private val stream: java.io.FileInputStream, private val pfd: android.os.ParcelFileDescriptor?) : LocalArt.ClosableSource {
    private val ch = stream.channel
    override val size: Long get() = ch.size()
    override fun read(pos: Long, len: Int): ByteArray {
        if (pos >= size || len <= 0) return ByteArray(0)
        val n = minOf(len.toLong(), size - pos).toInt()
        val buf = java.nio.ByteBuffer.allocate(n)
        var p = pos
        while (buf.hasRemaining()) {
            val r = ch.read(buf, p)
            if (r <= 0) break
            p += r
        }
        return buf.array().copyOf(buf.position())
    }

    override fun close() {
        runCatching { stream.close() }
        runCatching { pfd?.close() }
    }
}
