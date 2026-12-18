package com.avikobeat.app.sound

import android.content.Context
import com.avikobeat.app.data.Song
import com.avikobeat.app.db.MusicDao
import com.avikobeat.app.db.SoundFeaturesEntity
import com.avikobeat.app.library.MediaStoreScanner
import com.avikobeat.app.mood.PcmDecoder
import java.io.File

// The measured sound of phone songs in Room (table sound_features), one row
// per file fingerprint, so only new or changed files are measured again and
// a removed file's row goes. Used by the Myket build's background work
// (SoundWork) and its mixes; the GitHub build never measures anything.
object SoundStore {
    // Bump when the measures change: every song is measured again.
    const val VERSION = 1

    // id, path, size and the file's change time: a re-tagged or replaced
    // file gets a new key.
    fun key(song: Song, mtime: Long = mtime(song)): String =
        "v$VERSION|${song.id}|${song.path}|${song.sizeBytes}|${if (mtime > 0) mtime else song.dateAddedSec}"

    private fun mtime(song: Song): Long =
        if (song.path.isNotEmpty()) runCatching { File(song.path).lastModified() }.getOrDefault(0L) else 0L

    fun profile(e: SoundFeaturesEntity): SoundProfile? = if (!e.ok) null else SoundProfile(
        bpm = e.bpm, beatClarity = e.beatClarity, loudnessDb = e.loudnessDb, dynamicDb = e.dynamicDb,
        centroidHz = e.centroidHz, brightness = e.brightness, onsetRate = e.onsetRate, majorness = e.majorness, key = e.musicKey,
    )

    fun entity(key: String, song: Song, p: SoundProfile?, now: Long) = SoundFeaturesEntity(
        key = key, songId = song.id, ok = p != null,
        bpm = p?.bpm ?: 0f, beatClarity = p?.beatClarity ?: 0f, loudnessDb = p?.loudnessDb ?: -90f, dynamicDb = p?.dynamicDb ?: 0f,
        centroidHz = p?.centroidHz ?: 0f, brightness = p?.brightness ?: 0f, onsetRate = p?.onsetRate ?: 0f,
        majorness = p?.majorness ?: 0f, musicKey = p?.key ?: 0, analyzedAt = now,
    )

    // Profiles by song id (decodable songs only) for the mixes.
    fun profiles(rows: List<SoundFeaturesEntity>): Map<Long, SoundProfile> {
        val out = HashMap<Long, SoundProfile>()
        for (r in rows) profile(r)?.let { out[r.songId] = it }
        return out
    }

    // When the mixes are made again while the songs are being measured:
    // 0 until enough songs are measured for sound mixes, then every
    // STAGE_SONGS more (and with the day, the library or a like as before).
    fun stage(rows: List<SoundFeaturesEntity>): Int {
        val ok = rows.count { it.ok }
        return if (ok < SoundMixes.MIN_ANALYZED) 0 else 1 + ok / STAGE_SONGS
    }

    const val STAGE_SONGS = 250

    // How far along: songs of the library with a row (measured or not
    // decodable) out of all.
    data class Progress(val done: Int, val total: Int) {
        val complete: Boolean get() = total > 0 && done >= total
    }

    fun progress(songs: List<Song>, rows: List<SoundFeaturesEntity>): Progress {
        val ids = rows.mapTo(HashSet()) { it.songId }
        return Progress(songs.count { it.id in ids }, songs.size)
    }

    // The pieces of one song, decoded with the phone's own decoders.
    fun measure(context: Context, song: Song): SoundProfile? {
        val uri = MediaStoreScanner.songUri(song.id)
        val pieces = SoundAnalysis.pieceStarts(song.durationMs).mapNotNull { start ->
            PcmDecoder.excerpt(context, uri, SoundAnalysis.PIECE_SECONDS, song.durationMs, startMs = start)
        }
        return SoundAnalysis.analyze(pieces)
    }

    // One run: drops rows of files that are gone or changed, then measures
    // songs without a row, the ones played or liked most first, until
    // maxSongs, maxMs or stop(). Saves every few songs, so a stopped run
    // keeps what it did. Returns how many songs it measured.
    suspend fun runBatch(
        dao: MusicDao,
        songs: List<Song>,
        played: Map<Long, Int>,
        liked: Set<Long>,
        measure: (Song) -> SoundProfile?,
        maxSongs: Int,
        maxMs: Long,
        stop: () -> Boolean,
        now: () -> Long = { System.currentTimeMillis() },
        keyOf: (Song) -> String = { key(it) },
        onProgress: (done: Int, left: Int) -> Unit = { _, _ -> },
    ): Int {
        val keys = songs.associateWith { keyOf(it) }
        val have = dao.soundKeys().toHashSet()
        val wanted = keys.values.toHashSet()
        val stale = have.filter { it !in wanted }
        if (stale.isNotEmpty()) stale.chunked(500).forEach { dao.removeSound(it) }
        val todo = songs.filter { keys.getValue(it) !in have }
            .sortedWith(compareByDescending<Song> { (played[it.id] ?: 0) + (if (it.id in liked) 10 else 0) }.thenByDescending { it.dateAddedSec }.thenBy { it.id })
        val started = now()
        val batch = ArrayList<SoundFeaturesEntity>()
        var done = 0
        for (s in todo) {
            if (stop() || done >= maxSongs || now() - started > maxMs) break
            val p = try { measure(s) } catch (e: kotlinx.coroutines.CancellationException) { throw e } catch (_: Exception) { null }
            batch += entity(keys.getValue(s), s, p, now())
            done++
            if (batch.size >= 8) {
                dao.putSound(batch.toList())
                batch.clear()
            }
            onProgress(done, todo.size - done)
        }
        if (batch.isNotEmpty()) dao.putSound(batch)
        return done
    }
}
