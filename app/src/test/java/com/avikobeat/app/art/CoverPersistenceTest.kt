package com.avikobeat.app.art

import androidx.room.Room
import com.avikobeat.app.db.NavaDatabase
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import java.io.File
import java.util.concurrent.atomic.AtomicInteger

// 1.5.3: covers are kept for good. A cover downloaded once (catalog, or found
// online for a phone song) is served from the app's files after a restart
// with no network at all; lookups and "no exact match" answers are kept in
// the database; only a new cover url downloads again; trimming never
// removes the covers of liked or recently played songs.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoverPersistenceTest {
    private val context get() = RuntimeEnvironment.getApplication()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val jsd = "https://cdn.jsdelivr.net/gh/DevolopHaDi/aviko-beat@0123abc/catalog/media/a.jpg"
    private val raw = "https://raw.githubusercontent.com/DevolopHaDi/aviko-beat/0123abc/catalog/media/a.jpg"
    private val newCover = "https://cdn.jsdelivr.net/gh/DevolopHaDi/aviko-beat@4567def/catalog/media/a.jpg"
    private val picture = byteArrayOf(7, 7, 7, 7)

    private fun filesDir(name: String) = File(context.filesDir, "test-covers-$name-" + System.nanoTime()).apply { mkdirs() }

    private fun openDb(name: String) = Room.databaseBuilder(context, NavaDatabase::class.java, name)
        .addMigrations(*NavaDatabase.MIGRATIONS).allowMainThreadQueries().build()

    private val offline: suspend (List<String>) -> ByteArray? = { error("no network after the restart") }

    @Test fun catalogCoverServedAfterRestartWithoutNetwork() = runBlocking {
        val dir = filesDir("catalog")
        val calls = AtomicInteger()
        val first = CatalogCovers(dir, { calls.incrementAndGet(); picture })
        val f = first.get(CatalogCovers.songKey("song-1", jsd)!!, listOf(jsd), scope)
        assertNotNull(f)
        assertEquals(1, calls.get())
        assertTrue(f!!.path.startsWith(context.filesDir.path))

        // Restart: a new instance on the same folder, and the network gone.
        val again = CatalogCovers(dir, offline)
        val k = CatalogCovers.songKey("song-1", raw)!!
        assertNotNull(again.cached(k))
        val served = again.get(k, listOf(raw), scope)
        assertArrayEquals(picture, served!!.readBytes())
    }

    @Test fun onlyANewCoverUrlDownloadsAgain() = runBlocking {
        val dir = filesDir("change")
        val calls = AtomicInteger()
        val covers = CatalogCovers(dir, { calls.incrementAndGet(); if (calls.get() == 1) picture else byteArrayOf(9, 9) })
        val old = covers.get(CatalogCovers.songKey("song-1", jsd)!!, listOf(jsd), scope)!!
        // Same url from another mirror: no download.
        covers.get(CatalogCovers.songKey("song-1", raw)!!, listOf(raw), scope)
        assertEquals(1, calls.get())
        // The owner changed the cover: a new url, downloaded once, the old file goes.
        val k2 = CatalogCovers.songKey("song-1", newCover)!!
        val fresh = covers.get(k2, listOf(newCover), scope)!!
        assertEquals(2, calls.get())
        assertArrayEquals(byteArrayOf(9, 9), fresh.readBytes())
        assertFalse(old.exists())
    }

    @Test fun coverSavedBy152IsAdoptedWithoutDownload() = runBlocking {
        val dir = filesDir("legacy")
        val k = CatalogCovers.songKey("song-1", jsd)!!
        File(dir, k.legacyName + ".img").writeBytes(picture)
        val covers = CatalogCovers(dir, offline)
        val f = covers.get(k, listOf(jsd), scope)
        assertArrayEquals(picture, f!!.readBytes())
        assertFalse(File(dir, k.legacyName + ".img").exists())
    }

    @Test fun phoneSongLookupKeptInDatabaseAcrossRestart() = runBlocking {
        val name = "covers-${System.nanoTime()}.db"
        val dir = filesDir("phone")
        val url = "https://example.com/c/kish.jpg"
        var finds = 0
        val db1 = openDb(name)
        val store1 = CoverStore(dir, CoverStore.RoomRecords(db1.dao(), CoverStore.FileRecords(dir), onMainThread = { false }))
        val r = store1.resolve("id:42", 1_000, 0, { finds++; CoverStore.Found(listOf(url), true) }, { picture })
        assertNotNull(r.file)
        assertEquals("url:$url", db1.dao().coverLookup("id:42"))
        db1.close()

        // Restart, no network: served from disk, nothing looked up.
        val db2 = openDb(name)
        val store2 = CoverStore(dir, CoverStore.RoomRecords(db2.dao(), CoverStore.FileRecords(dir), onMainThread = { false }))
        val again = store2.resolve("id:42", 5_000, 0, { error("no network") }, { error("no network") })
        assertArrayEquals(picture, again.file!!.readBytes())
        assertEquals(1, finds)
        db2.close()
    }

    @Test fun noExactMatchIsRememberedAcrossRestartUntilItsTime() = runBlocking {
        val name = "covers-miss-${System.nanoTime()}.db"
        val dir = filesDir("miss")
        var asked = 0
        val none: suspend () -> CoverStore.Found = { asked++; CoverStore.Found(emptyList(), true) }
        val db1 = openDb(name)
        CoverStore(dir, CoverStore.RoomRecords(db1.dao(), CoverStore.FileRecords(dir), onMainThread = { false }))
            .resolve("id:9", 1_000, 0, none, { picture })
        db1.close()
        val db2 = openDb(name)
        val store = CoverStore(dir, CoverStore.RoomRecords(db2.dao(), CoverStore.FileRecords(dir), onMainThread = { false }))
        assertNull(store.resolve("id:9", 1_000 + 3600_000L, 0, none, { picture }).file)
        assertEquals(1, asked)
        // After the wait (6 hours for a first "no exact match"): asked again.
        store.resolve("id:9", 1_000 + 7 * 3600_000L, 0, none, { picture })
        assertEquals(2, asked)
        db2.close()
    }

    @Test fun recordFromAnOlderFileMovesIntoTheDatabase() = runBlocking {
        val dir = filesDir("move")
        val url = "https://example.com/c/old.jpg"
        // 1.5.2 wrote the record to a file and the picture to img/.
        val old = CoverStore(dir)
        old.saveImage(url, { picture }, { it })
        old.remember("id:5", url)
        val db = openDb("covers-move-${System.nanoTime()}.db")
        val store = CoverStore(dir, CoverStore.RoomRecords(db.dao(), CoverStore.FileRecords(dir), onMainThread = { false }))
        assertNotNull(store.cached("id:5"))
        assertEquals("url:$url", db.dao().coverLookup("id:5"))
        assertNull(CoverStore.FileRecords(dir).get("id:5"))
        db.close()
    }

    @Test fun mainThreadNeverOpensTheDatabase() {
        val db = openDb("covers-main-${System.nanoTime()}.db")
        db.dao().putCoverLookup(com.avikobeat.app.db.CoverLookupEntity("id:1", "url:x", 1))
        val recs = CoverStore.RoomRecords(db.dao(), CoverStore.FileRecords(filesDir("main")), onMainThread = { true })
        assertNull(recs.get("id:1"))
        recs.put("id:2", "url:y")
        assertEquals("url:y", recs.get("id:2"))
        db.close()
    }

    @Test fun trimNeverRemovesLikedOrRecentCovers() {
        val dir = filesDir("trim")
        val covers = CatalogCovers(dir, { null })
        val keys = (1..4).map { CatalogCovers.songKey("s$it", jsd)!! }
        keys.forEachIndexed { i, k ->
            covers.file(k).writeBytes(ByteArray(1000))
            covers.file(k).setLastModified(1_000_000L + i * 10_000L)
        }
        // s1 is the oldest but liked.
        covers.trimTo(2500, listOf(CatalogCovers.songOwner("s1")))
        assertNotNull(covers.cached(keys[0], 0))
        assertNull(covers.cached(keys[1], 0))
        assertNotNull(covers.cached(keys[3], 0))

        val phone = CoverStore(filesDir("trim-phone"))
        listOf("a", "b", "c").forEachIndexed { i, n ->
            val u = "https://example.com/$n.jpg"
            val f = phone.saveImage(u, { ByteArray(1000) }, { it })
            f.setLastModified(1_000_000L + i * 10_000L)
            phone.remember("id:$i", u)
        }
        phone.trimTo(1500, listOf("id:0"))
        assertNotNull(phone.cached("id:0", 0))
        assertNull(phone.cached("id:1", 0))
    }

    @Test fun cacheCapIs150ForUntouchedInstalls() {
        assertEquals(150, com.avikobeat.app.AppSettings().coverCacheMb)
        assertEquals(150, com.avikobeat.app.coverCacheMb(200, userPicked = false))
        assertEquals(200, com.avikobeat.app.coverCacheMb(200, userPicked = true))
        assertEquals(500, com.avikobeat.app.coverCacheMb(500, userPicked = false))
    }
}
