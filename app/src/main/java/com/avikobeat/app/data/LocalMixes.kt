package com.avikobeat.app.data

import androidx.compose.runtime.Immutable

// Automatic mixes made only from the songs on the phone (1.5.7). Offline,
// no network, nothing leaves the phone: they read the library (MediaStore),
// the play counts and the likes kept on the phone. The same day gives the
// same mixes (the order is seeded by the day), so they change once a day.
//
// Cheap on purpose (a Galaxy A04 with a few thousand songs): a few passes
// over the list, no audio decoding.
enum class LocalMixKind {
    DAILY, ON_REPEAT, MOST_PLAYED, RECENTLY_ADDED, FORGOTTEN, LIKED, UNHEARD, GENRE, DECADE, CALM, ENERGY, FOLDER,
    // 1.5.8, from the measured sound (sound/SoundMixes).
    PARTY, FOCUS, NIGHT, UPBEAT, MELANCHOLY, RADIO,
}

@Immutable
data class LocalMix(
    // Stable within a day, used for navigation: "daily-1", "genre-pop".
    val id: String,
    val kind: LocalMixKind,
    // What names it: the daily mix number (1..), a genre, a decade (1990),
    // a folder name; empty for the fixed ones.
    val label: String,
    // A few artists of the mix, for the line under the title.
    val artists: List<String>,
    val songs: List<Song>,
    // Daily mixes made from the sound: what the mix sounds like
    // (SoundMixes.Feel name), shown in its name; empty otherwise.
    val feel: String = "",
)

object LocalMixes {
    const val MIN_SONGS = 6
    const val MAX_SONGS = 50
    const val DAILY_SIZE = 30
    const val MAX_DAILY = 4
    const val MAX_GENRES = 4
    const val MAX_DECADES = 3
    const val DAY_MS = 86_400_000L
    const val RECENT_DAYS = 30
    const val FORGOTTEN_DAYS = 45
    const val REPEAT_DAYS = 14

    // The local day number (days since 1970 in the phone's zone).
    fun today(nowMs: Long = System.currentTimeMillis(), zone: java.util.TimeZone = java.util.TimeZone.getDefault()): Long =
        Math.floorDiv(nowMs + zone.getOffset(nowMs), DAY_MS)

    fun build(
        songs: List<Song>,
        stats: Map<Long, PlayStat>,
        liked: Set<Long>,
        day: Long,
        nowMs: Long,
        // The measured sound of the songs (1.5.8): when enough songs are
        // measured, the daily, calm and energy mixes come from the sound,
        // with party, focus, night, feel-good and wistful mixes beside them.
        sound: Map<Long, com.avikobeat.app.sound.SoundProfile> = emptyMap(),
    ): List<LocalMix> {
        if (songs.isEmpty()) return emptyList()
        val fromSound = com.avikobeat.app.sound.SoundMixes.build(songs, sound, stats, liked, day)
        if (fromSound.isNotEmpty()) return withSound(songs, stats, liked, day, nowMs, fromSound)
        val out = ArrayList<LocalMix>()
        out += daily(songs, stats, liked, day)
        onRepeat(songs, stats, nowMs)?.let { out += it }
        mostPlayed(songs, stats)?.let { out += it }
        recentlyAdded(songs, nowMs)?.let { out += it }
        forgotten(songs, stats, liked, nowMs, day)?.let { out += it }
        likedMix(songs, liked, day)?.let { out += it }
        calm(songs, day)?.let { out += it }
        energy(songs, day)?.let { out += it }
        out += genres(songs, day)
        out += decades(songs, day)
        unheard(songs, stats, day)?.let { out += it }
        if (out.none { it.kind == LocalMixKind.GENRE }) out += folders(songs, day)
        return out
    }

    // The sound-made mixes in place of the tag-made daily / calm / energy
    // ones; the history and file mixes stay as they are.
    private fun withSound(songs: List<Song>, stats: Map<Long, PlayStat>, liked: Set<Long>, day: Long, nowMs: Long, sound: List<LocalMix>): List<LocalMix> {
        val out = ArrayList<LocalMix>()
        val daily = sound.filter { it.kind == LocalMixKind.DAILY }
        out += daily.ifEmpty { daily(songs, stats, liked, day) }
        onRepeat(songs, stats, nowMs)?.let { out += it }
        mostPlayed(songs, stats)?.let { out += it }
        out += sound.filter { it.kind != LocalMixKind.DAILY }
        recentlyAdded(songs, nowMs)?.let { out += it }
        forgotten(songs, stats, liked, nowMs, day)?.let { out += it }
        likedMix(songs, liked, day)?.let { out += it }
        out += genres(songs, day)
        out += decades(songs, day)
        unheard(songs, stats, day)?.let { out += it }
        if (out.none { it.kind == LocalMixKind.GENRE }) out += folders(songs, day)
        return out
    }

    // ---- the daily mixes ----

    // A few mixes a day, each around one artist the person likes or plays,
    // filled with artists that share its genre or folder. Seeds turn each
    // day among the top artists, so the mixes change from day to day.
    fun daily(songs: List<Song>, stats: Map<Long, PlayStat>, liked: Set<Long>, day: Long): List<LocalMix> {
        val byArtist = songs.groupBy { artistKey(it) }.filterKeys { it.isNotEmpty() }
        if (songs.size < MIN_SONGS) return emptyList()
        // How much the person cares for each artist: plays, likes, and a
        // little for the size of the collection.
        val score = HashMap<String, Double>()
        for ((a, list) in byArtist) {
            var s = 0.0
            for (x in list) {
                s += (stats[x.id]?.playCount ?: 0).toDouble()
                if (x.id in liked) s += 5.0
            }
            score[a] = s + list.size * 0.5
        }
        val ranked = score.entries.sortedWith(compareByDescending<Map.Entry<String, Double>> { it.value }.thenBy { it.key }).map { it.key }
        if (ranked.isEmpty()) return listOf(single(songs, day, 1))
        // Top artists, turned by the day; seeds whose mix would be too
        // small are skipped.
        val pool = ranked.take(12)
        val start = Math.floorMod(day, pool.size.toLong()).toInt()
        val seeds = (pool.indices).map { pool[(start + it) % pool.size] }
        val genreOf = songs.groupBy { genreKey(it) }
        val folderOf = songs.groupBy { folderKey(it) }
        val used = HashSet<String>()
        val mixes = ArrayList<LocalMix>()
        for (seed in seeds) {
            if (mixes.size >= MAX_DAILY) break
            if (seed in used) continue
            val own = byArtist[seed].orEmpty()
            val genres = own.map { genreKey(it) }.filter { it.isNotEmpty() }.toSet()
            val folders = own.map { folderKey(it) }.filter { it.isNotEmpty() }.toSet()
            val near = LinkedHashSet<Song>()
            genres.forEach { g -> genreOf[g]?.let { near += it } }
            folders.forEach { f -> folderOf[f]?.let { near += it } }
            near.removeAll(own.toSet())
            val rng = java.util.Random(day * 31 + seed.hashCode())
            val pick = ArrayList<Song>()
            pick += own.shuffled(rng).take(DAILY_SIZE / 2)
            pick += near.shuffled(rng).take(DAILY_SIZE - pick.size)
            if (pick.size < DAILY_SIZE) pick += own.filter { it !in pick }.shuffled(rng).take(DAILY_SIZE - pick.size)
            if (pick.size < MIN_SONGS) continue
            used += seed
            // Artists whose songs are mostly in this mix lead no other daily mix.
            pick.groupBy { artistKey(it) }.forEach { (a, l) -> if (l.size >= 3) used += a }
            val ordered = spread(pick.shuffled(rng))
            mixes += LocalMix("daily-${mixes.size + 1}", LocalMixKind.DAILY, (mixes.size + 1).toString(), topArtists(ordered), ordered)
        }
        if (mixes.isEmpty()) mixes += single(songs, day, 1)
        return mixes
    }

    // One daily mix of the whole library, when it is too small to cluster.
    private fun single(songs: List<Song>, day: Long, n: Int): LocalMix {
        val ordered = spread(songs.shuffled(java.util.Random(day)).take(DAILY_SIZE))
        return LocalMix("daily-$n", LocalMixKind.DAILY, n.toString(), topArtists(ordered), ordered)
    }

    // ---- from the listening history ----

    fun mostPlayed(songs: List<Song>, stats: Map<Long, PlayStat>): LocalMix? {
        val list = songs.filter { (stats[it.id]?.playCount ?: 0) >= 2 }
            .sortedWith(compareByDescending<Song> { stats[it.id]?.playCount ?: 0 }.thenByDescending { stats[it.id]?.lastPlayedMs ?: 0 })
            .take(MAX_SONGS)
        return mix("most", LocalMixKind.MOST_PLAYED, "", list)
    }

    // Played again and again in the last two weeks.
    fun onRepeat(songs: List<Song>, stats: Map<Long, PlayStat>, nowMs: Long): LocalMix? {
        val since = nowMs - REPEAT_DAYS * DAY_MS
        val list = songs.filter { s -> stats[s.id]?.let { it.playCount >= 3 && it.lastPlayedMs >= since } == true }
            .sortedWith(compareByDescending<Song> { stats[it.id]?.playCount ?: 0 }.thenByDescending { stats[it.id]?.lastPlayedMs ?: 0 })
            .take(MAX_SONGS)
        return mix("repeat", LocalMixKind.ON_REPEAT, "", list)
    }

    // Songs the person played a lot or liked, not heard for a while.
    fun forgotten(songs: List<Song>, stats: Map<Long, PlayStat>, liked: Set<Long>, nowMs: Long, day: Long): LocalMix? {
        val before = nowMs - FORGOTTEN_DAYS * DAY_MS
        val list = songs.filter { s ->
            val st = stats[s.id]
            val loved = (st?.playCount ?: 0) >= 3 || s.id in liked
            loved && st != null && st.lastPlayedMs in 1 until before
        }.sortedByDescending { stats[it.id]?.playCount ?: 0 }.take(MAX_SONGS)
        return mix("forgotten", LocalMixKind.FORGOTTEN, "", spread(list.shuffled(java.util.Random(day + 7))))
    }

    fun likedMix(songs: List<Song>, liked: Set<Long>, day: Long): LocalMix? {
        val list = songs.filter { it.id in liked }
        return mix("liked", LocalMixKind.LIKED, "", spread(list.shuffled(java.util.Random(day + 11)).take(MAX_SONGS * 2)))
    }

    // Never played on this phone, a new handful each day.
    fun unheard(songs: List<Song>, stats: Map<Long, PlayStat>, day: Long): LocalMix? {
        val list = songs.filter { (stats[it.id]?.playCount ?: 0) == 0 }
        if (list.size == songs.size && stats.isEmpty()) return null // nothing played yet: the daily mixes are enough
        return mix("unheard", LocalMixKind.UNHEARD, "", spread(list.shuffled(java.util.Random(day + 13)).take(DAILY_SIZE)))
    }

    // ---- from the files ----

    // Added to the phone in the last month (newest first); the 30 newest
    // when nothing is that new.
    fun recentlyAdded(songs: List<Song>, nowMs: Long): LocalMix? {
        val sorted = songs.filter { it.dateAddedSec > 0 }.sortedByDescending { it.dateAddedSec }
        val since = nowMs / 1000 - RECENT_DAYS * 86_400L
        val fresh = sorted.filter { it.dateAddedSec >= since }
        val list = (if (fresh.size >= MIN_SONGS) fresh else sorted.take(DAILY_SIZE)).take(MAX_SONGS)
        return mix("added", LocalMixKind.RECENTLY_ADDED, "", list)
    }

    fun genres(songs: List<Song>, day: Long): List<LocalMix> =
        songs.groupBy { genreKey(it) }.filterKeys { it.isNotEmpty() }
            .entries.filter { it.value.size >= MIN_SONGS }
            .sortedWith(compareByDescending<Map.Entry<String, List<Song>>> { it.value.size }.thenBy { it.key })
            .take(MAX_GENRES)
            .mapNotNull { (k, list) ->
                val label = list.groupingBy { it.genre.trim() }.eachCount().maxByOrNull { it.value }?.key ?: k
                mix("genre-$k", LocalMixKind.GENRE, label, spread(list.shuffled(java.util.Random(day + k.hashCode())).take(MAX_SONGS)))
            }

    fun decades(songs: List<Song>, day: Long): List<LocalMix> {
        val by = songs.filter { it.year in 1900..2100 }.groupBy { it.year / 10 * 10 }
        if (by.size < 2) return emptyList() // one decade only says nothing
        return by.entries.filter { it.value.size >= MIN_SONGS }
            .sortedWith(compareByDescending<Map.Entry<Int, List<Song>>> { it.value.size }.thenBy { it.key })
            .take(MAX_DECADES)
            .sortedByDescending { it.key }
            .mapNotNull { (d, list) -> mix("decade-$d", LocalMixKind.DECADE, d.toString(), spread(list.shuffled(java.util.Random(day + d)).take(MAX_SONGS))) }
    }

    // The folder songs sit in, for libraries without genre tags.
    fun folders(songs: List<Song>, day: Long): List<LocalMix> =
        songs.groupBy { folderKey(it) }.filterKeys { it.isNotEmpty() }
            .entries.filter { it.value.size >= MIN_SONGS }
            .let { e -> if (e.size < 2) emptyList() else e }
            .sortedWith(compareByDescending<Map.Entry<String, List<Song>>> { it.value.size }.thenBy { it.key })
            .take(MAX_GENRES)
            .mapNotNull { (k, list) ->
                val name = list.first().path.substringBeforeLast('/').substringAfterLast('/')
                mix("folder-${k.hashCode()}", LocalMixKind.FOLDER, name, spread(list.shuffled(java.util.Random(day + k.hashCode())).take(MAX_SONGS)))
            }

    // ---- mood and tempo from the tags ----

    // Calm or energetic, read from genre words only (no decoding). Words in
    // English and Persian; a song with no genre is in neither.
    private val CALM = listOf("ambient", "classical", "chill", "acoustic", "piano", "jazz", "lofi", "lo-fi", "new age", "instrumental", "soundtrack", "folk", "سنتی", "بی کلام", "بیکلام", "آرام", "کلاسیک", "تلفیقی")
    private val ENERGY = listOf("dance", "electronic", "edm", "house", "techno", "rock", "metal", "hip hop", "hip-hop", "rap", "trap", "drum", "dubstep", "workout", "رپ", "راک", "شاد", "مجلسی", "رقص", "الکترونیک")

    fun moodOf(song: Song): LocalMixKind? {
        val g = normalize(song.genre)
        if (g.isEmpty()) return null
        val calm = CALM.any { g.contains(normalize(it)) }
        val energy = ENERGY.any { g.contains(normalize(it)) }
        return when {
            calm && !energy -> LocalMixKind.CALM
            energy && !calm -> LocalMixKind.ENERGY
            else -> null
        }
    }

    fun calm(songs: List<Song>, day: Long): LocalMix? =
        mix("calm", LocalMixKind.CALM, "", spread(songs.filter { moodOf(it) == LocalMixKind.CALM }.shuffled(java.util.Random(day + 17)).take(MAX_SONGS)))

    fun energy(songs: List<Song>, day: Long): LocalMix? =
        mix("energy", LocalMixKind.ENERGY, "", spread(songs.filter { moodOf(it) == LocalMixKind.ENERGY }.shuffled(java.util.Random(day + 19)).take(MAX_SONGS)))

    // ---- helpers ----

    private fun mix(id: String, kind: LocalMixKind, label: String, list: List<Song>): LocalMix? =
        if (list.size < MIN_SONGS) null else LocalMix(id, kind, label, topArtists(list), list)

    // The same artist never twice in a row when it can be helped.
    fun spread(list: List<Song>): List<Song> {
        if (list.size < 3) return list
        val left = list.toMutableList()
        val out = ArrayList<Song>(list.size)
        while (left.isNotEmpty()) {
            val last = out.lastOrNull()?.let { artistKey(it) }
            val i = left.indexOfFirst { artistKey(it) != last }.let { if (it < 0) 0 else it }
            out += left.removeAt(i)
        }
        return out
    }

    fun topArtists(list: List<Song>, n: Int = 3): List<String> =
        list.filter { !LibraryGrouping.isUnknown(it.artist) }
            .groupingBy { it.artist.trim() }.eachCount()
            .entries.sortedWith(compareByDescending<Map.Entry<String, Int>> { it.value }.thenBy { it.key })
            .take(n).map { it.key }

    fun normalize(s: String): String =
        s.replace('ي', 'ی').replace('ك', 'ک').replace('\u200c', ' ').lowercase().trim()

    fun artistKey(s: Song): String = if (LibraryGrouping.isUnknown(s.artist)) "" else normalize(s.artist)
    fun genreKey(s: Song): String = normalize(s.genre).takeIf { it.isNotEmpty() && it != "unknown" && it != "<unknown>" && it != "other" } ?: ""
    fun folderKey(s: Song): String = s.path.substringBeforeLast('/', "").let { if (it.isEmpty()) "" else normalize(it) }
}
