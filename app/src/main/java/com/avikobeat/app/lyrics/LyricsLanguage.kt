package com.avikobeat.app.lyrics

import com.avikobeat.app.data.SongTags
import com.avikobeat.app.data.TextNorm
import com.avikobeat.app.data.Translit

// 2.5.4: a last check on online lyrics, after the title, artist, version
// and length already matched: the lyrics must be in a language the song can
// be in. A Persian song (Persian letters in its tags, a Persian channel such
// as Radio Javan as the uploader, or common Finglish words in its title) never
// gets lyrics that are plainly English or another European language's prose,
// and no song gets lyrics mostly in a script its tags do not use (Cyrillic,
// Greek, Hebrew, Devanagari, Thai, Chinese, Japanese, Korean). Showing nothing
// beats showing another song's words.
object LyricsLanguage {
    // Common function words of English, French, Spanish, Italian, German,
    // Portuguese and Turkish that are not also common Finglish words (no
    // "to", "man", "be", "in", "on", "na", "ma", "do", "are", "de", "tu", "ke").
    private val western = setOf(
        // English
        "the", "and", "you", "your", "you're", "i", "i'm", "i'll", "i've", "me", "my", "is", "it", "it's", "of", "that", "what", "we",
        "don't", "can't", "can", "all", "so", "know", "just", "like", "yeah", "baby", "when", "this", "with", "for", "but", "get",
        "got", "never", "want", "love", "she", "he", "they", "was", "were", "have", "will", "would", "there", "from", "up", "down",
        "feel", "time", "cause", "'cause", "wanna", "gonna", "now", "out", "how", "if", "way", "say", "said", "girl", "night",
        "make", "made", "going", "every", "nothing", "nobody", "oh", "ain't", "she's", "he's", "they're", "we're", "let", "back",
        "come", "where", "who", "why", "our", "them", "their", "his", "her", "been", "could", "should", "tell", "need",
        // French
        "le", "la", "les", "et", "je", "j'suis", "pas", "pour", "une", "est", "que", "qui", "dans", "mais", "c'est", "moi", "toi",
        "nous", "vous", "suis", "avec", "sur", "mon", "ton", "des", "du",
        // Spanish / Portuguese / Italian
        "el", "los", "las", "y", "es", "por", "con", "yo", "mi", "te", "lo", "una", "para", "como", "pero", "si", "eu", "não", "você",
        "che", "non", "il", "per", "sono", "della", "questa", "mai", "ti",
        // German
        "und", "ich", "nicht", "die", "der", "das", "ist", "du", "wir", "sie", "ein", "eine", "mit", "auf", "dich", "mich",
        // Turkish
        "bir", "ve", "değil", "ben", "sen", "bu", "gibi", "için",
    )

    // Finglish words common in Persian song titles.
    private val finglish = setOf(
        "eshgh", "eshq", "zendegi", "zendeh", "hamine", "bade", "mishe", "migiri", "dele", "delam", "delet", "khoda", "cheshmat",
        "chera", "joon", "jan", "azizam", "ghalb", "ghalbam", "yar", "yare", "bia", "boro", "mikham", "nemikham", "dooset", "doostet",
        "daram", "nadaram", "hamash", "shab", "roozaye", "akhe", "koocheye", "kooche", "aroosi", "miram", "nemiram", "ashegh",
        "asheghi", "asheghet", "negah", "baroon", "tanha", "tanhaei", "khaste", "khastam", "bekhand", "gerye", "rooya", "biya",
        "ghese", "eshghe", "manam", "toei", "kojaei", "bargard", "mamnoon", "shabe", "rooz", "dige", "hanooz", "harki", "resid",
    )

    private val persianOutlets = setOf("radio javan", "radiojavan", "rj", "manoto", "pmc", "bbc persian")

    // Whether the song is Persian by its own tags.
    fun persianSong(rawTitle: String, rawArtist: String, tags: SongTags.Clean): Boolean {
        if (Translit.isPersian(rawTitle) || Translit.isPersian(rawArtist)) return true
        if (TextNorm.fold(rawArtist).replace(Regex("\\s+"), " ").trim() in persianOutlets) return true
        val words = (tags.titles + rawTitle).flatMap { TextNorm.searchKey(it).split(' ') }.filter { it.isNotEmpty() }
        return words.any { it in finglish }
    }

    private enum class Script { LATIN, ARABIC, OTHER, NONE }

    private fun scriptOf(c: Char): Script = when {
        !c.isLetter() -> Script.NONE
        c in 'a'..'z' || c in 'A'..'Z' || c in '\u00C0'..'\u024F' -> Script.LATIN
        c in '\u0600'..'\u06FF' || c in '\u0750'..'\u077F' || c in '\uFB50'..'\uFDFF' || c in '\uFE70'..'\uFEFF' -> Script.ARABIC
        else -> Script.OTHER
    }

    private fun counts(s: String): Map<Script, Int> = s.groupingBy(::scriptOf).eachCount()

    // Share of Latin words that are common Western function words, among
    // lyrics that are mostly Latin letters; 0 when there are too few words.
    fun westernShare(text: String): Double {
        val c = counts(text)
        val letters = (c[Script.LATIN] ?: 0) + (c[Script.ARABIC] ?: 0) + (c[Script.OTHER] ?: 0)
        if (letters == 0 || (c[Script.LATIN] ?: 0) < letters * 0.8) return 0.0
        val words = Regex("[\\p{L}']+").findAll(text.lowercase().replace('’', '\'')).map { it.value.trim('\'') }.filter { it.isNotEmpty() }.toList()
        if (words.size < 20) return 0.0
        return words.count { it in western }.toDouble() / words.size
    }

    // The words of a lyrics answer.
    fun textOf(l: Lyrics): String = when (l) {
        is Lyrics.Plain -> l.text
        is Lyrics.Synced -> l.lines.joinToString("\n") { it.text }
    }

    // False when the lyrics plainly are in another language than the song.
    fun fits(rawTitle: String, rawArtist: String, tags: SongTags.Clean, lyrics: String): Boolean {
        val c = counts(lyrics)
        val total = (c[Script.LATIN] ?: 0) + (c[Script.ARABIC] ?: 0) + (c[Script.OTHER] ?: 0)
        if (total == 0) return true
        val ours = counts(rawTitle + " " + rawArtist + " " + tags.titles.joinToString(" ") + " " + tags.artists.joinToString(" "))
        // Mostly a script the song's own tags never use.
        if ((c[Script.OTHER] ?: 0) > total * 0.5 && (ours[Script.OTHER] ?: 0) == 0) return false
        // A Persian song with English (or French, Spanish...) prose.
        if (persianSong(rawTitle, rawArtist, tags) && westernShare(lyrics) >= WESTERN_SHARE) return false
        return true
    }

    const val WESTERN_SHARE = 0.10
}
