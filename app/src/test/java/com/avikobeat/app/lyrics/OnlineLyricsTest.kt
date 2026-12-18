package com.avikobeat.app.lyrics

import com.avikobeat.app.data.Song
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files

class OnlineLyricsTest {
    private fun song(title: String, artist: String, path: String = "/sdcard/Music/x.mp3", sec: Int = 200) =
        Song(id = 1, title = title, artist = artist, album = "", albumId = 1, durationMs = sec * 1000L, path = path)

    @Test fun titleCleanup() {
        assertEquals("Taghdir", LyricsQuery.cleanTitle("Taghdir (320)"))
        assertEquals("Behet Ghol Midam", LyricsQuery.cleanTitle("05. Behet Ghol Midam [Nex1Music]"))
        assertEquals("Song", LyricsQuery.cleanTitle("Song feat. Someone"))
        assertEquals("Song", LyricsQuery.cleanTitle("Song (Official Audio) @channel www.site.com"))
        assertEquals("7 Rings", LyricsQuery.cleanTitle("7 Rings"))
    }

    @Test fun persianCleanup() {
        // Arabic yeh/kaf become Persian, diacritics and tatweel go, "آهنگ" prefix goes.
        assertEquals("دلم تنگه", LyricsQuery.cleanTitle("آهنگ دلم تنگه"))
        assertEquals("یکی", LyricsQuery.persian("يكي".replace('ك', 'ک')))
        assertEquals("کیمیا", LyricsQuery.persian("كيميا"))
        assertEquals("محسن یگانه", LyricsQuery.cleanArtist("محسن يگانه ft. کسی"))
        assertEquals("ساسی", LyricsQuery.cleanArtist("ساسی و تتلو"))
        assertEquals("", LyricsQuery.cleanArtist("<unknown>"))
    }

    @Test fun variantsUseTheFileNameWhenTagsAreMissing() {
        val s = song("Shadmehr Aghili - Taghdir (320)", "<unknown>", "/sdcard/Music/Shadmehr Aghili - Taghdir (320).mp3")
        val v = LyricsQuery.variants(s)
        assertTrue(v.toString(), v.contains(LyricsQuery.Query("Shadmehr Aghili", "Taghdir")))
    }

    @Test fun variantsWithHalfSpace() {
        val v = LyricsQuery.variants(song("می‌خوام", "خواننده"))
        assertEquals(2, v.size)
        assertEquals("می خوام", v[1].title)
    }

    @Test fun searchPrefersTimedLyricsAtTheRightLength() {
        val arr = JSONArray(
            """[{"duration":300,"syncedLyrics":"[00:01.00]other version","plainLyrics":"x"},
                {"duration":201,"syncedLyrics":null,"plainLyrics":"plain"},
                {"duration":199,"syncedLyrics":"[00:01.00]timed","plainLyrics":"plain"}]""",
        )
        val f = LrclibJson.best(arr, 200)!!
        assertEquals("[00:01.00]timed", f.synced)
    }

    @Test fun lookupTakesTimedLyricsAndKeepsThem() {
        val dir = Files.createTempDirectory("lyr").toFile()
        var calls = 0
        val o = OnlineLyrics(dir) { url ->
            calls++
            if ("/get?" in url) 200 to """{"instrumental":false,"syncedLyrics":"[00:02.00]line","plainLyrics":"line"}""" else 404 to null
        }
        val s = song("Title", "Artist")
        assertEquals("[00:02.00]line", o.lookup(s)!!.synced)
        val before = calls
        assertEquals("[00:02.00]line", o.lookup(s)!!.synced)
        assertEquals("kept on disk: no second request", before, calls)
    }

    @Test fun plainOnlyWhenNoTimedAnywhere() {
        val dir = Files.createTempDirectory("lyr").toFile()
        val o = OnlineLyrics(dir) { url -> if ("/get?" in url) 200 to """{"syncedLyrics":null,"plainLyrics":"just text"}""" else 200 to "[]" }
        val a = o.lookup(song("T", "A"))!!
        assertNull(a.synced)
        assertEquals("just text", a.plain)
    }

    @Test fun networkFailureIsNotKept() {
        val dir = Files.createTempDirectory("lyr").toFile()
        val o = OnlineLyrics(dir) { throw java.io.IOException("offline") }
        assertNull(o.lookup(song("T", "A")))
        assertNull(o.cached(song("T", "A")))
    }

    @Test fun choiceTimedBeforePlain() {
        val plainPhone = Lyrics.Plain("phone plain")
        val timedWeb = LrcParser.parse("[00:01.00]web timed")
        assertTrue(LyricsChoice.pick(listOf(plainPhone), timedWeb, null) is Lyrics.Synced)
        assertEquals(plainPhone, LyricsChoice.pick(listOf(plainPhone), null, Lyrics.Plain("web plain")))
        assertEquals(Lyrics.Plain("web plain"), LyricsChoice.pick(emptyList(), null, Lyrics.Plain("web plain")))
        val timedPhone = LrcParser.parse("[00:01.00]phone timed")
        assertEquals(timedPhone, LyricsChoice.pick(listOf(plainPhone, timedPhone!!), timedWeb, null))
    }
}
