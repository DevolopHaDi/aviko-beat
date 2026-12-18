package com.avikobeat.app.sound

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import com.avikobeat.app.data.Song
import com.avikobeat.app.db.NavaDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

// The measured sound in Room (1.5.8): the 4 -> 5 migration keeps what was
// saved, a run measures only new or changed files (by fingerprint), drops
// rows of files that are gone, keeps what it did when stopped, and a file
// that can not be decoded is remembered (not tried again every run).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class SoundStoreTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun open(name: String) = Room.databaseBuilder(context, NavaDatabase::class.java, name)
        .addMigrations(*NavaDatabase.MIGRATIONS).allowMainThreadQueries().build()

    private fun song(id: Long, size: Long = 1000) = Song(id, "t$id", "a$id", "x", 1, durationMs = 200_000, path = "/m/$id.mp3", sizeBytes = size, dateAddedSec = 100)

    private val p = SoundProfile(120f, 0.5f, -12f, 10f, 1800f, 0.4f, 3f, 0.2f, 0)

    private fun key(s: Song) = SoundStore.key(s, mtime = 5)

    @Test fun updateFromVersion4KeepsLikesAndAddsTheSoundTable() = runBlocking {
        val name = "sound-migrate.db"
        val f = context.getDatabasePath(name)
        f.parentFile?.mkdirs(); f.delete()
        // A version-4 database as 1.5.7 left it: made by Room without the new table.
        val old = Room.databaseBuilder(context, NavaDatabase::class.java, name).addMigrations(*NavaDatabase.MIGRATIONS).allowMainThreadQueries().build()
        old.dao().putSound(listOf(SoundStore.entity("k", song(1), p, 1)))
        old.close()
        val raw = SQLiteDatabase.openDatabase(f.path, null, SQLiteDatabase.OPEN_READWRITE)
        raw.execSQL("DROP TABLE sound_features")
        raw.execSQL("INSERT INTO favorites VALUES (77, 1000)")
        raw.version = 4
        raw.close()
        val db = open(name)
        assertEquals(listOf(77L), db.dao().favoriteIds().first())
        assertEquals(emptyList<String>(), db.dao().soundKeys())
        db.dao().putSound(listOf(SoundStore.entity("k2", song(2), p, 1)))
        assertEquals(listOf("k2"), db.dao().soundKeys())
        db.close()
    }

    @Test fun incrementalByFingerprint() = runBlocking {
        val db = open("sound-batch.db")
        val dao = db.dao()
        dao.clearSound()
        val songs = (1L..10L).map { song(it) }
        val measured = ArrayList<Long>()
        val m: (Song) -> SoundProfile? = { measured += it.id; if (it.id == 3L) null else p }
        val n = SoundStore.runBatch(dao, songs, emptyMap(), emptySet(), m, 100, 60_000, { false }, keyOf = ::key)
        assertEquals(10, n)
        val rows = dao.soundFeatures().first()
        assertEquals(10, rows.size)
        assertFalse("the undecodable file is remembered", rows.first { it.songId == 3L }.ok)
        assertEquals(9, SoundStore.profiles(rows).size)

        // Nothing new: nothing measured again (not even the undecodable one).
        measured.clear()
        assertEquals(0, SoundStore.runBatch(dao, songs, emptyMap(), emptySet(), m, 100, 60_000, { false }, keyOf = ::key))
        assertTrue(measured.isEmpty())

        // Song 4 changed (new size), song 10 is gone, song 11 is new.
        val next = songs.filter { it.id != 10L }.map { if (it.id == 4L) song(4, 2000) else it } + song(11)
        assertEquals(2, SoundStore.runBatch(dao, next, emptyMap(), emptySet(), m, 100, 60_000, { false }, keyOf = ::key))
        assertEquals(setOf(4L, 11L), measured.toSet())
        val ids = dao.soundFeatures().first().map { it.songId }
        assertEquals(10, ids.size)
        assertFalse(10L in ids)
        assertTrue(SoundStore.progress(next, dao.soundFeatures().first()).complete)
        db.close()
    }

    @Test fun stoppedRunKeepsWhatItDidAndLovedSongsGoFirst() = runBlocking {
        val db = open("sound-stop.db")
        val dao = db.dao()
        dao.clearSound()
        val songs = (1L..30L).map { song(it) }
        val order = ArrayList<Long>()
        var calls = 0
        val done = SoundStore.runBatch(dao, songs, mapOf(20L to 9), setOf(25L), { order += it.id; calls++; p }, 100, 60_000, { calls >= 5 }, keyOf = ::key)
        assertEquals(5, done)
        assertEquals("liked and played first", listOf(25L, 20L), order.take(2))
        assertEquals(5, dao.soundKeys().size)
        assertEquals(SoundStore.Progress(5, 30), SoundStore.progress(songs, dao.soundFeatures().first()))
        // A song budget too.
        assertEquals(3, SoundStore.runBatch(dao, songs, emptyMap(), emptySet(), { p }, 3, 60_000, { false }, keyOf = ::key))
        db.close()
    }

    @Test fun keyChangesWithTheFile() {
        val s = song(1)
        assertEquals(SoundStore.key(s, 5), SoundStore.key(s, 5))
        assertTrue(SoundStore.key(s, 5) != SoundStore.key(s, 6))
        assertTrue(SoundStore.key(s, 5) != SoundStore.key(s.copy(sizeBytes = 9), 5))
        assertTrue(SoundStore.key(s, 5).startsWith("v${SoundStore.VERSION}|"))
    }
}
