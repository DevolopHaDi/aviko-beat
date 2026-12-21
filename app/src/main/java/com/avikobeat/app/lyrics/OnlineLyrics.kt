package com.avikobeat.app.lyrics

import com.avikobeat.app.data.CoverMatch
import com.avikobeat.app.data.LibraryGrouping
import com.avikobeat.app.data.Song
import com.avikobeat.app.data.SongTags
import com.avikobeat.app.data.TextNorm
import com.avikobeat.app.data.Translit
import com.avikobeat.app.net.LookupNet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONArray
import org.json.JSONObject
import java.net.URLEncoder

// Lyrics for phone songs that have none of their own (2.5.1, reworked in
// 2.5.2; both builds since 2.5.2). Asked only when the song has no lyrics
// the user wrote, none inside the file and no .lrc next to it, and only
// while "Find lyrics online" is on. The source is LRCLIB (lrclib.net, free,
// no account). Clashgram / Lastwave Lyrics was looked at and left out: its
// API terms ask for a visible credit wherever its lyrics are shown, and the
// lyrics view shows no source at all (owner's rule).
// Where lyrics came from is never shown; the sources are named only in the
// privacy text of Settings.

// The artist and title to ask with, cleaned from the tags (or the file name
// when the file has none): site names, bitrates, "(Remix)"-style brackets,
// "feat." guests, track numbers and Arabic letter forms in Persian text.
object LyricsQuery {
    data class Query(val artist: String, val title: String)

    private val brackets = Regex("[\\[({【][^\\])}】]*[\\])}】]")
    private val domain = Regex("(?i)\\b(?:www\\.)?[a-z0-9-]+\\.(?:com|ir|net|org|info|me|co|io|fm)\\b")
    private val handle = Regex("@[\\p{L}\\p{N}_.]+")
    private val feat = Regex("(?i)\\s*(?:\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|همراه با|به همراهی|و?\\s*با حضور)\\s.*$")
    private val leadingNumber = Regex("^\\d{1,3}\\s*[-._)]\\s*")
    private val bitrate = Regex("(?i)\\b(?:320|256|192|128|64)\\s*(?:kbps|k)?\\b")
    private val junkWords = Regex("(?i)\\b(?:official\\s+(?:audio|video|music\\s+video)|lyrics?\\s+video|lyrics|audio|hq|hd)\\b")
    private val persianJunk = Regex("^\\s*(?:دانلود\\s+)?آهنگ\\s+(?:جدید\\s+)?")
    private val marks = Regex("[\\u064B-\\u065F\\u0670\\u0640]")

    // Arabic yeh/kaf to the Persian letters, no diacritics or tatweel, one space.
    fun persian(s: String): String =
        marks.replace(s, "").replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک').replace(Regex("\\s+"), " ").trim()

    fun cleanTitle(raw: String): String {
        var s = raw
        s = brackets.replace(s, " ")
        s = domain.replace(s, " ")
        s = handle.replace(s, " ")
        s = leadingNumber.replace(s.trim(), "")
        s = feat.replace(s, "")
        s = bitrate.replace(s, " ")
        s = junkWords.replace(s, " ")
        s = persianJunk.replace(s, "")
        s = s.replace('_', ' ')
        return persian(s).trim(' ', '-', '.', '|', ',')
    }

    fun cleanArtist(raw: String): String {
        if (LibraryGrouping.isUnknown(raw)) return ""
        var s = brackets.replace(raw, " ")
        s = domain.replace(s, " ")
        s = handle.replace(s, " ")
        s = feat.replace(s, "")
        // "A & B", "A, B", "A x B", "A و B": the first name leads.
        s = s.split(Regex("\\s*(?:&|,|،|;|/|\\bx\\b|\\bvs\\.?|\\sو\\s)\\s*")).firstOrNull().orEmpty()
        return persian(s).trim(' ', '-', '.', '|', ',')
    }

    // 2.5.3: the tags cleaned by SongTags (artist split out of the title,
    // notes and sites dropped, artists deduplicated, the file name for
    // Persian-only or missing tags).
    fun tags(song: Song): SongTags.Clean = SongTags.clean(song.title, song.artist, song.path)

    // The (artist, title) pairs to ask with, best first (at most four).
    fun variants(song: Song): List<Query> = tags(song).queries.map { Query(it.artist, it.title) }
}

// One record of an LRCLIB answer (/api/get gives one, /api/search a list).
class LyricsCandidate(
    val artist: String,
    val title: String,
    val durationSec: Double,
    val instrumental: Boolean,
    val synced: String?,
    val plain: String?,
    // LRCLIB's "lyricsfile": line and word times (YAML), when it has them.
    val wordFile: String?,
    val source: Int = SOURCE_LRCLIB,
) {
    companion object {
        // Order for a tie (after the length): LRCLIB first.
        const val SOURCE_LRCLIB = 0
    }
}

object LrclibJson {
    fun record(o: JSONObject): LyricsCandidate {
        fun s(k: String) = if (o.isNull(k)) null else o.optString(k, "").takeIf { it.isNotBlank() }
        return LyricsCandidate(
            artist = o.optString("artistName", ""),
            title = o.optString("trackName", o.optString("name", "")),
            durationSec = o.optDouble("duration", 0.0).let { if (it.isNaN()) 0.0 else it },
            instrumental = o.optBoolean("instrumental", false),
            synced = s("syncedLyrics"),
            plain = s("plainLyrics"),
            wordFile = s("lyricsfile")?.takeIf { o.optBoolean("hasWordSync", true) },
        )
    }

    fun parse(body: String): List<LyricsCandidate> = runCatching {
        val t = body.trimStart()
        if (t.startsWith("[")) JSONArray(t).let { a -> (0 until a.length()).mapNotNull { a.optJSONObject(it)?.let(::record) } }
        else listOf(record(JSONObject(t)))
    }.getOrDefault(emptyList())
}

// LRCLIB's "lyricsfile" (a small YAML document): lines with start_ms and
// text, and words with their own start_ms. Read by hand (no YAML library);
// anything unexpected gives null and the line-timed LRC is used instead.
object WordFile {
    private class Item(var text: String? = null, var start: Long? = null)

    fun parse(yaml: String): Lyrics.Synced? = runCatching {
        val lines = ArrayList<Pair<Item, ArrayList<Item>>>()
        var inLines = false
        var line: Pair<Item, ArrayList<Item>>? = null
        var word: Item? = null
        for (raw in yaml.replace("\r\n", "\n").split('\n')) {
            if (raw.isBlank()) continue
            val indent = raw.length - raw.trimStart().length
            var body = raw.trim()
            if (indent == 0 && !body.startsWith("- ")) {
                inLines = body == "lines:"
                continue
            }
            if (!inLines) continue
            val item = body.startsWith("- ")
            if (item) body = body.substring(2).trim()
            val key = body.substringBefore(':').trim()
            val value = body.substringAfter(':', "").trim()
            val target: Item? = when {
                item && indent == 0 -> Item().also { l -> line = l to ArrayList(); lines += line!!; word = null }
                item && indent == 2 -> Item().also { w -> word = w; line?.second?.add(w) }
                !item && indent == 2 -> if (key == "words") null else line?.first
                !item && indent >= 4 -> word
                else -> null
            }
            if (target == null) continue
            when (key) {
                "text" -> target.text = scalar(value)
                "start_ms" -> target.start = value.toLongOrNull()
            }
        }
        val out = lines.mapNotNull { (l, ws) ->
            val start = l.start ?: return@mapNotNull null
            val words = ws.mapNotNull { w -> val s = w.start; val t = w.text; if (s == null || t == null) null else LyricWord(t, s) }
                .filter { it.text.isNotBlank() }
            val text = (l.text ?: words.joinToString("") { it.text }).replace(Regex("\\s+"), " ").trim()
            LyricLine(start, text, words)
        }.sortedBy { it.timeMs }
        if (out.isEmpty() || out.none { it.words.isNotEmpty() }) null else Lyrics.Synced(out)
    }.getOrNull()

    // A YAML scalar: "double quoted" (with escapes), 'single quoted' or plain.
    fun scalar(v: String): String {
        if (v.length >= 2 && v.startsWith('\'') && v.endsWith('\'')) return v.substring(1, v.length - 1).replace("''", "'")
        if (!(v.length >= 2 && v.startsWith('"') && v.endsWith('"'))) return v
        val s = v.substring(1, v.length - 1)
        val sb = StringBuilder()
        var i = 0
        while (i < s.length) {
            val c = s[i]
            if (c != '\\' || i + 1 >= s.length) { sb.append(c); i++; continue }
            val n = s[i + 1]
            if (n == 'u' && i + 6 <= s.length) {
                val code = s.substring(i + 2, i + 6).toIntOrNull(16)
                if (code != null) { sb.append(code.toChar()); i += 6; continue }
            }
            sb.append(
                when (n) {
                    'n' -> '\n'
                    't' -> '\t'
                    else -> n
                },
            )
            i += 2
        }
        return sb.toString()
    }
}

// Whether an answer is this song, by the cover rules (CoverMatch): the
// title AND the artist match after folding Arabic letter forms, half-spaces,
// marks and case (Finglish against Persian through the consonant skeleton),
// a remix / live / other version is never the original, and the lengths
// agree within 3 seconds when both are known.
// 2.5.3: the rule lives in CoverMatch.matchSong (covers use it too): the
// cleaned title exactly, one of our artists among theirs, and the lengths
// within 3 seconds; with no artist of our own, the title and a known length.
object LyricsMatch {
    fun accepts(song: Song, c: LyricsCandidate, tags: SongTags.Clean = LyricsQuery.tags(song)): Boolean {
        val ours = (song.durationMs / 1000).toInt()
        val theirs = Math.round(c.durationSec).toInt()
        return CoverMatch.matchSong(tags, ours, c.artist, c.title, theirs) > 0.0
    }
}

// What a candidate gives, best kind first: word-timed, line-timed, plain.
object LyricsPick {
    const val WORDS = 3
    const val LINES = 2
    const val PLAIN = 1

    class Picked(val lyrics: Lyrics, val level: Int, val diff: Double, val source: Int)

    fun lyricsOf(c: LyricsCandidate, song: Song): Picked? {
        if (c.instrumental) return null
        val diff = if (song.durationMs > 0 && c.durationSec > 0) kotlin.math.abs(c.durationSec - song.durationMs / 1000.0) else 0.0
        val credits = listOf(song.artist, song.title, c.artist, c.title)
        c.wordFile?.let { WordFile.parse(it) }?.let { return Picked(Credits.drop(it, credits), WORDS, diff, c.source) }
        c.synced?.let { LrcParser.parse(it) }?.let { l ->
            if (l is Lyrics.Synced) {
                val level = if (l.lines.any { it.words.isNotEmpty() }) WORDS else LINES
                return Picked(Credits.drop(l, credits), level, diff, c.source)
            }
        }
        val plain = c.plain?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return Picked(Lyrics.Plain(plain), PLAIN, diff, c.source)
    }

    // Word-timed over line-timed over plain; then the closest length, then
    // the source order.
    val order: Comparator<Picked> = compareByDescending<Picked> { it.level }.thenBy { it.diff }.thenBy { it.source }

    fun best(song: Song, candidates: List<LyricsCandidate>, tags: SongTags.Clean = LyricsQuery.tags(song)): Picked? =
        candidates.filter { !it.instrumental && LyricsMatch.accepts(song, it, tags) }.mapNotNull { lyricsOf(it, song) }
            // 2.5.4: never lyrics in another language than the song (LyricsLanguage).
            .filter { LyricsLanguage.fits(song.title, song.artist, tags, LyricsLanguage.textOf(it.lyrics)) }
            .sortedWith(order).firstOrNull()
}

// Leading lines that only repeat the artist or the title ("Adele - Hello",
// "Hello") are credits, not lyrics.
object Credits {
    private val filler = setOf("by", "from", "lyrics", "feat", "ft", "and", "از", "با", "متن", "ترانه", "اهنگ")

    fun isCredit(text: String, names: List<String>): Boolean {
        val words = TextNorm.searchKey(text).split(' ').filter { it.isNotEmpty() }
        if (words.isEmpty()) return false
        val known = names.flatMap { TextNorm.searchKey(it).split(' ') }.filter { it.isNotEmpty() }.toSet()
        if (known.isEmpty()) return false
        return words.all { w -> w in known || w in filler || known.any { k -> Translit.sameName(w, k) } }
    }

    fun drop(l: Lyrics.Synced, names: List<String>): Lyrics.Synced {
        var i = 0
        while (i < l.lines.size && i < 3 && (l.lines[i].isBreak || isCredit(l.lines[i].text, names))) i++
        if (i == 0 || i >= l.lines.size) return l
        return l.copy(lines = l.lines.drop(i))
    }
}

// Lyrics back to LRC text for the cache; word times as <mm:ss.xxx>.
object LrcWriter {
    private fun stamp(ms: Long): String = "%02d:%02d.%03d".format(ms / 60_000, (ms / 1000) % 60, ms % 1000)

    fun write(l: Lyrics): String = when (l) {
        is Lyrics.Plain -> l.text
        is Lyrics.Synced -> l.lines.joinToString("\n") { line ->
            "[" + stamp(line.timeMs) + "]" +
                if (line.words.isEmpty()) line.text else line.words.joinToString("") { "<" + stamp(it.startMs) + ">" + it.text }
        }
    }
}

// The kept answers (Room table lyrics_lookups; a map in tests).
interface LyricsCache {
    class Record(val text: String?, val found: Boolean, val at: Long)
    suspend fun get(track: String): Record?
    suspend fun put(track: String, r: Record)
}

class OnlineLyrics(
    private val cache: LyricsCache,
    private val http: (String) -> Pair<Int, ByteArray?> = ::get,
) {
    private val requests = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    companion object {
        const val BASE = "https://lrclib.net/api"
        const val MISS_DAYS = 14L
        const val TOTAL_MS = 7_000L
        // After a line-timed match, how long a word-timed one may still come.
        const val GRACE_MS = 600L

        // (HTTP status, body) raced straight and through the Worker (LookupNet).
        fun get(url: String): Pair<Int, ByteArray?> =
            LookupNet.fetch(LookupNet.Kind.LYRICS, url, 1024 * 1024, 4_000, LookupNet::jsonOrMissing).let { it.code to it.body }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

        fun key(song: Song): String {
            val k = "${song.artist}|${song.title}|${song.path}|${song.durationMs / 1000}"
            return "lrc:" + java.security.MessageDigest.getInstance("SHA-1").digest(k.toByteArray()).joinToString("") { "%02x".format(it) }
        }

        fun urls(q: LyricsQuery.Query, durationSec: Int, album: String): List<String> = listOf(
            buildString {
                append("$BASE/get?artist_name=").append(enc(q.artist)).append("&track_name=").append(enc(q.title))
                if (album.isNotBlank()) append("&album_name=").append(enc(album))
                if (durationSec > 0) append("&duration=").append(durationSec)
            },
            "$BASE/search?track_name=${enc(q.title)}&artist_name=${enc(q.artist)}",
        )

        // 2.5.3: LRCLIB's free-text search, which finds songs listed under
        // several artists ("Big Shaggy, Hatam, Masoud") or with a site name in
        // the title; the answers still go through the strict match.
        fun freeTextUrls(tags: SongTags.Clean): List<String> {
            val out = ArrayList<String>()
            tags.artists.firstOrNull()?.let { a -> out += "$BASE/search?q=" + enc("$a ${tags.title}") }
            tags.titles.take(2).forEach { out += "$BASE/search?q=" + enc(it) }
            return out
        }

        fun allUrls(tags: SongTags.Clean, durationSec: Int, album: String): List<String> =
            (tags.queries.flatMap { urls(LyricsQuery.Query(it.artist, it.title), durationSec, album) } + freeTextUrls(tags)).distinct().take(12)
    }

    class Answer(val lyrics: Lyrics?)

    // A kept answer: lyrics, a kept miss (Answer(null)), or null when there
    // is none or the miss is older than MISS_DAYS.
    suspend fun cached(song: Song, now: Long = System.currentTimeMillis()): Answer? {
        val r = runCatching { cache.get(key(song)) }.getOrNull() ?: return null
        if (!r.found) return if (now - r.at > MISS_DAYS * 86_400_000L) null else Answer(null)
        return Answer(r.text?.let { LrcParser.parse(it) })
    }

    // Null only when no request got through (nothing kept, asked again on
    // the next open or network change); Answer(null) is a kept miss.
    suspend fun lookup(song: Song, now: Long = System.currentTimeMillis()): Answer? {
        cached(song, now)?.let { return it }
        val tags = LyricsQuery.tags(song)
        if (tags.titles.isEmpty()) return Answer(null).also { keep(song, null, now) }
        val dur = (song.durationMs / 1000).toInt()
        val album = song.album.takeIf { !LibraryGrouping.isUnknown(it) }.orEmpty()
        val urls = allUrls(tags, dur, album)
        var best: LyricsPick.Picked? = null
        var answered = 0
        // The requests run on their own: a socket that only gives up at its
        // timeout never holds the answer back once a strong match is in.
        val results = Channel<List<LyricsCandidate>?>(urls.size)
        for (u in urls) {
            requests.launch {
                val got = runCatching { http(u) }.getOrNull()
                val list = when {
                    got == null -> null
                    got.first == 404 -> emptyList()
                    got.first in 200..299 && got.second != null -> LrclibJson.parse(String(got.second!!, Charsets.UTF_8))
                    else -> null
                }
                results.trySend(list)
            }
        }
        withTimeoutOrNull(TOTAL_MS) {
            var graceEnds = Long.MAX_VALUE
            var n = 0
            while (n < urls.size) {
                val list = if (graceEnds == Long.MAX_VALUE) {
                    results.receive()
                } else {
                    val left = graceEnds - System.currentTimeMillis()
                    if (left <= 0) break
                    withTimeoutOrNull(left) { results.receive() } ?: break
                }
                n++
                if (list == null) continue
                answered++
                val p = LyricsPick.best(song, list, tags) ?: continue
                val b = best
                if (b == null || LyricsPick.order.compare(p, b) < 0) best = p
                val level = best?.level ?: 0
                // A strong timed match: the rest are not waited for.
                if (level == LyricsPick.WORDS) break
                if (level == LyricsPick.LINES && graceEnds == Long.MAX_VALUE) graceEnds = System.currentTimeMillis() + GRACE_MS
            }
        }
        val found = best
        if (found != null) return Answer(found.lyrics).also { keep(song, found.lyrics, now) }
        if (answered == 0) return null
        return Answer(null).also { keep(song, null, now) }
    }

    private suspend fun keep(song: Song, l: Lyrics?, now: Long) {
        runCatching { cache.put(key(song), LyricsCache.Record(l?.let { LrcWriter.write(it) }, l != null, now)) }
    }
}
