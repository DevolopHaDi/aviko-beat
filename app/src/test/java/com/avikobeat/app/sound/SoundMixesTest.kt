package com.avikobeat.app.sound

import com.avikobeat.app.data.LocalMix
import com.avikobeat.app.data.LocalMixKind
import com.avikobeat.app.data.LocalMixes
import com.avikobeat.app.data.PlayStat
import com.avikobeat.app.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Random

// Mix quality (1.5.8, Myket): made-up libraries of four kinds of sound
// (slow sad ballads, dance pop, fast rock, calm piano) with known answers.
// Every mix must be big enough, hold together (songs of one kind), have no
// duplicates, cap each artist, flow smoothly and stay the same all day.
class SoundMixesTest {
    private val day = 20_000L

    enum class Kind { BALLAD, DANCE, ROCK, PIANO }

    private data class Lib(val songs: List<Song>, val profiles: Map<Long, SoundProfile>, val kindOf: Map<Long, Kind>)

    private fun profile(k: Kind, r: Random): SoundProfile {
        fun j(v: Float, s: Float) = v + (r.nextGaussian() * s).toFloat()
        return when (k) {
            Kind.BALLAD -> SoundProfile(j(70f, 5f), j(0.3f, 0.05f), j(-22f, 1.5f), j(18f, 2f), j(1100f, 120f), 0.2f, j(1.2f, 0.2f), j(-0.5f, 0.1f), 9)
            Kind.DANCE -> SoundProfile(j(124f, 3f), j(0.7f, 0.05f), j(-9f, 0.7f), j(8f, 1f), j(2300f, 120f), 0.6f, j(4.5f, 0.3f), j(0.6f, 0.1f), 0)
            Kind.ROCK -> SoundProfile(j(150f, 6f), j(0.5f, 0.05f), j(-8f, 0.7f), j(10f, 1f), j(2600f, 120f), 0.7f, j(5f, 0.3f), j(-0.5f, 0.1f), 4)
            Kind.PIANO -> SoundProfile(j(85f, 6f), j(0.25f, 0.05f), j(-20f, 1.5f), j(12f, 1.5f), j(1500f, 120f), 0.35f, j(2f, 0.3f), j(0.3f, 0.1f), 7)
        }
    }

    // 60 songs of each kind by 12 artists each (5 songs each); a few files
    // are the same song twice (same title and artist).
    private fun library(perKind: Int = 60, kinds: List<Kind> = Kind.values().toList(), seed: Long = 3): Lib {
        val r = Random(seed)
        val songs = ArrayList<Song>()
        val profiles = HashMap<Long, SoundProfile>()
        val kindOf = HashMap<Long, Kind>()
        var id = 1L
        for (k in kinds) {
            repeat(perKind) { i ->
                val artist = "${k.name.lowercase()} artist ${i % 12}"
                val genre = if (k == Kind.PIANO) "Piano" else ""
                val s = Song(id, "${k.name} song ${i / 12}-${i % 12}", artist, "Album $artist", id, durationMs = 200_000, genre = genre,
                    path = "/music/$artist/$id.mp3", dateAddedSec = 1_700_000_000L + id)
                songs += s
                profiles[id] = profile(k, r)
                kindOf[id] = k
                id++
            }
            // Two copies of an earlier song of this kind (same title and artist, other file).
            repeat(2) { c ->
                val orig = songs[songs.size - perKind + c]
                val s = orig.copy(id = id, path = orig.path.replace(".mp3", "-copy.mp3"))
                songs += s
                profiles[id] = profiles.getValue(orig.id)
                kindOf[id] = k
                id++
            }
        }
        return Lib(songs, profiles, kindOf)
    }

    private val lib = library()

    private fun dupKey(s: Song) = LocalMixes.normalize(s.title) + "|" + LocalMixes.artistKey(s)

    private fun checkBasics(m: LocalMix) {
        assertTrue("${m.id} has ${m.songs.size} songs", m.songs.size >= SoundMixes.MIN_SONGS)
        assertTrue("${m.id} too long", m.songs.size <= SoundMixes.MAX_SONGS)
        assertEquals("${m.id}: no song twice", m.songs.size, m.songs.map { it.id }.toSet().size)
        assertEquals("${m.id}: no duplicate file of one song", m.songs.size, m.songs.map(::dupKey).toSet().size)
        val perArtist = m.songs.groupingBy { LocalMixes.artistKey(it) }.eachCount()
        val cap = maxOf(2, (if (m.kind == LocalMixKind.DAILY) SoundMixes.DAILY_SIZE else SoundMixes.MAX_SONGS) * 15 / 100)
        perArtist.forEach { (a, n) -> assertTrue("${m.id}: $n songs by $a (cap $cap)", n <= cap) }
    }

    private fun purity(m: LocalMix, kinds: Map<Long, Kind>): Pair<Kind, Float> {
        val counts = m.songs.groupingBy { kinds.getValue(it.id) }.eachCount()
        val top = counts.maxBy { it.value }
        return top.key to top.value.toFloat() / m.songs.size
    }

    @Test fun everyMixIsBigEnoughWithoutDuplicatesAndArtistsCapped() {
        val mixes = SoundMixes.build(lib.songs, lib.profiles, emptyMap(), emptySet(), day)
        assertTrue("mixes are made", mixes.size >= 6)
        mixes.forEach(::checkBasics)
        assertEquals("ids unique", mixes.size, mixes.map { it.id }.toSet().size)
    }

    @Test fun dailyMixesAreClustersOfOneKindOfSound() {
        val daily = SoundMixes.daily(lib.songs, lib.profiles, emptyMap(), emptySet(), day)
        assertTrue("several daily mixes: ${daily.size}", daily.size >= 3)
        val kinds = HashSet<Kind>()
        for (m in daily) {
            val (k, p) = purity(m, lib.kindOf)
            assertTrue("${m.id} is ${(p * 100).toInt()} % $k", p >= 0.9f)
            kinds += k
            assertTrue(m.feel.isNotEmpty())
        }
        assertEquals("each daily mix a different sound", daily.size, kinds.size)
    }

    @Test fun moodMixesHoldTheRightSongs() {
        val mixes = SoundMixes.moodMixes(lib.songs, lib.profiles, day).associateBy { it.kind }
        fun only(kind: LocalMixKind, vararg allowed: Kind, min: Float = 1f) {
            val m = assertNotNullMix(mixes[kind], kind)
            val ok = m.songs.count { lib.kindOf.getValue(it.id) in allowed }.toFloat() / m.songs.size
            assertTrue("$kind: ${(ok * 100).toInt()} % of ${allowed.toList()}", ok >= min)
        }
        only(LocalMixKind.PARTY, Kind.DANCE)
        only(LocalMixKind.ENERGY, Kind.DANCE, Kind.ROCK)
        only(LocalMixKind.CALM, Kind.BALLAD, Kind.PIANO)
        only(LocalMixKind.MELANCHOLY, Kind.BALLAD)
        only(LocalMixKind.FOCUS, Kind.PIANO, min = 0.85f)
        only(LocalMixKind.UPBEAT, Kind.DANCE, Kind.ROCK)
        // Never a calm song in a loud mix or the other way round.
        mixes[LocalMixKind.ENERGY]!!.songs.forEach { assertTrue(lib.profiles.getValue(it.id).energy > 0.6f) }
        mixes[LocalMixKind.CALM]!!.songs.forEach { assertTrue(lib.profiles.getValue(it.id).energy < 0.45f) }
    }

    private fun assertNotNullMix(m: LocalMix?, kind: LocalMixKind): LocalMix {
        assertNotNull("$kind mix made", m)
        return m!!
    }

    @Test fun aSongIsInAtMostTwoMoodMixes() {
        val mixes = SoundMixes.moodMixes(lib.songs, lib.profiles, day)
        val count = mixes.flatMap { m -> m.songs.map { it.id } }.groupingBy { it }.eachCount()
        count.forEach { (id, n) -> assertTrue("song $id in $n mixes", n <= SoundMixes.MAX_MIXES_PER_SONG) }
    }

    @Test fun mixesHoldTogetherBetterThanRandomSongs() {
        val r = Random(5)
        val randomSpread = (0 until 20).map { SoundMixes.spread(lib.songs.shuffled(r).take(30), lib.profiles) }.average().toFloat()
        val mixes = SoundMixes.build(lib.songs, lib.profiles, emptyMap(), emptySet(), day)
        for (m in mixes) {
            val s = SoundMixes.spread(m.songs, lib.profiles)
            assertTrue("${m.id} spread $s vs random $randomSpread", s < randomSpread * 0.75f)
        }
    }

    @Test fun orderFlowsSmoothlyAndArtistsDoNotRepeatBackToBack() {
        val mixes = SoundMixes.build(lib.songs, lib.profiles, emptyMap(), emptySet(), day)
        val r = Random(9)
        for (m in mixes) {
            val smooth = SoundMixes.roughness(m.songs, lib.profiles)
            val shuffled = (0 until 10).map { SoundMixes.roughness(m.songs.shuffled(r), lib.profiles) }.average().toFloat()
            assertTrue("${m.id}: $smooth vs shuffled $shuffled", smooth < shuffled)
            val repeats = m.songs.zipWithNext().count { (a, b) -> LocalMixes.artistKey(a) == LocalMixes.artistKey(b) }
            assertTrue("${m.id}: $repeats artist repeats in a row", repeats <= 1)
        }
    }

    @Test fun sameAllDayNewTheNextDay() {
        val a = SoundMixes.build(lib.songs, lib.profiles, emptyMap(), emptySet(), day)
        val b = SoundMixes.build(lib.songs, lib.profiles, emptyMap(), emptySet(), day)
        assertEquals(a, b)
        val c = SoundMixes.build(lib.songs, lib.profiles, emptyMap(), emptySet(), day + 1)
        val d1 = a.filter { it.kind == LocalMixKind.DAILY }.map { m -> m.songs.map { it.id }.toSet() }
        val d2 = c.filter { it.kind == LocalMixKind.DAILY }.map { m -> m.songs.map { it.id }.toSet() }
        assertNotEquals("a new day brings other songs into the daily mixes", d1, d2)
    }

    @Test fun lovedSongsComeFirstInTheDailyMixes() {
        val dance = lib.songs.filter { lib.kindOf[it.id] == Kind.DANCE }.take(12)
        val stats = dance.associate { it.id to PlayStat(it.id, 20, 0) }
        val daily = SoundMixes.daily(lib.songs, lib.profiles, stats, emptySet(), day)
        val m = daily.first()
        assertEquals("the most played kind first", Kind.DANCE, purity(m, lib.kindOf).first)
        assertTrue("played songs are in it", m.songs.count { it.id in stats } >= 6)
    }

    @Test fun tooFewMeasuredSongsMakeNoSoundMixes() {
        val few = lib.profiles.entries.take(SoundMixes.MIN_ANALYZED - 1).associate { it.key to it.value }
        assertTrue(SoundMixes.build(lib.songs, few, emptyMap(), emptySet(), day).isEmpty())
        // LocalMixes then keeps its tag-made mixes (no sound kinds).
        val tagOnly = LocalMixes.build(lib.songs, emptyMap(), emptySet(), day, day * LocalMixes.DAY_MS, sound = few)
        assertTrue(tagOnly.isNotEmpty())
        assertTrue(tagOnly.none { it.kind in setOf(LocalMixKind.PARTY, LocalMixKind.FOCUS, LocalMixKind.NIGHT, LocalMixKind.MELANCHOLY, LocalMixKind.UPBEAT) })
    }

    @Test fun localMixesUseTheSoundWhenMeasured() {
        val all = LocalMixes.build(lib.songs, emptyMap(), emptySet(), day, day * LocalMixes.DAY_MS, sound = lib.profiles)
        assertTrue(all.any { it.kind == LocalMixKind.PARTY })
        val daily = all.filter { it.kind == LocalMixKind.DAILY }
        assertTrue(daily.isNotEmpty() && daily.all { it.feel.isNotEmpty() })
        assertEquals("one mix per id", all.size, all.map { it.id }.toSet().size)
    }

    @Test fun aLoudLibraryGetsNoCalmMixAndAQuietOneNoEnergyMix() {
        val loud = library(kinds = listOf(Kind.DANCE, Kind.ROCK))
        val loudMixes = SoundMixes.moodMixes(loud.songs, loud.profiles, day).map { it.kind }
        assertFalse(LocalMixKind.CALM in loudMixes)
        assertFalse(LocalMixKind.MELANCHOLY in loudMixes)
        val quiet = library(kinds = listOf(Kind.BALLAD, Kind.PIANO))
        val quietMixes = SoundMixes.moodMixes(quiet.songs, quiet.profiles, day).map { it.kind }
        assertFalse(LocalMixKind.ENERGY in quietMixes)
        assertFalse(LocalMixKind.PARTY in quietMixes)
    }

    @Test fun structurelessLibraryStillObeysTheRules() {
        val r = Random(11)
        val songs = (1L..200L).map { Song(it, "t$it", "a${it % 25}", "x", it, durationMs = 200_000) }
        val profiles = songs.associate {
            it.id to SoundProfile(60f + r.nextFloat() * 120f, r.nextFloat(), -35f + r.nextFloat() * 28f, r.nextFloat() * 30f,
                600f + r.nextFloat() * 2500f, r.nextFloat(), r.nextFloat() * 6f, r.nextFloat() * 2f - 1f, r.nextInt(12))
        }
        SoundMixes.build(songs, profiles, emptyMap(), emptySet(), day).forEach(::checkBasics)
    }

    @Test fun radioOfSimilarSongs() {
        val seed = lib.songs.first { lib.kindOf[it.id] == Kind.ROCK }
        val radio = SoundMixes.radio(seed, lib.songs, lib.profiles)!!
        assertEquals(seed, radio.songs.first())
        assertEquals(LocalMixKind.RADIO, radio.kind)
        assertTrue(radio.songs.size in SoundMixes.MIN_SONGS..SoundMixes.RADIO_SIZE)
        val same = radio.songs.drop(1).count { lib.kindOf[it.id] == Kind.ROCK }.toFloat() / (radio.songs.size - 1)
        assertTrue("radio sounds like its song: ${(same * 100).toInt()} %", same >= 0.9f)
        assertEquals(radio.songs.size, radio.songs.map(::dupKey).toSet().size)
        val perArtist = radio.songs.groupingBy { LocalMixes.artistKey(it) }.eachCount()
        perArtist.forEach { (a, n) -> assertTrue("$a $n", n <= if (a == LocalMixes.artistKey(seed)) 4 else 3) }
    }

    @Test fun radioWithoutMeasuresUsesGenreArtistAndFolder() {
        val piano = lib.songs.first { it.genre == "Piano" }
        val radio = SoundMixes.radio(piano, lib.songs, emptyMap())!!
        assertTrue(radio.songs.all { it.genre == "Piano" })
        val lone = Song(9999, "alone", "nobody", "x", 9999, durationMs = 1000)
        assertNull("nothing similar: no radio", SoundMixes.radio(lone, lib.songs + lone, emptyMap()))
    }

    @Test fun clustersChooseTheGroupsThatStandApart() {
        val pts = lib.songs.map { SoundMixes.vector(lib.profiles.getValue(it.id)) }
        val (k, a) = SoundMixes.clusters(pts, 4)
        assertEquals(4, k)
        // Each group holds one kind only.
        lib.songs.indices.groupBy { a[it] }.values.forEach { g -> assertEquals(1, g.map { lib.kindOf[lib.songs[it].id] }.toSet().size) }
        // Noise: no groups at all.
        val r = Random(4)
        val noise = (0 until 200).map { FloatArray(6) { r.nextFloat() } }
        assertEquals(1, SoundMixes.clusters(noise, 4).first)
    }

    // A big library (5,000 songs, 1.5.8 audit): all mixes and a radio in
    // well under the time a phone can spare on Dispatchers.Default (the JVM
    // here is several times faster than a Galaxy A04, hence the margin).
    @Test fun fiveThousandSongsAreQuick() {
        val big = library(perKind = 1250, seed = 21)
        LocalMixes.build(big.songs, emptyMap(), emptySet(), day, day * LocalMixes.DAY_MS, sound = big.profiles) // warm up
        val t0 = System.nanoTime()
        val mixes = LocalMixes.build(big.songs, emptyMap(), emptySet(), day, day * LocalMixes.DAY_MS, sound = big.profiles)
        val radio = SoundMixes.radio(big.songs[10], big.songs, big.profiles)
        val ms = (System.nanoTime() - t0) / 1_000_000
        assertTrue("took $ms ms", ms < 2_500)
        assertTrue(mixes.size >= 8)
        assertNotNull(radio)
        mixes.filter { it.kind != LocalMixKind.DAILY || it.feel.isNotEmpty() }.forEach { if (it.id.startsWith("sound-") || it.feel.isNotEmpty()) checkBasics(it) }
    }

    @Test fun feelNames() {
        assertEquals(SoundMixes.Feel.UPBEAT, SoundMixes.feelOf(0.8f, 0.8f))
        assertEquals(SoundMixes.Feel.INTENSE, SoundMixes.feelOf(0.8f, 0.2f))
        assertEquals(SoundMixes.Feel.WISTFUL, SoundMixes.feelOf(0.1f, 0.1f))
        assertEquals(SoundMixes.Feel.WARM, SoundMixes.feelOf(0.2f, 0.7f))
    }
}
