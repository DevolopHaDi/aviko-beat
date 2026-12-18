package com.avikobeat.app.sound

import com.avikobeat.app.data.LocalMix
import com.avikobeat.app.data.LocalMixKind
import com.avikobeat.app.data.LocalMixes
import com.avikobeat.app.data.PlayStat
import com.avikobeat.app.data.Song
import kotlin.math.ln

// Mixes made from what the songs actually sound like (1.5.8, Myket): the
// SoundProfile measured on the phone, with the tags, plays and likes. Pure
// Kotlin, deterministic for a day, tested with made-up libraries.
//
// Quality rules, so no mix is nonsense:
//  - a mix needs MIN_SONGS that really fit (absolute limits, and for the
//    calm/energy ends also the library's own lower/upper part), otherwise it
//    is not made at all;
//  - coherence: songs far from the mix's own middle (in sound) are dropped,
//    and a mix whose songs are still too spread out is dropped;
//  - no duplicates (the same title and artist in two files), at most
//    a few songs per artist, a song in at most MAX_MIXES_PER_SONG mood mixes;
//  - smooth order: each next song is the nearest in tempo / energy / mood
//    that is not by the same artist as the last one;
//  - names say what the mix sounds like (Persian and English strings).
// Songs not measured (yet, or that could not be decoded) count only through
// their tags (LocalMixes.moodOf) for the calm and energy mixes.
object SoundMixes {
    const val MIN_SONGS = 8
    const val MAX_SONGS = 40
    const val DAILY_SIZE = 30
    const val MIN_ANALYZED = 24
    const val MAX_MIXES_PER_SONG = 2
    const val COHERENCE = 2.4f
    const val RADIO_SIZE = 30
    const val MIN_SILHOUETTE = 0.25f

    // Daily-mix descriptors (what its cluster sounds like).
    enum class Feel { UPBEAT, INTENSE, BRIGHT, MELLOW, WARM, WISTFUL }

    fun feelOf(energy: Float, valence: Float): Feel = when {
        energy >= 0.6f -> if (valence >= 0.5f) Feel.UPBEAT else Feel.INTENSE
        energy >= 0.38f -> if (valence >= 0.5f) Feel.BRIGHT else Feel.MELLOW
        else -> if (valence >= 0.5f) Feel.WARM else Feel.WISTFUL
    }

    private class Kind(val kind: LocalMixKind, val id: String, val calmEnd: Boolean, val fit: (SoundProfile, Song) -> Float?)

    private val INSTRUMENTAL = listOf("instrumental", "piano", "ambient", "lofi", "lo-fi", "classical", "soundtrack", "بی کلام", "بیکلام", "پیانو")

    private fun words(s: Song) = LocalMixes.normalize(s.genre + " " + s.title)

    // What each mood mix wants; null = does not belong. Higher fits better.
    private val KINDS = listOf(
        Kind(LocalMixKind.PARTY, "sound-party", false) { p, _ ->
            if (p.energy >= 0.55f && p.valence >= 0.55f && p.danceability >= 0.5f && p.bpm in 92f..138f) p.danceability + p.valence * 0.5f else null
        },
        Kind(LocalMixKind.FOCUS, "sound-focus", true) { p, s ->
            val instrumental = INSTRUMENTAL.any { words(s).contains(LocalMixes.normalize(it)) }
            if (p.energy in 0.18f..0.55f && p.dynamicDb <= 20f && p.onsetRate <= 3.6f && p.valence in 0.28f..0.85f) {
                (1f - kotlin.math.abs(p.energy - 0.36f) * 2f) + (1f - p.dynamicDb / 20f) * 0.4f + (if (instrumental) 0.6f else 0f)
            } else null
        },
        Kind(LocalMixKind.NIGHT, "sound-night", true) { p, _ ->
            if (p.energy in 0.12f..0.5f && p.centroidHz <= 1900f && p.valence <= 0.62f && p.bpm in 60f..118f) (1f - p.valence) * 0.6f + (1f - p.centroidHz / 1900f) * 0.6f else null
        },
        Kind(LocalMixKind.UPBEAT, "sound-upbeat", false) { p, _ ->
            if (p.valence >= 0.64f && p.energy >= 0.4f) p.valence + p.energy * 0.3f else null
        },
        Kind(LocalMixKind.MELANCHOLY, "sound-wistful", true) { p, _ ->
            if (p.valence <= 0.38f && p.energy <= 0.52f && p.majorness < 0f) (1f - p.valence) + (0.52f - p.energy) else null
        },
        Kind(LocalMixKind.ENERGY, "sound-energy", false) { p, _ ->
            val tempoOk = p.bpm in 108f..186f || (p.bpm in 54f..93f && p.beatClarity >= 0.35f)
            if (p.energy >= 0.6f && tempoOk && p.beatClarity >= 0.15f) p.energy + p.beatClarity * 0.3f else null
        },
        Kind(LocalMixKind.CALM, "sound-calm", true) { p, _ ->
            if (p.energy <= 0.4f && p.loudnessDb <= -14f) (0.4f - p.energy) * 2f + (if (p.bpm < 100f) 0.2f else 0f) else null
        },
    )

    // Mood mixes and daily mixes from the sound. Empty when too few songs are
    // measured: LocalMixes then keeps its tag-only mixes.
    fun build(songs: List<Song>, profiles: Map<Long, SoundProfile>, stats: Map<Long, PlayStat>, liked: Set<Long>, day: Long): List<LocalMix> {
        val measured = songs.filter { it.id in profiles }
        if (measured.size < MIN_ANALYZED) return emptyList()
        val out = ArrayList<LocalMix>()
        out += daily(measured, profiles, stats, liked, day)
        out += moodMixes(songs, profiles, day)
        return out
    }

    fun moodMixes(songs: List<Song>, profiles: Map<Long, SoundProfile>, day: Long): List<LocalMix> {
        val measured = songs.filter { it.id in profiles }
        if (measured.size < MIN_ANALYZED) return emptyList()
        val energies = measured.map { profiles.getValue(it.id).energy }.sorted()
        // The library's own lower and upper parts: a library of loud pop
        // makes no "calm" mix out of its least loud songs, nor a quiet one an
        // "energy" mix.
        val lowCut = energies[(energies.size * 0.4).toInt().coerceAtMost(energies.lastIndex)]
        val highCut = energies[(energies.size * 0.6).toInt().coerceAtMost(energies.lastIndex)]
        val used = HashMap<Long, Int>()
        val out = ArrayList<LocalMix>()
        for (k in KINDS) {
            val cands = ArrayList<Pair<Song, Float>>()
            for (s in measured) {
                val p = profiles.getValue(s.id)
                if (k.kind == LocalMixKind.CALM && p.energy > lowCut) continue
                if (k.kind == LocalMixKind.ENERGY && p.energy < highCut) continue
                val f = k.fit(p, s) ?: continue
                if ((used[s.id] ?: 0) >= MAX_MIXES_PER_SONG) continue
                cands += s to f
            }
            // Not measured (not yet, or not decodable): the tags say calm or energy.
            if (k.kind == LocalMixKind.CALM || k.kind == LocalMixKind.ENERGY) {
                for (s in songs) if (s.id !in profiles && LocalMixes.moodOf(s) == k.kind) cands += s to 0.05f
            }
            val rng = java.util.Random(day * 131 + k.id.hashCode())
            val picked = pick(cands.sortedWith(compareByDescending<Pair<Song, Float>> { it.second }.thenBy { it.first.id }), rng, MAX_SONGS)
            val kept = coherent(picked, profiles) ?: continue
            kept.forEach { used[it.id] = (used[it.id] ?: 0) + 1 }
            out += LocalMix(k.id, k.kind, "", LocalMixes.topArtists(kept), smooth(kept, profiles, startCalm = k.calmEnd))
        }
        return out
    }

    // Best fits first, a little shuffled by the day among near-equal fits,
    // no duplicates, at most a few per artist.
    private fun pick(sorted: List<Pair<Song, Float>>, rng: java.util.Random, max: Int): List<Song> {
        if (sorted.isEmpty()) return emptyList()
        // Take the best 2x, then a day-seeded sample keeps the top heavy.
        val pool = sorted.take(max * 2).map { (s, f) -> s to (f + rng.nextFloat() * 0.15f) }.sortedByDescending { it.second }
        val perArtist = HashMap<String, Int>()
        val cap = maxOf(2, max * 15 / 100)
        val seen = HashSet<String>()
        val out = ArrayList<Song>()
        for ((s, _) in pool) {
            if (out.size >= max) break
            val dup = LocalMixes.normalize(s.title) + "|" + LocalMixes.artistKey(s)
            if (!seen.add(dup)) continue
            val a = LocalMixes.artistKey(s)
            if (a.isNotEmpty() && (perArtist[a] ?: 0) >= cap) continue
            if (a.isNotEmpty()) perArtist[a] = (perArtist[a] ?: 0) + 1
            out += s
        }
        return out
    }

    // Drops songs far from the mix's middle; null when what is left is too
    // few or still too spread out. Songs without a profile (tags only) stay.
    fun coherent(list: List<Song>, profiles: Map<Long, SoundProfile>): List<Song>? {
        if (list.size < MIN_SONGS) return null
        val ps = list.mapNotNull { profiles[it.id] }
        if (ps.size < MIN_SONGS / 2) return if (list.size >= MIN_SONGS) list else null
        val mid = medoid(ps)
        val kept = list.filter { s -> profiles[s.id]?.let { SoundAnalysis.distance(it, mid) <= COHERENCE } ?: true }
        if (kept.size < MIN_SONGS) return null
        val spread = kept.mapNotNull { profiles[it.id] }.map { SoundAnalysis.distance(it, mid) }.average()
        return if (spread <= COHERENCE * 0.75) kept else null
    }

    // The profile with the smallest total distance to the others.
    private fun medoid(ps: List<SoundProfile>): SoundProfile {
        val sample = if (ps.size > 60) ps.filterIndexed { i, _ -> i % (ps.size / 60 + 1) == 0 } else ps
        return sample.minBy { a -> sample.sumOf { b -> SoundAnalysis.distance(a, b).toDouble() } }
    }

    // Nearest neighbour order (tempo, energy, mood), never the same artist
    // twice in a row when another song is close enough. Calm-end mixes start
    // from their quietest song, the others build up from their mildest.
    fun smooth(list: List<Song>, profiles: Map<Long, SoundProfile>, startCalm: Boolean = true): List<Song> {
        if (list.size < 3) return list
        val left = list.toMutableList()
        val withP = left.filter { it.id in profiles }
        // Calm-end mixes start from the quietest song; the others start from
        // their mildest too and build up from there.
        val first = withP.minByOrNull { profiles.getValue(it.id).energy * (if (startCalm) 1f else 0.8f) } ?: left.first()
        val out = ArrayList<Song>(list.size)
        out += first
        left.remove(first)
        while (left.isNotEmpty()) {
            val last = out.last()
            val lp = profiles[last.id]
            val la = LocalMixes.artistKey(last)
            fun d(s: Song): Float {
                val p = profiles[s.id] ?: return 5f
                return if (lp == null) 5f else SoundAnalysis.distance(lp, p)
            }
            val best = left.minBy { d(it) }
            val other = left.filter { LocalMixes.artistKey(it) != la || la.isEmpty() }.minByOrNull { d(it) }
            val next = if (other != null && (LocalMixes.artistKey(best) == la && la.isNotEmpty()) && d(other) <= d(best) * 1.6f + 0.5f) other else best
            out += next
            left.remove(next)
        }
        return out
    }

    // ---- daily mixes: clusters of similar sound ----

    // The point used for clustering: what a listener hears as "the same kind".
    fun vector(p: SoundProfile): FloatArray = floatArrayOf(
        p.energy * 1.4f,
        p.valence,
        (ln(p.bpm.coerceIn(50f, 200f) / 50f) / ln(4f)).toFloat() * 0.8f,
        (p.centroidHz / 3000f).coerceIn(0f, 1.5f) * 0.6f,
        (p.dynamicDb / 30f).coerceIn(0f, 1.5f) * 0.4f,
        (p.onsetRate / 6f).coerceIn(0f, 1.5f) * 0.6f,
    )

    private fun dist2(a: FloatArray, b: FloatArray): Float {
        var s = 0f
        for (i in a.indices) { val d = a[i] - b[i]; s += d * d }
        return s
    }

    // k-means with k-means++ seeding (fixed seed: the same clusters every
    // day; which songs of a cluster play changes with the day).
    fun kmeans(points: List<FloatArray>, k: Int, iterations: Int = 25, seed: Long = 42): IntArray {
        val n = points.size
        val assign = IntArray(n)
        if (n == 0 || k <= 1) return assign
        val rng = java.util.Random(seed)
        val centers = ArrayList<FloatArray>()
        centers += points[rng.nextInt(n)].copyOf()
        while (centers.size < k) {
            val d = FloatArray(n) { i -> centers.minOf { dist2(points[i], it) } }
            val total = d.sum()
            if (total <= 0f) break
            var r = rng.nextFloat() * total
            var chosen = n - 1
            for (i in 0 until n) { r -= d[i]; if (r <= 0f) { chosen = i; break } }
            centers += points[chosen].copyOf()
        }
        repeat(iterations) {
            var changed = false
            for (i in 0 until n) {
                var best = 0
                var bd = Float.MAX_VALUE
                for (c in centers.indices) { val v = dist2(points[i], centers[c]); if (v < bd) { bd = v; best = c } }
                if (assign[i] != best) { assign[i] = best; changed = true }
            }
            for (c in centers.indices) {
                val members = (0 until n).filter { assign[it] == c }
                if (members.isEmpty()) continue
                val m = FloatArray(points[0].size)
                for (i in members) for (j in m.indices) m[j] += points[i][j]
                for (j in m.indices) m[j] /= members.size
                centers[c] = m
            }
            if (!changed && it > 0) return assign
        }
        return assign
    }

    // The best way to split the songs into 1..maxK groups of similar sound:
    // k-means from several starts for each k (the tightest kept), then the k
    // whose groups stand apart best (mean silhouette on a sample of at most
    // 300 songs). One group when nothing stands apart (silhouette < 0.25).
    fun clusters(points: List<FloatArray>, maxK: Int): Pair<Int, IntArray> {
        val n = points.size
        if (n < 4 || maxK <= 1) return 1 to IntArray(n)
        val step = n / 300 + 1
        val sample = (0 until n step step).toList()
        val tried = ArrayList<Triple<Int, IntArray, Float>>()
        for (k in 2..maxK) {
            var assign = IntArray(n)
            var inertia = Float.MAX_VALUE
            for (start in 0 until 6) {
                val a = kmeans(points, k, seed = 42L + start * 7919L)
                val c = centers(points, a, k)
                val inn = (0 until n).sumOf { dist2(points[it], c[a[it]]).toDouble() }.toFloat()
                if (inn < inertia) { inertia = inn; assign = a }
            }
            tried += Triple(k, assign, silhouette(points, assign, sample))
        }
        // The most groups that still stand apart nearly as well as the best
        // split: dance pop and hard rock are two mixes, not one "loud" one.
        val best = tried.maxOf { it.third }
        if (best < MIN_SILHOUETTE) return 1 to IntArray(n)
        val pick = tried.filter { it.third >= maxOf(MIN_SILHOUETTE, best * 0.8f) }.maxBy { it.first }
        return pick.first to pick.second
    }

    private fun centers(points: List<FloatArray>, assign: IntArray, k: Int): Array<FloatArray> {
        val dim = points[0].size
        val c = Array(k) { FloatArray(dim) }
        val count = IntArray(k)
        for (i in points.indices) { count[assign[i]]++; for (j in 0 until dim) c[assign[i]][j] += points[i][j] }
        for (g in 0 until k) if (count[g] > 0) for (j in 0 until dim) c[g][j] /= count[g]
        return c
    }

    fun silhouette(points: List<FloatArray>, assign: IntArray, sample: List<Int>): Float {
        val groups = sample.map { assign[it] }.toSet()
        if (groups.size < 2) return 0f
        var total = 0.0
        for (i in sample) {
            val sum = HashMap<Int, Double>()
            val cnt = HashMap<Int, Int>()
            for (j in sample) {
                if (i == j) continue
                val d = kotlin.math.sqrt(dist2(points[i], points[j]).toDouble())
                sum[assign[j]] = (sum[assign[j]] ?: 0.0) + d
                cnt[assign[j]] = (cnt[assign[j]] ?: 0) + 1
            }
            val own = cnt[assign[i]]?.let { sum.getValue(assign[i]) / it } ?: continue
            val other = sum.keys.filter { it != assign[i] }.minOfOrNull { sum.getValue(it) / cnt.getValue(it) } ?: continue
            total += (other - own) / maxOf(own, other)
        }
        return (total / sample.size).toFloat()
    }

    fun daily(songs: List<Song>, profiles: Map<Long, SoundProfile>, stats: Map<Long, PlayStat>, liked: Set<Long>, day: Long): List<LocalMix> {
        val measured = songs.filter { it.id in profiles }
        if (measured.size < MIN_ANALYZED) return emptyList()
        val pts = measured.map { vector(profiles.getValue(it.id)) }
        val maxK = (measured.size / (MIN_SONGS * 2)).coerceIn(1, LocalMixes.MAX_DAILY)
        val (k, assign) = clusters(pts, maxK)
        // No groups that stand apart: the artist-made daily mixes are better.
        if (k <= 1) return emptyList()
        val clusters = (0 until k).map { c -> measured.indices.filter { assign[it] == c }.map { measured[it] } }
            .filter { it.size >= MIN_SONGS * 2 }
            // Bigger and more listened clusters first.
            .sortedWith(compareByDescending<List<Song>> { cl -> cl.sumOf { (stats[it.id]?.playCount ?: 0) + (if (it.id in liked) 5 else 0) } + cl.size / 4 }.thenBy { cl -> cl.minOf { it.id } })
        val out = ArrayList<LocalMix>()
        for (cl in clusters) {
            val rng = java.util.Random(day * 977 + cl.minOf { it.id })
            // Half the songs the person plays or likes most, the rest new to the day.
            val loved: List<Song> = cl.sortedWith(compareByDescending<Song> { (stats[it.id]?.playCount ?: 0) + (if (it.id in liked) 5 else 0) }.thenBy { it.id })
                .filter { (stats[it.id]?.playCount ?: 0) > 0 || it.id in liked }
                .take(DAILY_SIZE * 2).shuffled(rng).take(DAILY_SIZE / 2)
            val rest = cl.filter { it !in loved }.shuffled(rng)
            // Loved songs rank above the rest (the day's shuffle only moves songs among equals).
            val pick = pick(loved.map { it to 2f } + rest.map { it to 1f }, rng, DAILY_SIZE)
            val kept = coherent(pick, profiles) ?: pick.takeIf { it.size >= MIN_SONGS } ?: continue
            val ps = kept.mapNotNull { profiles[it.id] }
            val feel = feelOf(ps.map { it.energy }.average().toFloat(), ps.map { it.valence }.average().toFloat())
            val n = out.size + 1
            out += LocalMix("daily-$n", LocalMixKind.DAILY, n.toString(), LocalMixes.topArtists(kept), smooth(kept, profiles), feel = feel.name)
        }
        return out
    }

    // ---- "similar to this song" radio ----

    // The songs that sound most like seed (nearest in tempo, energy, mood and
    // timbre), seed first, at most 3 per artist (4 for the seed's own), in a
    // smooth order. Without a profile for seed: same artist, genre and folder.
    fun radio(seed: Song, songs: List<Song>, profiles: Map<Long, SoundProfile>, size: Int = RADIO_SIZE): LocalMix? {
        val sp = profiles[seed.id]
        val others = songs.filter { it.id != seed.id }
        val ranked: List<Song> = if (sp != null) {
            others.filter { it.id in profiles }.sortedWith(compareBy<Song> { SoundAnalysis.distance(sp, profiles.getValue(it.id)) }.thenBy { it.id })
        } else {
            val g = LocalMixes.genreKey(seed)
            val f = LocalMixes.folderKey(seed)
            val a = LocalMixes.artistKey(seed)
            others.filter { (g.isNotEmpty() && LocalMixes.genreKey(it) == g) || (a.isNotEmpty() && LocalMixes.artistKey(it) == a) || (f.isNotEmpty() && LocalMixes.folderKey(it) == f) }
                .sortedWith(compareByDescending<Song> { (if (LocalMixes.genreKey(it) == g) 2 else 0) + (if (LocalMixes.artistKey(it) == a) 1 else 0) }.thenBy { it.id })
        }
        val perArtist = HashMap<String, Int>()
        val seen = hashSetOf(LocalMixes.normalize(seed.title) + "|" + LocalMixes.artistKey(seed))
        val seedArtist = LocalMixes.artistKey(seed)
        perArtist[seedArtist] = 1
        val list = arrayListOf(seed)
        for (s in ranked) {
            if (list.size >= size) break
            val a = LocalMixes.artistKey(s)
            if (!seen.add(LocalMixes.normalize(s.title) + "|" + a)) continue
            val cap = if (a == seedArtist) 4 else 3
            if (a.isNotEmpty() && (perArtist[a] ?: 0) >= cap) continue
            if (a.isNotEmpty()) perArtist[a] = (perArtist[a] ?: 0) + 1
            list += s
        }
        if (list.size < MIN_SONGS) return null
        val ordered = listOf(seed) + smoothFrom(seed, list.drop(1), profiles)
        return LocalMix("radio-${seed.id}", LocalMixKind.RADIO, seed.title, LocalMixes.topArtists(ordered), ordered)
    }

    private fun smoothFrom(start: Song, rest: List<Song>, profiles: Map<Long, SoundProfile>): List<Song> {
        val left = rest.toMutableList()
        val out = ArrayList<Song>()
        var last = start
        while (left.isNotEmpty()) {
            val lp = profiles[last.id]
            val la = LocalMixes.artistKey(last)
            fun d(s: Song): Float = profiles[s.id]?.let { p -> lp?.let { SoundAnalysis.distance(it, p) } } ?: 5f
            val next = left.filter { LocalMixes.artistKey(it) != la || la.isEmpty() }.minByOrNull { d(it) } ?: left.minBy { d(it) }
            out += next
            left.remove(next)
            last = next
        }
        return out
    }

    // How tight a mix is: the mean distance of its songs from their middle (lower is better).
    fun spread(list: List<Song>, profiles: Map<Long, SoundProfile>): Float {
        val ps = list.mapNotNull { profiles[it.id] }
        if (ps.size < 2) return 0f
        val mid = medoid(ps)
        return ps.map { SoundAnalysis.distance(it, mid) }.average().toFloat()
    }

    // Mean distance between neighbours in play order (lower = smoother).
    fun roughness(list: List<Song>, profiles: Map<Long, SoundProfile>): Float {
        val ps = list.mapNotNull { profiles[it.id] }
        if (ps.size < 2) return 0f
        return ps.zipWithNext { a, b -> SoundAnalysis.distance(a, b) }.average().toFloat()
    }
}
