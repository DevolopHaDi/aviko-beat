package com.avikobeat.app.db

import android.database.sqlite.SQLiteDatabase
import androidx.room.Room
import org.robolectric.RuntimeEnvironment
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// 1.5.2: catalog songs can be liked and given lyrics. An app updated from
// 1.5.1 (database version 2) keeps what it had, and what is saved now is
// still there after the app is closed and opened again.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class LikesAndLyricsDbTest {
    private val context get() = RuntimeEnvironment.getApplication()

    private fun open(name: String) = Room.databaseBuilder(context, NavaDatabase::class.java, name)
        .addMigrations(*NavaDatabase.MIGRATIONS).allowMainThreadQueries().build()

    // The 1.5.1 tables, as Room made them.
    private fun makeVersion2(name: String) {
        val f = context.getDatabasePath(name)
        f.parentFile?.mkdirs()
        f.delete()
        val db = SQLiteDatabase.openOrCreateDatabase(f, null)
        db.execSQL("CREATE TABLE IF NOT EXISTS `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, `name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `updatedAt` INTEGER NOT NULL)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `playlist_songs` (`playlistId` INTEGER NOT NULL, `position` INTEGER NOT NULL, `songId` INTEGER NOT NULL, PRIMARY KEY(`playlistId`, `position`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlistId` ON `playlist_songs` (`playlistId`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `favorites` (`songId` INTEGER NOT NULL, `addedAt` INTEGER NOT NULL, PRIMARY KEY(`songId`))")
        db.execSQL("CREATE TABLE IF NOT EXISTS `play_stats` (`songId` INTEGER NOT NULL, `playCount` INTEGER NOT NULL, `lastPlayed` INTEGER NOT NULL, PRIMARY KEY(`songId`))")
        db.execSQL("CREATE INDEX IF NOT EXISTS `index_play_stats_lastPlayed` ON `play_stats` (`lastPlayed`)")
        db.execSQL("CREATE TABLE IF NOT EXISTS `lyrics` (`songId` INTEGER NOT NULL, `text` TEXT NOT NULL, PRIMARY KEY(`songId`))")
        db.execSQL("INSERT INTO favorites VALUES (77, 1000)")
        db.execSQL("INSERT INTO lyrics VALUES (77, '[00:01.00]hi')")
        db.version = 2
        db.close()
    }

    @Test fun updateFrom151KeepsLikesAndAddsCatalogOnes() = runBlocking {
        val name = "migrate-test.db"
        makeVersion2(name)
        val db = open(name)
        val dao = db.dao()
        assertEquals(listOf(77L), dao.favoriteIds().first())
        assertEquals("[00:01.00]hi", dao.lyrics(77))
        dao.addCatalogLike(CatalogLikeEntity("morteza-baz-mano-kashti", 2000, "Baz Mano Kashti", "Morteza", "Gol Agha", "https://h/c.jpg", "https://h/a.m4a", 291))
        dao.putCatalogLyrics(CatalogLyricsEntity("morteza-baz-mano-kashti", "باز منو کشتی", 3000))
        db.close()

        // Closed and opened again (an app restart).
        val again = open(name)
        val d2 = again.dao()
        assertEquals(listOf("morteza-baz-mano-kashti"), d2.catalogLikes().first().map { it.catalogId })
        assertEquals("باز منو کشتی", d2.catalogLyrics("morteza-baz-mano-kashti"))
        assertEquals(listOf(77L), d2.favoriteIds().first())
        d2.removeCatalogLike("morteza-baz-mano-kashti")
        d2.removeCatalogLyrics("morteza-baz-mano-kashti")
        assertEquals(emptyList<String>(), d2.catalogLikeIdsNow())
        assertNull(d2.catalogLyrics("morteza-baz-mano-kashti"))
        again.close()
    }

    // 2.5.2: database 5 -> 6 adds lyrics_lookups; an update from an old
    // database goes through every migration (Room checks each table) and
    // keeps what was saved; a found answer and a miss survive a restart.
    @Test fun updateAddsLyricsLookupsAndKeepsEverything() = runBlocking {
        val name = "migrate-lyrics-test.db"
        makeVersion2(name)
        val db = open(name)
        val dao = db.dao()
        assertEquals(listOf(77L), dao.favoriteIds().first())
        assertEquals("[00:01.00]hi", dao.lyrics(77))
        dao.putLyricsLookup(LyricsLookupEntity("lrc:abc", "[00:06.047]<00:06.047>Hello, <00:08.899>it's", true, 5000))
        dao.putLyricsLookup(LyricsLookupEntity("lrc:miss", null, false, 6000))
        db.close()
        val again = open(name)
        val d2 = again.dao()
        assertEquals("[00:06.047]<00:06.047>Hello, <00:08.899>it's", d2.lyricsLookup("lrc:abc")?.text)
        assertEquals(false, d2.lyricsLookup("lrc:miss")?.found)
        assertNull(d2.lyricsLookup("lrc:none"))
        // The user's own lyrics are untouched by the lookups.
        assertEquals("[00:01.00]hi", d2.lyrics(77))
        assertEquals(8, again.openHelper.readableDatabase.version)
        again.close()
    }

    // 2.5.3: database 6 -> 7 drops the "nothing found" lookups of earlier
    // versions once (so songs with download-site tags are asked again) and
    // keeps found lyrics, found covers and the user's own lyrics.
    @Test fun updateTo253ForgetsOldMissesOnly() = runBlocking {
        val name = "migrate-misses-test.db"
        context.getDatabasePath(name).delete()
        val db = open(name)
        val dao = db.dao()
        dao.putLyricsLookup(LyricsLookupEntity("lrc:found", "[00:01.000]hi", true, 1))
        dao.putLyricsLookup(LyricsLookupEntity("lrc:miss", null, false, 2))
        dao.putCoverLookup(CoverLookupEntity("id:1", "url:https://x/y.jpg", 3))
        dao.putCoverLookup(CoverLookupEntity("id:2", "miss:1,1000,1", 4))
        db.openHelper.writableDatabase.execSQL("INSERT OR REPLACE INTO lyrics VALUES (77, '[00:01.00]mine')")
        // As a 2.5.2 database (version 6).
        db.openHelper.writableDatabase.version = 6
        db.close()
        val again = open(name)
        val d2 = again.dao()
        assertEquals(8, again.openHelper.readableDatabase.version)
        // 6 -> 7 drops the misses; 7 -> 8 (2.5.4) every kept online lyrics answer.
        assertNull(d2.lyricsLookup("lrc:found"))
        assertNull(d2.lyricsLookup("lrc:miss"))
        assertEquals("url:https://x/y.jpg", d2.coverLookup("id:1"))
        assertNull(d2.coverLookup("id:2"))
        assertEquals("[00:01.00]mine", d2.lyrics(77))
        // Opened again: nothing more is dropped.
        d2.putLyricsLookup(LyricsLookupEntity("lrc:miss2", null, false, 5))
        again.close()
        val third = open(name)
        assertEquals(false, third.dao().lyricsLookup("lrc:miss2")?.found)
        third.close()
    }

    // 2.5.4: database 7 -> 8 drops every online lyrics answer kept by 2.5.3
    // (found or not: some were another song's) and the cover misses, once.
    // Found covers and the lyrics the user wrote stay.
    @Test fun updateTo254ForgetsOnlineLyricsOnce() = runBlocking {
        val name = "migrate-254-test.db"
        context.getDatabasePath(name).delete()
        val db = open(name)
        val dao = db.dao()
        dao.putLyricsLookup(LyricsLookupEntity("lrc:wrong", "Yo Poppinz", true, 1))
        dao.putLyricsLookup(LyricsLookupEntity("lrc:miss", null, false, 2))
        dao.putCoverLookup(CoverLookupEntity("id:1", "url:https://x/y.jpg", 3))
        dao.putCoverLookup(CoverLookupEntity("id:2", "miss:1,1000,1", 4))
        db.openHelper.writableDatabase.execSQL("INSERT OR REPLACE INTO lyrics VALUES (78, '[00:01.00]mine')")
        // As a 2.5.3 database (version 7).
        db.openHelper.writableDatabase.version = 7
        db.close()
        val again = open(name)
        val d2 = again.dao()
        assertEquals(8, again.openHelper.readableDatabase.version)
        assertNull(d2.lyricsLookup("lrc:wrong"))
        assertNull(d2.lyricsLookup("lrc:miss"))
        assertEquals("url:https://x/y.jpg", d2.coverLookup("id:1"))
        assertNull(d2.coverLookup("id:2"))
        assertEquals("[00:01.00]mine", d2.lyrics(78))
        // Opened again: answers found by 2.5.4 stay.
        d2.putLyricsLookup(LyricsLookupEntity("lrc:new", "[00:01.000]x", true, 5))
        again.close()
        val third = open(name)
        assertEquals("[00:01.000]x", third.dao().lyricsLookup("lrc:new")?.text)
        third.close()
    }
}
