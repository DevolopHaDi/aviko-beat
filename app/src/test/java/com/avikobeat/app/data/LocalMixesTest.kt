package com.avikobeat.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// The automatic mixes of the phone's songs (1.5.7): made offline from the
// library, the play counts and the likes; the same all day, new each day.
class LocalMixesTest {
    private val day = 20_000L
    private val now = day * LocalMixes.DAY_MS + 12 * 3_600_000L
    private val daySec = now / 1000

    private fun song(id: Long, artist: String, genre: String = "", folder: String = "/music/$artist", year: Int = 0, addedDaysAgo: Int = 400) =
        Song(id, "Song $id", artist, "Album ${artist}", id / 10, durationMs = 200_000, year = year, genre = genre,
            path = "$folder/$id.mp3", dateAddedSec = daySec - addedDaysAgo * 86_400L)

    // Four artists, two genres, 12 songs each.
    private val lib: List<Song> = buildList {
        var id = 1L
        listOf("Ebi" to "Pop", "Googoosh" to "Pop", "Shajarian" to "سنتی", "Homayoun" to "سنتی").forEach { (a, g) ->
            repeat(12) { add(song(id++, a, g)) }
        }
    }

    private fun stat(id: Long, count: Int, daysAgo: Int) = id to PlayStat(id, count, now - daysAgo * LocalMixes.DAY_MS)

    @Test fun nothingFromAnEmptyLibrary() {
        assertTrue(LocalMixes.build(emptyList(), emptyMap(), emptySet(), day, now).isEmpty())
    }

    @Test fun sameDaySameMixesNextDayNewOrder() {
        val a = LocalMixes.build(lib, emptyMap(), emptySet(), day, now)
        val b = LocalMixes.build(lib, emptyMap(), emptySet(), day, now)
        assertEquals(a, b)
        val c = LocalMixes.build(lib, emptyMap(), emptySet(), day + 1, now + LocalMixes.DAY_MS)
        val d1 = a.first { it.kind == LocalMixKind.DAILY }.songs.map { it.id }
        val d2 = c.first { it.kind == LocalMixKind.DAILY }.songs.map { it.id }
        assertNotEquals("a new day, a new daily mix", d1, d2)
    }

    @Test fun dailyMixesClusterAroundAnArtistAndItsGenre() {
        // Ebi is played most: on some day his mix comes first, and it holds
        // Ebi and the other pop artist, never the classical ones.
        val stats = lib.filter { it.artist == "Ebi" }.associate { stat(it.id, 10, 2) }
        val all = (0 until 12).flatMap { d -> LocalMixes.daily(lib, stats, emptySet(), day + d) }
        val ebi = all.first { m -> m.songs.count { it.artist == "Ebi" } >= 6 }
        assertTrue(ebi.songs.all { it.genre == "Pop" })
        assertTrue(ebi.songs.size in LocalMixes.MIN_SONGS..LocalMixes.DAILY_SIZE)
        val todays = LocalMixes.daily(lib, stats, emptySet(), day)
        assertTrue(todays.size in 1..LocalMixes.MAX_DAILY)
        assertEquals(todays.map { it.id }.distinct(), todays.map { it.id })
        assertEquals("daily-1", todays.first().id)
    }

    @Test fun mostPlayedAndOnRepeatFollowTheCounts() {
        val stats = mapOf(stat(1, 9, 1), stat(2, 7, 2), stat(3, 5, 3), stat(4, 4, 4), stat(5, 3, 5), stat(6, 2, 40), stat(7, 1, 1))
        val most = LocalMixes.mostPlayed(lib, stats)
        assertNotNull(most)
        assertEquals(listOf(1L, 2, 3, 4, 5, 6), most!!.songs.map { it.id })
        val repeat = LocalMixes.onRepeat(lib, stats, now)
        // Only 5 songs played 3+ times in the last 14 days: fewer than a mix needs.
        assertNull(repeat)
        val more = stats + mapOf(stat(8, 3, 1), stat(9, 6, 0))
        assertEquals(listOf(1L, 2, 9, 3, 4), LocalMixes.onRepeat(lib, more, now)!!.songs.map { it.id }.take(5))
    }

    @Test fun forgottenFavouritesAreLovedButNotHeardForAWhile() {
        val stats = (1L..8L).associate { stat(it, 5, 100) } + mapOf(stat(9, 5, 3), stat(10, 1, 100))
        val m = LocalMixes.forgotten(lib, stats, liked = setOf(10L), now, day)!!
        val ids = m.songs.map { it.id }.toSet()
        assertTrue((1L..8L).all { it in ids })
        assertFalse("heard 3 days ago", 9L in ids)
        assertTrue("liked counts as loved", 10L in ids)
    }

    @Test fun recentlyAddedNewestFirst() {
        val fresh = lib.mapIndexed { i, s -> if (i < 8) s.copy(dateAddedSec = daySec - i * 86_400L) else s }
        val m = LocalMixes.recentlyAdded(fresh, now)!!
        assertEquals((1L..8L).toList(), m.songs.map { it.id })
    }

    @Test fun likedSongsOnly() {
        val liked = (1L..7L).toSet()
        assertEquals(liked, LocalMixes.likedMix(lib, liked, day)!!.songs.map { it.id }.toSet())
        assertNull("too few for a mix", LocalMixes.likedMix(lib, setOf(1L, 2L), day))
    }

    @Test fun genreAndCalmMixesFromTheTags() {
        val genres = LocalMixes.genres(lib, day)
        assertEquals(setOf("Pop", "سنتی"), genres.map { it.label }.toSet())
        assertTrue(genres.all { m -> m.songs.map { it.genre }.distinct().size == 1 })
        val calm = LocalMixes.calm(lib, day)!!
        assertTrue("Persian سنتی is calm", calm.songs.all { it.genre == "سنتی" })
        assertNull("no energetic genre here", LocalMixes.energy(lib, day))
        assertEquals(LocalMixKind.ENERGY, LocalMixes.moodOf(song(1, "x", "Hip-Hop")))
        assertEquals(LocalMixKind.ENERGY, LocalMixes.moodOf(song(1, "x", "رپ")))
        assertNull(LocalMixes.moodOf(song(1, "x", "")))
    }

    @Test fun decadesNeedMoreThanOne() {
        assertTrue(LocalMixes.decades(lib.map { it.copy(year = 1995) }, day).isEmpty())
        val mixed = lib.mapIndexed { i, s -> s.copy(year = if (i % 2 == 0) 1978 else 2004) }
        assertEquals(listOf("2000", "1970"), LocalMixes.decades(mixed, day).map { it.label })
    }

    @Test fun foldersWhenThereAreNoGenres() {
        val plain = lib.map { it.copy(genre = "") }
        val all = LocalMixes.build(plain, emptyMap(), emptySet(), day, now)
        assertTrue(all.none { it.kind == LocalMixKind.GENRE })
        assertTrue(all.any { it.kind == LocalMixKind.FOLDER })
    }

    @Test fun theSameArtistIsSpreadOut() {
        val list = LocalMixes.spread(lib.take(12) + lib.drop(12).take(12))
        assertTrue(list.zipWithNext().count { (a, b) -> a.artist == b.artist } == 0)
    }

    @Test fun everyMixIsBigEnoughHasUniqueIdAndNoDuplicates() {
        val stats = lib.take(20).associate { stat(it.id, it.id.toInt() % 6 + 1, (it.id % 60).toInt()) }
        val all = LocalMixes.build(lib, stats, setOf(1L, 2L, 3L, 4L, 5L, 6L, 30L), day, now)
        assertTrue(all.size >= 6)
        assertEquals(all.map { it.id }.distinct(), all.map { it.id })
        all.forEach { m ->
            assertTrue("${m.id} big enough", m.songs.size >= LocalMixes.MIN_SONGS)
            assertEquals("${m.id} no song twice", m.songs.size, m.songs.map { it.id }.distinct().size)
        }
    }

    @Test fun tinyLibraryStillGetsADailyMix() {
        val few = lib.take(7)
        val all = LocalMixes.build(few, emptyMap(), emptySet(), day, now)
        assertTrue(all.any { it.kind == LocalMixKind.DAILY })
        assertTrue(LocalMixes.build(lib.take(3), emptyMap(), emptySet(), day, now).none { it.kind == LocalMixKind.DAILY })
    }

    // Light on a Galaxy A04: 5000 songs, a year of plays, well under a second
    // on a CI machine (the phone is a few times slower; it runs off the
    // main thread once a day).
    @Test fun fastOnABigLibrary() {
        val big = (1L..5000L).map { song(it, "Artist ${it % 300}", listOf("Pop", "Rock", "Jazz", "سنتی", "")[(it % 5).toInt()], year = 1970 + (it % 50).toInt(), addedDaysAgo = (it % 700).toInt()) }
        val stats = big.filter { it.id % 3 == 0L }.associate { stat(it.id, (it.id % 20).toInt(), (it.id % 200).toInt()) }
        LocalMixes.build(big, stats, emptySet(), day, now) // warm up
        val t0 = System.nanoTime()
        val all = LocalMixes.build(big, stats, (1L..300L).toSet(), day, now)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("took $ms ms", ms < 1_500)
        assertTrue(all.count { it.kind == LocalMixKind.DAILY } == LocalMixes.MAX_DAILY)
    }

    @Test fun todayIsTheLocalDay() {
        val tehran = java.util.TimeZone.getTimeZone("Asia/Tehran")
        // 22:00 UTC is already the next day in Tehran (UTC+3:30).
        val t = 20_000L * LocalMixes.DAY_MS + 22 * 3_600_000L
        assertEquals(20_000L, LocalMixes.today(t, java.util.TimeZone.getTimeZone("UTC")))
        assertEquals(20_001L, LocalMixes.today(t, tehran))
    }
}
