package com.avikobeat.app.lyrics

import android.content.Context
import android.net.Uri
import android.util.LruCache
import com.avikobeat.app.Nava
import com.avikobeat.app.data.Song
import com.avikobeat.app.db.LyricsEntity
import com.avikobeat.app.library.MediaStoreScanner
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.channels.FileChannel

// Finds a song's lyrics: a file the user picked, then what the phone has
// (an .lrc next to the song or lyrics inside the file: ID3 SYLT, LRC in
// USLT/TXXX, Vorbis or MP4 lyrics; timed before plain). Only when the phone
// has none at all (2.5.2) and "Find lyrics online" is on, an online lookup
// (OnlineLyrics, both builds since 2.5.2): it never replaces lyrics the user
// wrote or the file's own. Where lyrics came from is never shown.
class LyricsRepository(private val context: Context) {
    private val online by lazy {
        // The 2.5.1 answers (small files) are dropped once: 2.5.2 asks again
        // with stricter matching and keeps the answers in the database.
        runCatching { File(context.filesDir, "lyrics-online").takeIf { it.exists() }?.deleteRecursively() }
        OnlineLyrics(RoomLyricsCache)
    }

    private object RoomLyricsCache : LyricsCache {
        override suspend fun get(track: String): LyricsCache.Record? =
            Nava.db.dao().lyricsLookup(track)?.let { LyricsCache.Record(it.text, it.found, it.updatedAt) }

        override suspend fun put(track: String, r: LyricsCache.Record) =
            Nava.db.dao().putLyricsLookup(com.avikobeat.app.db.LyricsLookupEntity(track, r.text, r.found, r.at))
    }

    // Lyrics or null (none) per song.
    private val cache = LruCache<Long, Result>(40)

    private class Result(val lyrics: Lyrics?)

    suspend fun load(song: Song): Lyrics? {
        cache.get(song.id)?.let { return it.lyrics }
        val (l, sure) = withContext(Dispatchers.IO) { find(song) }
        // A lookup the network broke off is asked again next time (and on a
        // network change, see LyricsPane).
        if (sure) cache.put(song.id, Result(l))
        return l
    }

    // Forget the per-song answers that were not final (the toggle changed).
    fun clearMemory() = cache.evictAll()

    // The lyrics, and whether the answer is final for now (false when the
    // online lookup could not reach the network).
    private suspend fun find(song: Song): Pair<Lyrics?, Boolean> {
        // What the user added for this song always wins.
        runCatching { Nava.db.dao().lyrics(song.id) }.getOrNull()?.let { LrcParser.parse(it) }?.let { return it to true }
        val phone = listOfNotNull(
            runCatching { sidecar(song) }.getOrNull()?.let { LrcParser.parse(it) },
            runCatching { embedded(song) }.getOrNull()?.let { LrcParser.parse(it) },
        )
        // The phone's own lyrics are never replaced by an online answer.
        if (!OnlineRule.asks(hasUserLyrics = false, phone = phone, toggleOn = true)) return LyricsChoice.pick(phone, null, null) to true
        if (!OnlineRule.asks(hasUserLyrics = false, phone = phone, toggleOn = com.avikobeat.app.Settings.value.lyricsOnline)) {
            // Off: nothing goes out; an answer found earlier is still shown.
            return runCatching { online.cached(song) }.getOrNull()?.lyrics to false
        }
        val web = runCatching { online.lookup(song) }.getOrNull()
        return web?.lyrics to (web != null)
    }

    // song.mp3 -> song.lrc (any case), readable where storage access allows it.
    private fun sidecar(song: Song): String? {
        if (song.path.isEmpty()) return null
        val base = song.path.substringBeforeLast('.')
        for (ext in listOf(".lrc", ".LRC", ".txt")) {
            val f = File(base + ext)
            val text = runCatching { if (f.canRead() && f.length() < 512 * 1024) readText(f) else null }.getOrNull()
            if (text != null) return text
        }
        return null
    }

    private fun readText(f: File): String {
        val bytes = f.readBytes()
        return decode(bytes)
    }

    // UTF-8 most of the time; old Persian LRC files are often Windows-1256.
    private fun decode(bytes: ByteArray): String {
        val utf8 = String(bytes, Charsets.UTF_8)
        if (!utf8.contains('\uFFFD')) return utf8
        return runCatching { String(bytes, charset("windows-1256")) }.getOrDefault(utf8)
    }

    private fun embedded(song: Song): String? = runCatching {
        context.contentResolver.openFileDescriptor(MediaStoreScanner.songUri(song.id), "r")?.use { pfd ->
            FileInputStream(pfd.fileDescriptor).channel.use { ch -> AudioTags.read(ChannelSource(ch)) }
        }
    }.getOrNull()

    // A lyrics file the user chose for the song (from the player).
    suspend fun import(song: Song, uri: Uri): Boolean {
        val text = readFile(uri) ?: return false
        return save(LyricsTarget(songId = song.id), text)
    }

    // ---- lyrics the user adds (phone songs only since 1.5.3) ----

    // Goes up when the user's lyrics change, so the lyrics view reloads.
    private val versionState = kotlinx.coroutines.flow.MutableStateFlow(0)
    val version: kotlinx.coroutines.flow.StateFlow<Int> = versionState

    // The text of an .lrc or .txt file the user picked, or null when it is
    // too big or not text.
    suspend fun readFile(uri: Uri): String? = withContext(Dispatchers.IO) {
        val bytes = runCatching {
            context.contentResolver.openInputStream(uri)?.use { input ->
                val out = java.io.ByteArrayOutputStream()
                val buf = ByteArray(16 * 1024)
                while (true) {
                    val n = input.read(buf)
                    if (n < 0) break
                    out.write(buf, 0, n)
                    if (out.size() > LyricsInput.MAX_BYTES) return@use null
                }
                out.toByteArray()
            }
        }.getOrNull() ?: return@withContext null
        LyricsInput.text(bytes, ::decode)
    }

    // The user's own lyrics for a song, as typed or picked (null: none).
    suspend fun userText(t: LyricsTarget): String? = withContext(Dispatchers.IO) {
        runCatching {
            when {
                t.songId != null -> Nava.db.dao().lyrics(t.songId)
                t.catalogId != null -> Nava.db.dao().catalogLyrics(t.catalogId)
                else -> null
            }
        }.getOrNull()
    }

    // Saves pasted or picked lyrics: synced when the text has LRC time tags,
    // plain scrolling text otherwise. False when there is nothing to show.
    suspend fun save(t: LyricsTarget, raw: String): Boolean = withContext(Dispatchers.IO) {
        val text = LyricsInput.clean(raw) ?: return@withContext false
        val dao = Nava.db.dao()
        when {
            t.songId != null -> dao.putLyrics(LyricsEntity(t.songId, text))
            t.catalogId != null -> dao.putCatalogLyrics(com.avikobeat.app.db.CatalogLyricsEntity(t.catalogId, text, System.currentTimeMillis()))
            else -> return@withContext false
        }
        forget(t)
        true
    }

    suspend fun remove(t: LyricsTarget) {
        withContext(Dispatchers.IO) {
            runCatching {
                when {
                    t.songId != null -> Nava.db.dao().removeLyrics(t.songId)
                    t.catalogId != null -> Nava.db.dao().removeCatalogLyrics(t.catalogId)
                }
            }
        }
        forget(t)
    }

    private fun forget(t: LyricsTarget) {
        t.songId?.let { cache.remove(it) }
        t.catalogId?.let { id -> catalogCache.snapshot().keys.filter { it.startsWith("$id|") }.forEach { catalogCache.remove(it) } }
        versionState.value = versionState.value + 1
    }

    // ---- lyrics the owner publishes with a Nava song ----

    private val catalogCache = LruCache<String, Result>(20)

    // From the phone's copy when there is one, otherwise through the mirrors
    // (raced; a filtered host costs nothing when another answers). Saved for
    // offline use. Null when there are none or no mirror answered.
    // Only the owner's file: lyrics a user saved for a catalog song in 1.5.2
    // stay in catalog_lyrics but are not shown (LyricsRules).
    suspend fun loadCatalog(item: com.avikobeat.app.catalog.CatalogItem, ownersToo: Boolean = true): Lyrics? {
        val url = LyricsRules.catalogUrl(item.lyricsUrl, ownersToo) ?: return null
        val key = item.id + "|" + url
        catalogCache.get(key)?.let { return it.lyrics }
        val dir = File(context.filesDir, "catalog/lyrics").apply { mkdirs() }
        val file = File(dir, item.id.replace(Regex("[^A-Za-z0-9_-]"), "_") + "-" + Integer.toHexString(url.hashCode()) + ".lrc")
        val text = withContext(Dispatchers.IO) {
            runCatching { if (file.exists()) file.readText() else null }.getOrNull()
                ?: com.avikobeat.app.catalog.Mirrors.race(
                    com.avikobeat.app.catalog.Mirrors.alternatives(url), 10_000,
                    { com.avikobeat.app.net.Http.text(it, 512 * 1024, 3000, 6000) },
                ) { t, _ -> t.takeIf { LrcParser.parse(it) != null } ?: error("empty") }?.first?.also { t ->
                    runCatching {
                        dir.listFiles { f -> f.name.startsWith(file.name.substringBeforeLast('-')) }?.forEach { it.delete() }
                        file.writeText(t)
                    }
                }
        } ?: return null
        val l = LrcParser.parse(text)
        catalogCache.put(key, Result(l))
        return l
    }

    suspend fun removeImported(song: Song) {
        withContext(Dispatchers.IO) { Nava.db.dao().removeLyrics(song.id) }
        cache.remove(song.id)
    }

    private class ChannelSource(private val ch: FileChannel) : ByteSource {
        override val size: Long get() = ch.size()
        override fun read(pos: Long, len: Int): ByteArray {
            if (pos >= size || len <= 0) return ByteArray(0)
            val n = minOf(len.toLong(), size - pos).toInt()
            val buf = ByteBuffer.allocate(n)
            var p = pos
            while (buf.hasRemaining()) {
                val r = ch.read(buf, p)
                if (r <= 0) break
                p += r
            }
            return buf.array().copyOf(buf.position())
        }
    }
}
