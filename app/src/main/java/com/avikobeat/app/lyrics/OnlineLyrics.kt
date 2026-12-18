package com.avikobeat.app.lyrics

import com.avikobeat.app.data.FilenameParser
import com.avikobeat.app.data.LibraryGrouping
import com.avikobeat.app.data.Song
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.net.URLEncoder

// 2.5.1: lyrics for phone songs from the internet (GitHub build only; the
// Myket build never goes online and reads only the file's own lyrics and an
// .lrc next to it). The source is LRCLIB (lrclib.net, free, no key), which
// gives timed (LRC) and plain lyrics. Asked only when the phone has no timed
// lyrics for the song; the answer is kept on disk, so a song is asked about
// once (a miss again after MISS_DAYS, a network failure on the next play).
// Where lyrics came from is never shown.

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

    // At most three tries, best first: the cleaned tags; the same with
    // half-spaces (ZWNJ) as spaces; then the file name's guess when the tags
    // look like a file name or have no artist.
    fun variants(song: Song): List<Query> {
        val out = LinkedHashSet<Query>()
        val tagsAreFileName = FilenameParser.looksLikeFileName(song.title, song.path)
        if (!tagsAreFileName) {
            val a = cleanArtist(song.artist)
            val t = cleanTitle(song.title)
            if (a.isNotEmpty() && t.isNotEmpty()) {
                out += Query(a, t)
                if ('\u200C' in a || '\u200C' in t) out += Query(a.replace('\u200C', ' '), t.replace('\u200C', ' '))
            }
        }
        val name = song.path.ifBlank { song.title }
        if (name.isNotBlank() && (tagsAreFileName || LibraryGrouping.isUnknown(song.artist) || song.artist.isBlank())) {
            val g = FilenameParser.parse(name)
            val a = cleanArtist(g.artist)
            val t = cleanTitle(g.title)
            if (a.isNotEmpty() && t.isNotEmpty()) out += Query(a, t)
        }
        return out.toList().take(3)
    }
}

// LRCLIB's answers: /api/get gives one record, /api/search a list.
object LrclibJson {
    class Found(val synced: String?, val plain: String?) {
        val isEmpty get() = synced.isNullOrBlank() && plain.isNullOrBlank()
    }

    fun record(o: JSONObject): Found {
        if (o.optBoolean("instrumental", false)) return Found(null, null)
        fun s(k: String) = o.optString(k, "").takeIf { !o.isNull(k) && it.isNotBlank() }
        return Found(s("syncedLyrics"), s("plainLyrics"))
    }

    // The best of a search answer: a duration within 4 s when the song's is
    // known (others are another version), timed lyrics before plain ones,
    // then the closest duration.
    fun best(arr: JSONArray, durationSec: Int): Found? {
        val list = (0 until arr.length()).mapNotNull { arr.optJSONObject(it) }
            .filter { durationSec <= 0 || it.optDouble("duration", 0.0).let { d -> d <= 0 || kotlin.math.abs(d - durationSec) <= 4.0 } }
            .map { it to record(it) }
            .filter { !it.second.isEmpty }
        val pick = list.sortedWith(
            compareBy<Pair<JSONObject, Found>>({ if (it.second.synced.isNullOrBlank()) 1 else 0 }, { kotlin.math.abs(it.first.optDouble("duration", 0.0) - durationSec) }),
        ).firstOrNull() ?: return null
        return pick.second
    }
}

class OnlineLyrics(private val dir: File, private val http: (String) -> Pair<Int, String?> = ::get) {
    companion object {
        const val BASE = "https://lrclib.net/api"
        const val MISS_DAYS = 14L

        // (HTTP status, body) through the app's one network door (Http);
        // the Myket build fails there at once.
        fun get(url: String): Pair<Int, String?> {
            val c = com.avikobeat.app.net.Http.open(url, 4000, 8000)
            try {
                val code = c.responseCode
                if (code !in 200..299) return code to null
                val bytes = c.inputStream.use { it.readBytes() }
                if (bytes.size > 1024 * 1024) throw IOException("too big")
                return code to String(bytes, Charsets.UTF_8)
            } finally {
                c.disconnect()
            }
        }

        private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")
    }

    class Answer(val synced: String?, val plain: String?)

    private fun key(song: Song): String {
        val k = "${song.artist}|${song.title}|${song.path}|${song.durationMs / 1000}"
        return java.security.MessageDigest.getInstance("SHA-1").digest(k.toByteArray()).joinToString("") { "%02x".format(it) }
    }

    // The kept answer, or null when there is none (or an old miss).
    fun cached(song: Song, now: Long = System.currentTimeMillis()): Answer? = runCatching {
        val f = File(dir, key(song) + ".json")
        if (!f.exists()) return@runCatching null
        val o = JSONObject(f.readText())
        val synced = o.optString("synced").takeIf { it.isNotBlank() }
        val plain = o.optString("plain").takeIf { it.isNotBlank() }
        if (synced == null && plain == null && now - o.optLong("at") > MISS_DAYS * 86_400_000L) null
        else Answer(synced, plain)
    }.getOrNull()

    private fun keep(song: Song, a: Answer, now: Long) {
        runCatching {
            dir.mkdirs()
            val tmp = File(dir, key(song) + ".tmp")
            tmp.writeText(JSONObject().put("synced", a.synced.orEmpty()).put("plain", a.plain.orEmpty()).put("at", now).toString())
            tmp.renameTo(File(dir, key(song) + ".json"))
        }
    }

    // Blocking. Null only when the network failed (nothing kept, asked again
    // next time); an answer with neither text is a kept miss.
    fun lookup(song: Song, now: Long = System.currentTimeMillis()): Answer? {
        cached(song, now)?.let { return it }
        val queries = LyricsQuery.variants(song)
        if (queries.isEmpty()) return Answer(null, null).also { keep(song, it, now) }
        val dur = (song.durationMs / 1000).toInt()
        var plainOnly: Answer? = null
        var failed = false
        for (q in queries) {
            try {
                val exact = buildString {
                    append("$BASE/get?artist_name=").append(enc(q.artist)).append("&track_name=").append(enc(q.title))
                    if (dur > 0) append("&duration=").append(dur)
                }
                val (code, body) = http(exact)
                val got = if (code in 200..299 && body != null) LrclibJson.record(JSONObject(body)) else null
                // No timed lyrics in the exact record: the search may have a
                // timed copy (another upload of the same song).
                val found = if (got != null && !got.synced.isNullOrBlank()) got else {
                    val (c2, b2) = http("$BASE/search?artist_name=${enc(q.artist)}&track_name=${enc(q.title)}")
                    val searched = if (c2 in 200..299 && b2 != null) LrclibJson.best(JSONArray(b2), dur) else null
                    when {
                        searched != null && !searched.synced.isNullOrBlank() -> searched
                        got != null && !got.isEmpty -> got
                        else -> searched
                    }
                }
                if (found != null && !found.synced.isNullOrBlank()) {
                    return Answer(found.synced, found.plain).also { keep(song, it, now) }
                }
                if (found != null && plainOnly == null) plainOnly = Answer(null, found.plain)
                if (code >= 500) failed = true
            } catch (_: Exception) {
                failed = true
            }
        }
        plainOnly?.let { return it.also { keep(song, it, now) } }
        if (failed) return null
        return Answer(null, null).also { keep(song, it, now) }
    }
}
