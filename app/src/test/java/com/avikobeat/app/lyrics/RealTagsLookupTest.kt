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

// 2.5.3: the owner's real phone songs that got no cover and no lyrics in
// 2.5.2, with their exact tags (title | artist as the phone shows them) and
// real answers saved on 19 Dec 2026: LRCLIB /api/search?q= (fixtures/lyrics/
// lrclib_q_*.json) and Deezer search (fixtures/deezer_*.json); long lists cut
// to their first records. Lengths are the sources' lengths for these songs.
// Expected: 1, 2, 4, 5 get synced lyrics; 2, 3, 4, 5 get covers (Deezer has
// no "Pole Rap"); 3 has no lyrics (LRCLIB lists it only as instrumental);
// never a wrong song such as "Por Causa Dele".
class RealTagsLookupTest {
    private class Real(val title: String, val artist: String, val sec: Int)

    private val bigShaggy = Real("Big Shaggy - Pole Rap (Official Music Video)", "Big Shaggy", 170)
    private val tataloo = Real("Amir Tataloo - Too Koocheye Ma Ham Aroosi Mishe ( امیر تتلو - تو کوچه ی ما هم عروسی میشه )", "Amir Tataloo", 220)
    private val golPari = Real("Gol Pari 2", "Armin Nosrati", 311)
    private val migiri = Real("Fadaei - Migiri", "Moltafet", 151)
    private val harki = Real("Harki Be Ma Resid 2", "Amir Tataloo, Amir Tataloo, Hasan Baba, Amir Tataloo,", 392)
    private val delePor = Real("Dele Por Tiem", "هنرمند ناشناس", 175)

    private fun song(r: Real, id: Long = 1) =
        Song(id = id, title = r.title, artist = r.artist, album = "", albumId = 1, durationMs = r.sec * 1000L, path = "/storage/emulated/0/Music/track$id.mp3")

    private fun fixture(name: String) = javaClass.classLoader!!.getResource("fixtures/$name")!!.readText()
    private fun lrclib(name: String) = LrclibJson.parse(fixture("lyrics/$name"))

    private class MemoryCache : LyricsCache {
        val map = HashMap<String, LyricsCache.Record>()
        override suspend fun get(track: String) = map[track]
        override suspend fun put(track: String, r: LyricsCache.Record) { map[track] = r }
    }

    // ---- cleaning ----

    @Test fun tagsAreCleaned() {
        SongTags.clean(bigShaggy.title, bigShaggy.artist).let {
            assertEquals("Pole Rap", it.title)
            assertEquals(listOf("Big Shaggy"), it.artists)
            assertEquals(SongTags.Query("Big Shaggy", "Pole Rap"), it.queries.first())
        }
        SongTags.clean(tataloo.title, tataloo.artist).let {
            assertEquals("Too Koocheye Ma Ham Aroosi Mishe", it.title)
            assertEquals("Amir Tataloo", it.artist)
            // The Persian copy in brackets is kept as another title to ask with.
            assertTrue(it.titles.toString(), "تو کوچه ی ما هم عروسی میشه" in it.titles)
            assertTrue(it.queries.toString(), SongTags.Query("امیر تتلو", "تو کوچه ی ما هم عروسی میشه") in it.queries)
        }
        SongTags.clean(golPari.title, golPari.artist).let {
            assertEquals("Gol Pari 2", it.title)
            assertEquals(listOf("Armin Nosrati"), it.artists)
        }
        SongTags.clean(migiri.title, migiri.artist).let {
            // The uploader "Moltafet" does not match the name in the title: that name goes first.
            assertEquals("Migiri", it.title)
            assertEquals(listOf("Fadaei", "Moltafet"), it.artists)
            assertEquals(SongTags.Query("Fadaei", "Migiri"), it.queries.first())
        }
        SongTags.clean(harki.title, harki.artist).let {
            assertEquals("Harki Be Ma Resid 2", it.title)
            assertEquals(listOf("Amir Tataloo", "Hasan Baba"), it.artists)
        }
        SongTags.clean(delePor.title, delePor.artist).let {
            assertEquals("Dele Por Tiem", it.title)
            assertTrue(it.artists.isEmpty())
        }
    }

    @Test fun titleNotesAndArtistLists() {
        assertEquals("Pole Rap", SongTags.cleanTitle("Pole Rap (Official Video)"))
        assertEquals("Pole Rap", SongTags.cleanTitle("Pole Rap (Lyric Video)"))
        assertEquals("Pole Rap", SongTags.cleanTitle("Pole Rap [MokhtalefMusic.com]"))
        assertEquals("Harki Be Ma Resid 2", SongTags.cleanTitle("Harki Be Ma Resid 2 From abanmusics.com"))
        assertEquals("Taghdir", SongTags.cleanTitle("05. Taghdir (320)"))
        assertEquals("Kish (Remix)", SongTags.cleanTitle("Kish (Remix)"))
        assertEquals("Gol Pari 2", SongTags.cleanTitle("Gol Pari 2"))
        assertEquals("Ebi" to "Kish", SongTags.splitTitle("Ebi – Kish"))
        assertEquals(null to "Kish - Live", SongTags.splitTitle("Kish - Live"))
        assertEquals(listOf("A", "B", "C", "D", "E"), SongTags.splitArtists("A feat. B & C x D و E"))
        assertTrue(SongTags.splitArtists("<unknown>").isEmpty())
        assertTrue(SongTags.splitArtists("Unknown").isEmpty())
        assertTrue(SongTags.isUnknown("هنرمند ناشناس"))
        assertTrue(SongTags.sameArtistName("Fadaei", "Ashkan Fadaei"))
        assertTrue(SongTags.artistsOverlap(listOf("Big Shaggy"), "Big Shaggy, Hatam, Masoud"))
        assertFalse(SongTags.sameArtistName("Mohsen Yeganeh", "Mohsen Chavoshi"))
    }

    // ---- lyrics ----

    @Test fun syncedLyricsFor1245() {
        for ((r, file) in listOf(bigShaggy to "lrclib_q_pole_rap.json", tataloo to "lrclib_q_too_koocheye.json", migiri to "lrclib_q_migiri.json", harki to "lrclib_q_harki.json")) {
            val p = LyricsPick.best(song(r), lrclib(file))
            assertNotNull(r.title, p)
            assertTrue(r.title, p!!.lyrics is Lyrics.Synced)
        }
    }

    @Test fun migiriTakesFadaeiNotShugoTokumaru() {
        val list = lrclib("lrclib_q_migiri.json")
        val s = song(migiri)
        val tags = LyricsQuery.tags(s)
        val accepted = list.filter { LyricsMatch.accepts(s, it, tags) }.map { it.artist }.toSet()
        assertEquals(setOf("Fadaei", "Ashkan Fadaei"), accepted)
    }

    @Test fun golPari2HasNoLyricsAndIsNeverGolPari() {
        assertNull(LyricsPick.best(song(golPari), lrclib("lrclib_q_gol_pari_2.json")))
    }

    @Test fun neverAWrongSong() {
        // "Dele Por Tiem" with no artist: "Por Causa Dele" (and its live versions) is not it.
        assertNull(LyricsPick.best(song(delePor), lrclib("lrclib_q_por_causa_dele.json")))
        // The same tags with another length: Tiem's "Dele Por" (175 s) is not taken either.
        assertNull(LyricsPick.best(song(Real(delePor.title, delePor.artist, 200)), lrclib("lrclib_q_dele_por_tiem.json")))
        // A tag artist that names someone else is never overruled by the length.
        assertNull(LyricsPick.best(song(Real("Migiri", "Shadmehr Aghili", 151)), lrclib("lrclib_q_migiri.json")))
        // "Pole Rap" is not "No Pole".
        assertNull(LyricsPick.best(song(Real("Big Shaggy - No Pole", "Big Shaggy", 188)), lrclib("lrclib_q_pole_rap.json")))
    }

    @Test fun delePorTiemOnlyAsExactTitleAndArtistWithTheSameLength() {
        // Allowed to find nothing; when it finds something it is Tiem's "Dele Por" (plain text on LRCLIB).
        val p = LyricsPick.best(song(delePor), lrclib("lrclib_q_dele_por_tiem.json"))
        if (p != null) assertTrue(p.lyrics is Lyrics.Plain)
    }

    private fun lrclibServer(calls: MutableList<String>): (String) -> Pair<Int, ByteArray?> = { url ->
        val u = URLDecoder.decode(url, "UTF-8")
        calls += u
        val file = when {
            "/get?" in u -> null
            "Pole Rap" in u -> "lrclib_q_pole_rap.json"
            "Koocheye" in u || "کوچه" in u -> "lrclib_q_too_koocheye.json"
            "Gol Pari" in u -> "lrclib_q_gol_pari_2.json"
            "Migiri" in u -> "lrclib_q_migiri.json"
            "Harki" in u -> "lrclib_q_harki.json"
            "Dele Por" in u -> "lrclib_q_dele_por_tiem.json"
            else -> null
        }
        if (file == null) 404 to null else 200 to fixture("lyrics/$file").toByteArray()
    }

    @Test fun lookupFindsSyncedLyricsForTheRealSongs() = runBlocking {
        for ((k, r) in listOf(bigShaggy, tataloo, migiri, harki).withIndex()) {
            val calls = ArrayList<String>()
            val a = OnlineLyrics(MemoryCache(), lrclibServer(calls)).lookup(song(r, k + 10L))
            assertNotNull(r.title, a)
            assertTrue(r.title + " " + calls, a!!.lyrics is Lyrics.Synced)
        }
        val calls = ArrayList<String>()
        val o = OnlineLyrics(MemoryCache(), lrclibServer(calls))
        assertNull(o.lookup(song(golPari, 20))!!.lyrics)
        // The free-text search is asked with the cleaned title, never with the uploader's name in it.
        assertTrue(calls.toString(), calls.any { it.contains("/search?q=Gol Pari 2") })
    }

    @Test fun uploaderAsArtistIsRetriedWithTheArtistFromTheTitle() = runBlocking {
        val calls = ArrayList<String>()
        OnlineLyrics(MemoryCache(), lrclibServer(calls)).lookup(song(migiri, 30))
        assertTrue(calls.toString(), calls.any { "artist_name=Fadaei" in it && "track_name=Migiri" in it })
        assertTrue(calls.toString(), calls.any { "/search?q=Migiri" in it })
        assertFalse(calls.toString(), calls.any { "track_name=Fadaei - Migiri" in it && "artist_name=Moltafet" in it })
    }

    // ---- covers ----

    private fun cover(r: Real, file: String): CoverMatch.Candidate? {
        val tags = SongTags.clean(r.title, r.artist)
        return CoverSearchJson.deezer(fixture(file))
            .map { it to CoverMatch.scoreTags(tags, r.sec, "", it) }
            .filter { it.second > 0.0 }.maxByOrNull { it.second }?.first
    }

    @Test fun coversFor2345() {
        assertEquals("Too Koocheye Ma Ham Aroosi Mishe", cover(tataloo, "deezer_tataloo_too_koocheye.json")?.title)
        assertEquals("Gol Pari 2", cover(golPari, "deezer_nosrati_gol_pari_2.json")?.title)
        assertEquals("Migiri", cover(migiri, "deezer_fadaei_migiri.json")?.title)
        assertEquals("Harki Be Ma Resid 2", cover(harki, "deezer_tataloo_harki.json")?.title)
        // Deezer has no "Pole Rap": none of Big Shaggy's other songs is taken.
        assertNull(cover(bigShaggy, "deezer_big_shaggy_pole_rap.json"))
    }

    @Test fun numberedTitleIsNotTheFirstSong() {
        val tags = SongTags.clean("Gol Pari", "Armin Nosrati")
        val c = CoverSearchJson.deezer(fixture("deezer_nosrati_gol_pari_2.json"))
        assertEquals(listOf("Gol Pari"), c.filter { CoverMatch.scoreTags(tags, 329, "", it) > 0.0 }.map { it.title })
        assertNull(c.firstOrNull { it.title == "Gol Pari" && CoverMatch.scoreTags(SongTags.clean(golPari.title, golPari.artist), golPari.sec, "", it) > 0.0 })
    }

    @Test fun instrumentalCoverIsNotTheSong() {
        val tags = SongTags.clean(tataloo.title, tataloo.artist)
        val c = CoverSearchJson.deezer(fixture("deezer_tataloo_too_koocheye.json")).filter { it.title.contains("Instrumental") }
        assertTrue(c.isNotEmpty())
        assertTrue(c.all { CoverMatch.scoreTags(tags, 226, "", it) == 0.0 })
    }

    @Test fun unknownArtistCoverOnlyForExactTitleAndArtistWithTheSameLength() {
        // Allowed to find nothing; when found, it is Tiem's "Dele Por", never "Dele Sir" or another song.
        cover(delePor, "deezer_dele_por_tiem.json")?.let { assertEquals("Tiem" to "Dele Por", it.artist to it.title) }
        assertNull(cover(Real(delePor.title, delePor.artist, 0), "deezer_dele_por_tiem.json"))
    }

    @Test fun coverSearchesAskWithBothArtists() {
        val tags = SongTags.clean(migiri.title, migiri.artist)
        val qs = com.avikobeat.app.art.CoverFinder.queriesFor("deezer", tags)
        assertEquals(listOf(SongTags.Query("Fadaei", "Migiri"), SongTags.Query("Moltafet", "Migiri")), qs)
        assertEquals(listOf(SongTags.Query("", "Dele Por Tiem")), com.avikobeat.app.art.CoverFinder.queriesFor("deezer", SongTags.clean(delePor.title, delePor.artist)))
    }

    // ---- uploader in the artist tag: title + length fallback ----

    @Test fun uploaderTagFallsBackToExactTitleAndLength() {
        val tags = SongTags.clean(migiri.title, migiri.artist)
        assertTrue(tags.artistTagDoubtful)
        // An answer whose artist names neither "Fadaei" nor "Moltafet", same title, length within 3 s.
        assertTrue(CoverMatch.matchSong(tags, migiri.sec, "Some Other Name", "Migiri", migiri.sec + 2) > 0.0)
        // Length unknown or more than 3 s off: never.
        assertEquals(0.0, CoverMatch.matchSong(tags, migiri.sec, "Some Other Name", "Migiri", 0), 0.0)
        assertEquals(0.0, CoverMatch.matchSong(tags, migiri.sec, "Some Other Name", "Migiri", migiri.sec + 9), 0.0)
        // Title not exactly the cleaned title: never.
        assertEquals(0.0, CoverMatch.matchSong(tags, migiri.sec, "Some Other Name", "Migiri 2", migiri.sec), 0.0)
    }

    @Test fun plainOtherArtistIsNotOverruledByLength() {
        // No artist in the title: the tag artist stands, a same-length song by someone else is refused.
        val tags = SongTags.clean(golPari.title, golPari.artist)
        assertFalse(tags.artistTagDoubtful)
        assertEquals(0.0, CoverMatch.matchSong(tags, golPari.sec, "Someone Else", "Gol Pari 2", golPari.sec), 0.0)
        assertFalse(SongTags.clean(bigShaggy.title, bigShaggy.artist).artistTagDoubtful)
        assertFalse(SongTags.clean(tataloo.title, tataloo.artist).artistTagDoubtful)
    }
}
