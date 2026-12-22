package com.avikobeat.app.data

// Deciding whether a cover found online is the cover of this exact song.
// A wrong cover is worse than none, so the rule is strict: the artist AND the
// title must both match (Persian, Arabic-script variants and Finglish are
// compared through a consonant skeleton), a remix, live or other version of
// the song is never taken for the original, and when the length is known on
// both sides it must agree within 3 seconds.
object CoverMatch {
    data class Candidate(
        val artist: String,
        val title: String,
        val artUrl: String,
        val durationSec: Int = 0,
        val album: String = "",
        // A page title where artist and title are not separated
        // ("دانلود آهنگ محسن یگانه رگ خواب"); used when artist/title are blank.
        val combined: String = "",
        val source: String = "",
    )

    private val versionWords = listOf(
        "remix", "rmx", "mix", "live", "acoustic", "instrumental", "karaoke", "cover", "edit", "version", "sped up", "slowed",
        "reverb", "8d", "mashup", "unplugged", "demo", "orchestral", "piano version", "bass boosted",
        "ریمیکس", "رمیکس", "میکس", "لایو", "زنده", "اجرای زنده", "بی کلام", "بیکلام", "آکوستیک", "اکوستیک", "کاور", "ورژن", "نسخه",
        "هوش مصنوعی", "کارائوکه", "تیزر", "ترکیبی", "موزیک ویدیو",
    ).map { TextNorm.searchKey(it) }

    // Words that are not part of a name on download pages.
    private val pageWords = setOf("دانلود", "اهنگ", "جدید", "به", "نام", "از", "با", "متن", "کیفیت", "mp3", "320", "128", "download", "song", "new", "music", "موزیک", "ترانه", "فول", "البوم")

    fun pick(artist: String, title: String, candidates: List<Candidate>, durationSec: Int = 0, album: String = ""): Candidate? =
        candidates.map { it to score(artist, title, durationSec, album, it) }.filter { it.second > 0.0 }.maxByOrNull { it.second }?.first

    // Pictures that are not a song's own cover: an artist photo, a site logo,
    // a placeholder, or a source's empty cover.
    private val genericPicture = Regex(
        "(?i)(/artists?/|/artist[-_]|[-_/]artist[-_.]|/images/artist/|placeholder|default[-_.]|no[-_]?image|no[-_]?cover|avatar|logo|site[-_]?icon|blank\\.|/cover//)",
    )

    fun isGenericPicture(url: String): Boolean = url.isBlank() || genericPicture.containsMatchIn(url)

    // 0 = rejected; above 0 = accepted, higher is better.
    fun score(artist: String, title: String, durationSec: Int, album: String, c: Candidate): Double =
        scoreTags(tagsOf(artist, title), durationSec, album, c)

    // Plain artist and title (already the song's own) as cleaned tags.
    fun tagsOf(artist: String, title: String): SongTags.Clean {
        val t = SongTags.cleanTitle(title).ifEmpty { title.trim() }
        val a = SongTags.splitArtists(artist)
        return SongTags.Clean(listOf(t).filter { it.isNotBlank() }, a, a.take(1).map { SongTags.Query(it, t) })
    }

    // 2.5.3: the rule for cleaned tags (SongTags), covers and lyrics alike.
    fun scoreTags(tags: SongTags.Clean, durationSec: Int, album: String, c: Candidate): Double {
        if (isGenericPicture(c.artUrl)) return 0.0
        if (tags.titles.isEmpty()) return 0.0
        if (c.artist.isBlank() && c.title.isBlank()) {
            // A page title where artist and title are not separated: only with an artist of our own.
            if (c.combined.isBlank() || tags.artists.isEmpty()) return 0.0
            val ours = versionsIn(versionKey(tags.title))
            if (versionsIn(versionKey(c.combined)) != ours) return 0.0
            if (tags.artists.none { a -> tags.titles.any { t -> combinedMatches(a, t, c.combined) } }) return 0.0
            val d = durationBonus(durationSec, c.durationSec) ?: return 0.0
            return 1.5 + d
        }
        val m = matchSong(tags, durationSec, c.artist, c.title, c.durationSec)
        if (m <= 0.0) return 0.0
        val a = if (album.isNotBlank() && c.album.isNotBlank() && Translit.sameName(album, c.album)) 0.3 else 0.0
        return m + a
    }

    // 2.5.2: the same rule for a lyrics answer (no picture to check).
    fun sameSong(artist: String, title: String, durationSec: Int, theirArtist: String, theirTitle: String, theirDurationSec: Int): Boolean =
        matchSong(tagsOf(artist, title), durationSec, theirArtist, theirTitle, theirDurationSec) > 0.0

    // 2.5.3: whether an answer (artist, title, length) is this song.
    //  - the same version (a remix, live or instrumental is never the original;
    //    "Original Mix" counts as the original);
    //  - the lengths within 3 s when both are known (always);
    //  - the cleaned title exactly one of our titles (Persian letter forms
    //    and Finglish folded; "Gol Pari 2" is not "Gol Pari");
    //  - and one of our artists among theirs ("Big Shaggy" in "Big Shaggy,
    //    Hatam, Masoud"; "Fadaei" in "Ashkan Fadaei").
    // When the song has no artist at all (unknown), the exact title with both
    // lengths known and within 3 s is enough, or a title tag that is exactly
    // their title and artist ("Dele Por Tiem") with the lengths within 3 s.
    // A tag artist that names someone else is overruled by the length only when
    // the title itself names a different artist (an uploader in the artist tag).
    fun matchSong(tags: SongTags.Clean, durationSec: Int, theirArtist: String, theirTitle: String, theirDurationSec: Int): Double {
        if (tags.titles.isEmpty() || theirTitle.isBlank()) return 0.0
        // 2.5.4: their own artist in front of their title is not part of it
        // ("TM BAX-LALEH (OFFICIAL VIDEO) www.tmbax.dk" by TM BAX is "LALEH").
        val theirClean = SongTags.theirTitle(theirTitle, theirArtist)
        if (versionsIn(versionKey(theirTitle)) != versionsIn(versionKey(tags.title))) return 0.0
        val d = durationBonus(durationSec, theirDurationSec) ?: return 0.0
        val theirBase = baseTitle(theirClean)
        val titleOk = tags.titles.any { sameTitle(baseTitle(it), theirBase) }
        if (titleOk) {
            if (tags.artists.isNotEmpty()) {
                if (theirArtist.isNotBlank() && SongTags.artistsOverlap(tags.artists, theirArtist)) return 2.0 + d
                // The artist tag is likely the uploader (the title names another
                // artist): the exact cleaned title with both lengths known and
                // within 3 s is enough (the LRCLIB ?q=<title> retry). Only the
                // main title counts here, never another spelling of it, and
                // never a title that is one of our artists' names (2.5.3 took
                // LRCLIB's songs named "Benji" for "Benji Ft Koorosh - Bade To").
                val mainOk = sameTitle(baseTitle(tags.title), theirBase) &&
                    tags.artists.none { a -> sameTitle(TextNorm.searchKey(a), theirBase) }
                return if (tags.artistTagDoubtful && mainOk && d > 0.0 && baseTitle(tags.title).replace(" ", "").length >= 4) 1.0 + d else 0.0
            }
            return if (d > 0.0 && baseTitle(tags.title).replace(" ", "").length >= 4) 1.0 + d else 0.0
        }
        if (tags.artists.isEmpty() && d > 0.0 && theirArtist.isNotBlank()) {
            val theirArtists = SongTags.splitArtists(theirArtist).ifEmpty { listOf(theirArtist) }
            if (tags.titles.any { t -> theirArtists.any { a -> combinedMatches(a, theirBase, t) } }) return 1.0 + d
        }
        return 0.0
    }

    // Version words are looked for without "Original Mix" / "Original Version" (that is the original).
    private fun versionKey(s: String): String =
        TextNorm.searchKey(s).replace(Regex("\\boriginal (?:mix|version)\\b"), " ")

    // null when both lengths are known and differ by more than 3 s.
    private fun durationBonus(ours: Int, theirs: Int): Double? = when {
        ours <= 0 || theirs <= 0 -> 0.0
        kotlin.math.abs(ours - theirs) <= 3 -> 0.5
        else -> null
    }

    // 2.5.4: "Version" next to another version word adds nothing ("Acoustic
    // Version" = "Acoustic"), and a leaked, canceled or unreleased version is
    // one kind ("Canceled Version" = "Lekead Version"), never the released song.
    private val unreleasedWords = listOf("leaked", "lekead", "leak", "canceled", "cancelled", "unreleased")

    fun versionsIn(key: String): Set<String> {
        val padded = " $key "
        val out = versionWords.filter { padded.contains(" $it ") }.toMutableSet()
        if ("version" in out && unreleasedWords.any { padded.contains(" $it ") }) out += "unreleased"
        if (out.size > 1) out -= "version"
        return out
    }

    fun versionsOf(title: String): Set<String> = versionsIn(versionKey(title))

    // "Song (feat. X) [Remastered]" -> "song". A version note in brackets is
    // kept out of the name here but still checked by versionsIn.
    fun baseTitle(s: String): String =
        TextNorm.searchKey(
            s.replace(Regex("[\\[(].*?[\\])]"), " ")
                .replace(Regex("(?i)\\s(feat|ft)\\.?\\s.*"), "")
                .replace(Regex("\\s-\\s.*"), ""),
        )

    fun sameTitle(a: String, b: String): Boolean = a.isNotEmpty() && (a == b || Translit.sameName(a, b))

    fun artistsOf(s: String): List<String> =
        TextNorm.searchKey(s.replace(Regex("(?i)\\s(feat|ft|featuring|x)\\.?\\s"), ",").replace(Regex("\\s(و|and|&)\\s"), ","))
            .let { listOf(it) + s.split(',', '&', '،', '/', ';').map { p -> TextNorm.searchKey(p) } }
            .map { it.trim() }.filter { it.isNotEmpty() }.distinct()

    fun sameArtist(a: String, b: String): Boolean = SongTags.artistsOverlap(SongTags.splitArtists(a).ifEmpty { listOf(a) }, b)

    // The words of a page title, without "download song ... named", must be
    // exactly the artist's and the title's words (either order).
    fun combinedMatches(artist: String, title: String, combined: String): Boolean {
        val words = TextNorm.searchKey(combined).split(' ').filter { it.isNotEmpty() && it !in pageWords }
        val a = TextNorm.searchKey(artist).split(' ').filter { it.isNotEmpty() && it !in pageWords }
        val t = baseTitle(title).split(' ').filter { it.isNotEmpty() && it !in pageWords }
        if (a.isEmpty() || t.isEmpty()) return false
        fun eq(x: List<String>, y: List<String>) = x.size == y.size && x.indices.all { x[it] == y[it] || Translit.sameName(x[it], y[it]) }
        fun joinedEq(x: List<String>, y: List<String>) = Translit.sameName(x.joinToString(" "), y.joinToString(" ")) && Translit.skeleton(x.joinToString("")).length >= 4
        return eq(words, a + t) || eq(words, t + a) || joinedEq(words, a + t) || joinedEq(words, t + a)
    }
}

// Finglish <-> Persian: both sides reduced to a consonant skeleton. Vowels
// (and ا ع و ی, which are vowels as often as not) are left out, letters that
// sound alike fold together (ث س ص -> s, ز ذ ض ظ -> z, ق غ -> gh, ت ط -> t,
// ح ه -> h), doubled letters collapse and a word-final silent "h" drops.
object Translit {
    private val fa: Map<Char, String> = buildMap {
        "اآعءأإئؤویى".forEach { put(it, "") }
        put('ب', "b"); put('پ', "p"); put('ت', "t"); put('ط', "t"); put('ث', "s"); put('س', "s"); put('ص', "s")
        put('ج', "j"); put('چ', "ch"); put('ح', "h"); put('ه', "h"); put('خ', "kh"); put('د', "d")
        put('ذ', "z"); put('ز', "z"); put('ض', "z"); put('ظ', "z"); put('ر', "r"); put('ژ', "zh"); put('ش', "sh")
        put('غ', "gh"); put('ق', "gh"); put('ف', "f"); put('ک', "k"); put('گ', "g"); put('ل', "l"); put('م', "m"); put('ن', "n")
    }

    fun isPersian(s: String) = s.any { it in '\u0600'..'\u06FF' }

    private fun wordTokens(w: String): List<String> {
        val out = ArrayList<String>()
        var i = 0
        while (i < w.length) {
            val c = w[i]
            val two = if (i + 1 < w.length) w.substring(i, i + 2) else ""
            when {
                c in fa -> { fa.getValue(c).takeIf { it.isNotEmpty() }?.let(out::add); i++ }
                two in setOf("kh", "sh", "ch", "zh", "gh") -> { out += two; i += 2 }
                c in "aeiouyvw" -> i++
                c == 'q' -> { out += "gh"; i++ }
                c == 'c' -> { out += "k"; i++ }
                c == 'x' -> { out += "k"; out += "s"; i++ }
                c in 'a'..'z' || c.isDigit() -> { out += c.toString(); i++ }
                else -> i++
            }
        }
        // Collapse doubles, drop a final silent h on longer words.
        val d = out.filterIndexed { k, t -> k == 0 || out[k - 1] != t }.toMutableList()
        if (d.size >= 3 && d.last() == "h") d.removeAt(d.lastIndex)
        return d
    }

    fun skeleton(s: String): String =
        TextNorm.searchKey(s).split(' ').filter { it.isNotEmpty() }.joinToString("") { wordTokens(it).joinToString("") }

    // Same script: plain normalized equality. Different scripts: equal
    // skeletons of at least two sounds.
    fun sameName(a: String, b: String): Boolean {
        val x = TextNorm.searchKey(a)
        val y = TextNorm.searchKey(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y || x.replace(" ", "") == y.replace(" ", "")) return true
        val px = isPersian(x)
        val py = isPersian(y)
        val sx = skeleton(x)
        val sy = skeleton(y)
        // Two Persian spellings must be equal as written; two Finglish ones
        // ("Yeganeh"/"Yegane") or Finglish against Persian may differ in vowels.
        return when {
            px && py -> false
            !px && !py -> sx.length >= 4 && sx == sy
            // "VOODOO"/"وودو" reduce to one sound; the Latin side must still be a real word.
            else -> sx.isNotEmpty() && sx == sy && (if (px) y else x).replace(" ", "").length >= 3
        }
    }
}
