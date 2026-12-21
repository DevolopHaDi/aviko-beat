package com.avikobeat.app.lyrics

import com.avikobeat.app.art.CoverSearchJson
import com.avikobeat.app.data.CoverMatch
import com.avikobeat.app.data.Song
import com.avikobeat.app.data.SongTags
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.net.URLDecoder

// 2.5.4: the owner's second set of real phone songs (title | artist exactly
// as the phone shows them), with real LRCLIB /api/search?q= and Deezer search
// answers saved on 22 Dec 2026 (fixtures/lyrics/lrclib_q_*.json,
// fixtures/deezer_*.json). Lengths are the sources' lengths for these songs.
// Live check on 22 Dec 2026: 1 cover (Deezer XWHISKY), no lyrics; 2 synced
// lyrics (LRCLIB "Dastan (Lekead Version)"), no cover (Deezer has only the
// released "Dastan"); 3 nothing online, and never another song's lyrics;
// 4 plain lyrics (LRCLIB), no cover; 5 cover (Deezer / iTunes), no lyrics;
// 6 synced lyrics of the acoustic version, no cover (only the original and the
// Trap Version are on Deezer / iTunes).
class RealTags254Test {
    private class Real(val title: String, val artist: String, val sec: Int)

    private val melatonin = Real("Melatonin", "XWHISKY & Pidar", 246)
    private val dastan = Real("Dastan (Canceled Version) LEAKED", "Hiphopologist Ft Poori", 314)
    private val badeTo = Real("Benji Ft Koorosh - \"Bade To\" OFFICIAL AUDIO | بنجی فیت کوروش - بعد تو", "Radio Javan", 237)
    private val laleh = Real("TM BAX-LALEH (OFFICIAL VIDEO) www.tmbax.dk", "TM BAX", 247)
    private val zendehBad = Real("Hassan Shamaeezadeh Zendeh Bad Eshgh | حسن شماعی زاده زنده باد عشق", "Hassan Shamaizadeh Official Channel", 321)
    private val zendegi = Real("Zendegi Hamine | Arta & Koorosh & Arman Miladi ( Acoustic)", "debabaaa@", 204)

    private fun song(r: Real, id: Long = 1) =
        Song(id = id, title = r.title, artist = r.artist, album = "", albumId = 1, durationMs = r.sec * 1000L, path = "/storage/emulated/0/Music/track$id.mp3")

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()
    private fun lrclib(name: String) = LrclibJson.parse(fixture("lyrics/$name"))

    private class MemoryCache : LyricsCache {
        val map = HashMap<String, LyricsCache.Record>()
        override suspend fun get(track: String) = map[track]
        override suspend fun put(track: String, r: LyricsCache.Record) { map[track] = r }
    }

    // ---- the cleaned queries ----

    @Test fun melatoninAsksWithBothArtists() {
        val t = SongTags.clean(melatonin.title, melatonin.artist)
        assertEquals(listOf("Melatonin"), t.titles)
        assertEquals(listOf("XWHISKY", "Pidar"), t.artists)
        assertEquals(listOf(SongTags.Query("XWHISKY", "Melatonin"), SongTags.Query("Pidar", "Melatonin")), t.queries)
    }

    @Test fun dastanKeepsItsVersionAndDropsLeaked() {
        val t = SongTags.clean(dastan.title, dastan.artist)
        assertEquals(listOf("Dastan (Canceled Version)"), t.titles)
        assertEquals(listOf("Hiphopologist", "Poori"), t.artists)
        assertEquals(SongTags.Query("Hiphopologist", "Dastan (Canceled Version)"), t.queries.first())
    }

    @Test fun radioJavanIsNoArtistAndBothSidesOfTheBarAreAsked() {
        assertTrue(SongTags.isChannel("Radio Javan"))
        val t = SongTags.clean(badeTo.title, badeTo.artist)
        assertEquals(listOf("Bade To", "بعد تو"), t.titles)
        assertEquals(listOf("Benji", "Koorosh", "بنجی", "کوروش"), t.artists)
        assertEquals(
            listOf(SongTags.Query("Benji", "Bade To"), SongTags.Query("Koorosh", "Bade To"), SongTags.Query("بنجی", "بعد تو")),
            t.queries,
        )
        // The 2.5.3 bug: "Benji" (the title cut at "Ft") was one of the titles.
        assertFalse(t.titles.toString(), t.titles.any { it.equals("Benji", ignoreCase = true) })
        assertFalse(t.artistTagDoubtful)
    }

    @Test fun gluedArtistAndSiteAreDropped() {
        val t = SongTags.clean(laleh.title, laleh.artist)
        assertEquals(listOf("LALEH"), t.titles)
        assertEquals(listOf(SongTags.Query("TM BAX", "LALEH")), t.queries)
        // Their side the same way: LRCLIB lists it under its YouTube title.
        assertEquals("LALEH", SongTags.theirTitle("TM BAX-LALEH (OFFICIAL VIDEO) www.tmbax.dk", "TM BAX"))
    }

    @Test fun officialChannelNamesTheArtistInTheTitle() {
        assertTrue(SongTags.isChannel("Hassan Shamaizadeh Official Channel"))
        assertEquals("Hassan Shamaizadeh", SongTags.channelStem("Hassan Shamaizadeh Official Channel"))
        val t = SongTags.clean(zendehBad.title, zendehBad.artist)
        assertEquals(listOf("Zendeh Bad Eshgh", "زنده باد عشق"), t.titles)
        assertEquals(listOf("Hassan Shamaeezadeh", "Hassan Shamaizadeh", "حسن شماعی زاده"), t.artists)
        assertEquals(SongTags.Query("Hassan Shamaeezadeh", "Zendeh Bad Eshgh"), t.queries.first())
        assertTrue(t.queries.toString(), SongTags.Query("حسن شماعی زاده", "زنده باد عشق") in t.queries)
        // Finglish spellings of one name.
        assertTrue(SongTags.sameArtistName("Hassan Shamaeezadeh", "Hassan Shamaizadeh"))
        assertTrue(SongTags.sameArtistName("Koorosh", "Kourosh"))
        assertFalse(SongTags.sameArtistName("Koorosh", "Kasra"))
    }

    @Test fun handleIsNoArtistAndTheOtherSideListsTheArtists() {
        assertTrue(SongTags.isChannel("debabaaa@"))
        val t = SongTags.clean(zendegi.title, zendegi.artist)
        assertEquals(listOf("Zendegi Hamine (Acoustic)"), t.titles)
        assertEquals(listOf("Arta", "Koorosh", "Arman Miladi"), t.artists)
        assertEquals(SongTags.Query("Arta", "Zendegi Hamine (Acoustic)"), t.queries.first())
    }

    @Test fun channelsAndRealNames() {
        for (c in listOf("Radio Javan", "RJ", "Some Singer Official", "Persian Music", "Avaz TV", "My Channel", "@uploader", "www.site.com", "site.ir"))
            assertTrue(c, SongTags.isChannel(c))
        for (a in listOf("TM BAX", "XWHISKY", "Hiphopologist", "Amir Tataloo", "Moltafet", "Benji"))
            assertFalse(a, SongTags.isChannel(a))
    }

    // ---- versions ----

    @Test fun versionsNeverStandInForEachOther() {
        val acoustic = SongTags.clean(zendegi.title, zendegi.artist)
        val original = SongTags.clean("Zendegi Hamine", "Arta")
        assertTrue(CoverMatch.matchSong(acoustic, 204, "Arta & Koorosh", "Zendegi Hamine (Acoustic)", 204) > 0.0)
        assertTrue(CoverMatch.matchSong(acoustic, 204, "Arta & Koorosh", "Zendegi Hamine (Acoustic Version)", 203) > 0.0)
        assertTrue(CoverMatch.matchSong(acoustic, 204, "Arta", "Zendegi Hamine - Acoustic", 204) > 0.0)
        // Same length, other version: never.
        assertEquals(0.0, CoverMatch.matchSong(acoustic, 204, "Arta, Koorosh, & Arman Miladi", "Zendegi Hamine", 204), 0.0)
        assertEquals(0.0, CoverMatch.matchSong(original, 204, "Arta & Koorosh", "Zendegi Hamine (Acoustic)", 204), 0.0)
        assertEquals(0.0, CoverMatch.matchSong(original, 176, "Arta", "Zendegi Hamine (Trap Version)", 176), 0.0)
        val canceled = SongTags.clean(dastan.title, dastan.artist)
        assertTrue(CoverMatch.matchSong(canceled, 314, "Hiphopologist & Poori", "Dastan (Lekead Version)", 314) > 0.0)
        assertEquals(0.0, CoverMatch.matchSong(canceled, 248, "Hiphopologist", "Dastan", 248), 0.0)
        assertEquals(0.0, CoverMatch.matchSong(SongTags.clean("Dastan", "Hiphopologist"), 314, "Hiphopologist & Poori", "Dastan (Lekead Version)", 314), 0.0)
        assertEquals(0.0, CoverMatch.matchSong(SongTags.clean("Kish (Live)", "Ebi"), 300, "Ebi", "Kish (Remix)", 300), 0.0)
    }

    // ---- lyrics ----

    @Test fun lyricsForTheSix() {
        assertNull(LyricsPick.best(song(melatonin), lrclib("lrclib_q_melatonin.json")))
        LyricsPick.best(song(dastan), lrclib("lrclib_q_hiphopologist_dastan.json")).let {
            assertNotNull(it)
            assertTrue(it!!.lyrics is Lyrics.Synced)
        }
        assertNull(LyricsPick.best(song(badeTo), lrclib("lrclib_q_bade_to.json")))
        assertNull(LyricsPick.best(song(badeTo), lrclib("lrclib_q_benji.json")))
        LyricsPick.best(song(laleh), lrclib("lrclib_q_tm_bax_laleh.json")).let {
            assertNotNull(it)
            assertTrue(it!!.lyrics is Lyrics.Plain)
        }
        assertNull(LyricsPick.best(song(zendehBad), lrclib("lrclib_q_shamaizadeh_zendeh_bad_eshgh.json")))
        LyricsPick.best(song(zendegi), lrclib("lrclib_q_zendegi_hamine.json")).let {
            assertNotNull(it)
            assertTrue(it!!.lyrics is Lyrics.Synced)
        }
    }

    @Test fun acousticTakesOnlyAcousticLyrics() {
        val s = song(zendegi)
        val tags = LyricsQuery.tags(s)
        val accepted = lrclib("lrclib_q_zendegi_hamine.json").filter { LyricsMatch.accepts(s, it, tags) }
        assertTrue(accepted.isNotEmpty())
        assertTrue(accepted.map { it.title }.toString(), accepted.all { "acoustic" in it.title.lowercase() })
    }

    // The worst 2.5.3 bug: English lyrics of another song for "Bade To".
    // Route: the whole title cut at "Ft" became the extra title "Benji"; LRCLIB
    // /api/search?q=Benji answered songs named "Benji"; "Radio Javan" did not
    // match "Benji" in the title, so the tag was taken for an uploader and an
    // exact title within 3 s was enough. Kraff Gad's "Benji" (237 s, English)
    // was accepted; any "Benji" within 3 s of the file would have been.
    @Test fun theBadBenjiAnswerIsRejected() {
        val list = lrclib("lrclib_q_benji.json")
        val kraff = list.first { it.artist == "Kraff Gad" && it.durationSec == 237.0 }
        val s = song(badeTo)
        val tags = LyricsQuery.tags(s)
        assertFalse(LyricsMatch.accepts(s, kraff, tags))
        // No length saves any of them.
        for (c in list) {
            val same = song(Real(badeTo.title, badeTo.artist, Math.round(c.durationSec).toInt()))
            assertFalse(c.artist, LyricsMatch.accepts(same, c, LyricsQuery.tags(same)))
            assertNull(c.artist, LyricsPick.best(same, listOf(c)))
        }
        // Nor is "Benji" ever asked for on its own.
        val urls = OnlineLyrics.allUrls(tags, badeTo.sec, "").map { URLDecoder.decode(it, "UTF-8") }
        assertFalse(urls.toString(), urls.any { it.endsWith("q=Benji") })
    }

    @Test fun languageCheck() {
        val tags = SongTags.clean(badeTo.title, badeTo.artist)
        val kraff = lrclib("lrclib_q_benji.json").first { it.artist == "Kraff Gad" }
        assertTrue(LyricsLanguage.persianSong(badeTo.title, badeTo.artist, tags))
        // Even if the title and artist had matched, English prose is not this song's.
        assertFalse(LyricsLanguage.fits(badeTo.title, badeTo.artist, tags, kraff.plain!!))
        // Persian and Finglish lyrics fit a Persian song.
        val fa = lrclib("lrclib_q_zendegi_hamine.json").first().plain!!
        assertTrue(LyricsLanguage.fits(zendegi.title, zendegi.artist, SongTags.clean(zendegi.title, zendegi.artist), fa))
        val finglish = (1..6).joinToString("\n") { "Arash behet migam dooset daram\nTo in donya faghat toro daram\nBi to man tanhayam" }
        assertTrue(LyricsLanguage.fits(badeTo.title, badeTo.artist, tags, finglish))
        // English lyrics still fit an English song.
        val adele = lrclib("lrclib_get_adele_hello.json").first().plain!!
        assertTrue(LyricsLanguage.fits("Hello", "Adele", SongTags.clean("Hello", "Adele"), adele))
        // Lyrics in a script the song never uses: never.
        val cjk = (1..10).joinToString("\n") { "你有多久沒有看過那片海" }
        assertFalse(LyricsLanguage.fits("Hello", "Adele", SongTags.clean("Hello", "Adele"), cjk))
    }

    private fun lrclibServer(calls: MutableList<String>): (String) -> Pair<Int, ByteArray?> = { url ->
        val u = URLDecoder.decode(url, "UTF-8")
        calls += u
        val file = when {
            "/get?" in u -> null
            "q=Benji" in u && !u.contains("Bade") -> "lrclib_q_benji.json"
            "Bade To" in u || "بعد تو" in u -> "lrclib_q_bade_to.json"
            "Melatonin" in u -> "lrclib_q_melatonin.json"
            "Dastan" in u -> "lrclib_q_hiphopologist_dastan.json"
            "LALEH" in u || "Laleh" in u -> "lrclib_q_tm_bax_laleh.json"
            "Zendeh Bad" in u || "زنده باد" in u -> "lrclib_q_shamaizadeh_zendeh_bad_eshgh.json"
            "Zendegi Hamine" in u -> "lrclib_q_zendegi_hamine.json"
            else -> null
        }
        if (file == null) 404 to null else 200 to fixture("lyrics/$file").toByteArray()
    }

    @Test fun lookupEndToEnd() = runBlocking {
        val expect = listOf(melatonin to null, dastan to "synced", badeTo to null, laleh to "plain", zendehBad to null, zendegi to "synced")
        for ((k, pair) in expect.withIndex()) {
            val (r, kind) = pair
            val calls = ArrayList<String>()
            val a = OnlineLyrics(MemoryCache(), lrclibServer(calls)).lookup(song(r, 40L + k))
            assertNotNull(r.title, a)
            when (kind) {
                null -> assertNull(r.title + " " + calls, a!!.lyrics)
                "synced" -> assertTrue(r.title + " " + calls, a!!.lyrics is Lyrics.Synced)
                else -> assertTrue(r.title + " " + calls, a!!.lyrics is Lyrics.Plain)
            }
        }
    }

    // ---- covers ----

    private fun cover(r: Real, file: String): CoverMatch.Candidate? {
        val tags = SongTags.clean(r.title, r.artist)
        return CoverSearchJson.deezer(fixture(file))
            .map { it to CoverMatch.scoreTags(tags, r.sec, "", it) }
            .filter { it.second > 0.0 }.maxByOrNull { it.second }?.first
    }

    @Test fun coversForTheSix() {
        assertEquals("XWHISKY" to "Melatonin", cover(melatonin, "deezer_xwhisky_melatonin.json")?.let { it.artist to it.title })
        // Deezer has only the released "Dastan", not the canceled version.
        assertNull(cover(dastan, "deezer_hiphopologist_dastan.json"))
        assertNull(cover(badeTo, "deezer_benji_bade_to.json"))
        assertNull(cover(laleh, "deezer_tm_bax_laleh.json"))
        assertEquals("Zendeh Bad Eshgh", cover(zendehBad, "deezer_shamaizadeh_zendeh_bad_eshgh.json")?.title)
        // Only the original and the Trap Version on Deezer: no cover for the acoustic one.
        assertNull(cover(zendegi, "deezer_arta_zendegi_hamine.json"))
        // The original song does get the original's cover.
        assertEquals("Zendegi Hamine", cover(Real("Zendegi Hamine", "Arta", 203), "deezer_arta_zendegi_hamine.json")?.title)
    }
}
