package com.avikobeat.app.lyrics

import com.avikobeat.app.data.Song
import kotlinx.coroutines.runBlocking
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// 2.5.2 online lyrics, with real LRCLIB answers saved on 2026-12-19
// (test resources fixtures/lyrics/; long search lists cut to a few records).
class OnlineLyricsTest {
    private fun song(title: String, artist: String, sec: Int, path: String = "/sdcard/Music/x.mp3", id: Long = 1) =
        Song(id = id, title = title, artist = artist, album = "", albumId = 1, durationMs = sec * 1000L, path = path)

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("fixtures/lyrics/$name")!!.readText()
    private fun candidates(name: String) = LrclibJson.parse(fixture(name))

    private class MemoryCache : LyricsCache {
        val map = HashMap<String, LyricsCache.Record>()
        override suspend fun get(track: String) = map[track]
        override suspend fun put(track: String, r: LyricsCache.Record) { map[track] = r }
    }

    // ---- queries ----

    @Test fun titleCleanup() {
        assertEquals("Taghdir", LyricsQuery.cleanTitle("Taghdir (320)"))
        assertEquals("Behet Ghol Midam", LyricsQuery.cleanTitle("05. Behet Ghol Midam [Nex1Music]"))
        assertEquals("Song", LyricsQuery.cleanTitle("Song feat. Someone"))
        assertEquals("Song", LyricsQuery.cleanTitle("Song (Official Audio) @channel www.site.com"))
        assertEquals("7 Rings", LyricsQuery.cleanTitle("7 Rings"))
    }

    @Test fun persianCleanup() {
        assertEquals("دلم تنگه", LyricsQuery.cleanTitle("آهنگ دلم تنگه"))
        assertEquals("کیمیا", LyricsQuery.persian("كيميا"))
        assertEquals("محسن یگانه", LyricsQuery.cleanArtist("محسن يگانه ft. کسی"))
        assertEquals("ساسی", LyricsQuery.cleanArtist("ساسی و تتلو"))
        assertEquals("", LyricsQuery.cleanArtist("<unknown>"))
    }

    @Test fun variantsUseTheFileNameWhenTagsAreMissing() {
        val s = song("Shadmehr Aghili - Taghdir (320)", "<unknown>", 177, "/sdcard/Music/Shadmehr Aghili - Taghdir (320).mp3")
        assertTrue(LyricsQuery.variants(s).toString(), LyricsQuery.variants(s).contains(LyricsQuery.Query("Shadmehr Aghili", "Taghdir")))
    }

    @Test fun persianTagsAlsoAskWithTheFinglishFileName() {
        val s = song("دوست دارم", "محسن یگانه", 198, "/sdcard/Music/Mohsen Yeganeh - Dooset Daram.mp3")
        val v = LyricsQuery.variants(s)
        assertEquals(LyricsQuery.Query("محسن یگانه", "دوست دارم"), v[0])
        assertTrue(v.toString(), LyricsQuery.Query("Mohsen Yeganeh", "Dooset Daram") in v)
    }

    // ---- choosing ----

    @Test fun syncedOverPlain() {
        // The plain-only record has the exact length (336 s); a timed one is 2.8 s off and still wins.
        val p = LyricsPick.best(song("Halam Avaz Mishe", "Shadmehr Aghili", 336), candidates("lrclib_search_shadmehr_halam.json"))!!
        assertEquals(LyricsPick.LINES, p.level)
        assertTrue(p.lyrics is Lyrics.Synced)
    }

    @Test fun plainOnlyWhenNoTimedCopyMatches() {
        val plainOnly = candidates("lrclib_search_shadmehr_halam.json").filter { it.synced == null }
        val p = LyricsPick.best(song("Halam Avaz Mishe", "Shadmehr Aghili", 336), plainOnly)!!
        assertEquals(LyricsPick.PLAIN, p.level)
        assertTrue(p.lyrics is Lyrics.Plain)
    }

    @Test fun wordSyncedOverLineSynced() {
        val o = JSONObject(fixture("lrclib_get_adele_hello.json"))
        val words = LrclibJson.record(o)
        val lineOnly = LrclibJson.record(JSONObject(o.toString()).apply { remove("lyricsfile"); put("hasWordSync", false); put("duration", 295.0) })
        val s = song("Hello", "Adele", 295)
        val p = LyricsPick.best(s, listOf(lineOnly, words))!!
        assertEquals(LyricsPick.WORDS, p.level)
        val l = p.lyrics as Lyrics.Synced
        val first = l.lines.first { it.words.isNotEmpty() }
        assertEquals("Hello, it's me", first.text)
        assertEquals(6047L, first.timeMs)
        assertEquals(listOf(6047L, 8899L, 9244L), first.words.map { it.startMs })
        // Without the word file the same record is line-timed.
        assertEquals(LyricsPick.LINES, LyricsPick.best(s, listOf(lineOnly))!!.level)
    }

    @Test fun wrongArtistRejected() {
        assertNull(LyricsPick.best(song("Hello", "Lionel Richie", 296), candidates("lrclib_search_adele_hello.json")))
        assertNull(LyricsPick.best(song("Hello", "Lionel Richie", 296), LrclibJson.parse(fixture("lrclib_get_adele_hello.json"))))
    }

    @Test fun durationMoreThanThreeSecondsOffRejected() {
        val list = candidates("lrclib_search_adele_hello.json")
        assertNull("296 s against 300 s", LyricsPick.best(song("Hello", "Adele", 300), list))
        assertNotNull("296 s against 298 s", LyricsPick.best(song("Hello", "Adele", 298), list))
        // An unknown length on our side does not reject.
        assertNotNull(LyricsPick.best(song("Hello", "Adele", 0), list))
    }

    @Test fun persianLetterVariantsMatchTheFinglishRecord() {
        // Tags with Arabic yeh/kaf and a half-space; LRCLIB has the song in Finglish.
        val list = candidates("lrclib_get_shadmehr_taghdir.json")
        for ((artist, title) in listOf("شادمهر عقیلی" to "تقدیر", "شادمهر عقيلي" to "تقدير", "Shadmehr Aghili" to "TAGHDIR")) {
            val p = LyricsPick.best(song(title, artist, 177), list)
            assertNotNull("$artist / $title", p)
            assertTrue((p!!.lyrics as Lyrics.Synced).lines.first().text.startsWith("باید تو رو پیدا کنم"))
        }
        assertNull(LyricsPick.best(song("تقدیر", "محسن یگانه", 177), list))
    }

    @Test fun persianTagsMatchThroughTheFileName() {
        val s = song("دوست دارم", "محسن يگانه", 198, "/sdcard/Music/Mohsen Yeganeh - Dooset Daram.mp3")
        val p = LyricsPick.best(s, candidates("lrclib_search_yeganeh_dooset.json"))
        assertNotNull(p)
    }

    @Test fun remixAndInstrumentalAreNotTheOriginal() {
        val list = candidates("lrclib_search_yeganeh_bavar.json")
        assertNull(LyricsPick.best(song("Bavar Konam (Puzzle Band Remix)", "Mohsen Yeganeh", 245), list))
        assertEquals(LyricsPick.LINES, LyricsPick.best(song("Bavar Konam", "Mohsen Yeganeh", 231), list)!!.level)
    }

    @Test fun creditLinesDropped() {
        val real = LrclibJson.record(JSONObject(fixture("lrclib_get_shadmehr_taghdir.json"))).synced!!
        val withCredits = "[00:00.50]Shadmehr Aghili - Taghdir\n[00:01.20]شادمهر عقیلی\n" + real
        val c = LyricsCandidate("Shadmehr Aghili", "Taghdir", 177.0, false, withCredits, null, null)
        val l = LyricsPick.best(song("تقدیر", "شادمهر عقیلی", 177), listOf(c))!!.lyrics as Lyrics.Synced
        assertEquals("باید تو رو پیدا کنم", l.lines.first().text)
        // A lyric line that only shares a word with the title stays.
        assertFalse(Credits.isCredit("باید تو رو پیدا کنم", listOf("شادمهر عقیلی", "تقدیر")))
    }

    @Test fun wordTimesSurviveTheCache() {
        val l = WordFile.parse(JSONObject(fixture("lrclib_get_adele_hello.json")).getString("lyricsfile"))!!
        val back = LrcParser.parse(LrcWriter.write(l)) as Lyrics.Synced
        assertEquals(l.lines.size, back.lines.size)
        assertEquals(l.lines[1].text, back.lines[1].text)
        assertEquals(l.lines[1].words.map { it.startMs }, back.lines[1].words.map { it.startMs })
    }

    @Test fun yamlScalars() {
        assertEquals("it's \"me\"", WordFile.scalar("\"it's \\\"me\\\"\""))
        assertEquals("don't", WordFile.scalar("'don''t'"))
        assertEquals("every", WordFile.scalar("every"))
        assertEquals("é", WordFile.scalar("\"\\u00e9\""))
    }

    // ---- looking up ----

    private fun answering(vararg routes: Pair<String, String>): (String) -> Pair<Int, ByteArray?> = { url ->
        val hit = routes.firstOrNull { url.contains(it.first) }
        if (hit == null) 404 to null else 200 to fixture(hit.second).toByteArray()
    }

    @Test fun lookupFindsKeepsAndDoesNotAskAgain() = runBlocking {
        var calls = 0
        val http = answering("/get?" to "lrclib_get_adele_hello.json", "/search?" to "lrclib_search_adele_hello.json")
        val o = OnlineLyrics(MemoryCache()) { u -> calls++; http(u) }
        val s = song("Hello", "Adele", 295)
        val a = o.lookup(s)!!
        assertTrue(a.lyrics is Lyrics.Synced)
        assertTrue((a.lyrics as Lyrics.Synced).lines.any { it.words.isNotEmpty() })
        val before = calls
        assertTrue(o.lookup(s)!!.lyrics is Lyrics.Synced)
        assertEquals("kept: no second request", before, calls)
    }

    @Test fun missIsKeptFor14Days() = runBlocking {
        var calls = 0
        val cache = MemoryCache()
        val o = OnlineLyrics(cache) { calls++; 404 to null }
        val s = song("Nothing", "Nobody", 200)
        val t0 = 1_000_000_000L
        assertNull(o.lookup(s, t0)!!.lyrics)
        val after = calls
        assertNull(o.lookup(s, t0 + 13 * 86_400_000L)!!.lyrics)
        assertEquals(after, calls)
        o.lookup(s, t0 + 15 * 86_400_000L)
        assertTrue("asked again after 14 days", calls > after)
    }

    @Test fun networkFailureIsNotKept() = runBlocking {
        val cache = MemoryCache()
        val o = OnlineLyrics(cache) { throw java.io.IOException("offline") }
        assertNull(o.lookup(song("T", "A", 200)))
        assertTrue(cache.map.isEmpty())
    }

    @Test fun wrongSongAnswerIsAMiss() = runBlocking {
        val o = OnlineLyrics(MemoryCache(), answering("/get?" to "lrclib_get_adele_hello.json", "/search?" to "lrclib_search_adele_hello.json"))
        assertNull(o.lookup(song("Hello", "Lionel Richie", 296))!!.lyrics)
    }

    @Test fun choiceTimedBeforePlain() {
        val plainPhone = Lyrics.Plain("phone plain")
        val timedWeb = LrcParser.parse("[00:01.00]web timed")
        assertTrue(LyricsChoice.pick(listOf(plainPhone), timedWeb, null) is Lyrics.Synced)
        assertEquals(plainPhone, LyricsChoice.pick(listOf(plainPhone), null, Lyrics.Plain("web plain")))
        assertEquals(Lyrics.Plain("web plain"), LyricsChoice.pick(emptyList(), null, Lyrics.Plain("web plain")))
        val timedPhone = LrcParser.parse("[00:01.00]phone timed")
        assertEquals(timedPhone, LyricsChoice.pick(listOf(plainPhone, timedPhone!!), timedWeb, null))
        // JSONArray kept imported for the search format.
        assertEquals(0, JSONArray("[]").length())
    }
}
