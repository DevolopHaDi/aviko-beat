package com.avikobeat.app.data

// 2.5.3: what a phone song's tags really say, for the online cover and
// lyrics lookups. Real tags from download sites carry the artist inside the
// title ("Big Shaggy - Pole Rap (Official Music Video)"), a Persian copy of
// the title in brackets, the uploader or site as the artist ("Moltafet"),
// the same artist several times ("Amir Tataloo, Amir Tataloo, Hasan Baba,")
// or "unknown". Cleaned here once, used by both lookups and by their
// matching rule (CoverMatch.matchSong).
object SongTags {
    data class Query(val artist: String, val title: String)

    // titles: the cleaned title first, then other spellings (the Persian copy
    // in brackets, the file name's title). artists: every artist the tags or
    // the title name, best first (deduplicated, never "unknown").
    // queries: (artist, title) pairs to ask the sources with, best first.
    // artistTagDoubtful: the title names its own artist ("Fadaei - Migiri") and
    // the artist tag names someone else ("Moltafet"), so the tag is likely the
    // uploader or the site; an exact title with both lengths within 3 s may
    // then stand in for an artist match (CoverMatch.matchSong).
    data class Clean(val titles: List<String>, val artists: List<String>, val queries: List<Query>, val artistTagDoubtful: Boolean = false) {
        val title: String get() = titles.firstOrNull().orEmpty()
        val artist: String get() = artists.firstOrNull().orEmpty()
    }

    private val unknownNames = setOf(
        "unknown", "unknown artist", "<unknown>", "هنرمند ناشناس", "ناشناس", "ناشناخته", "خواننده ناشناس", "various artists", "artist",
    )

    fun isUnknown(s: String): Boolean {
        val k = s.trim().trim(',', '،', ';', '-', '.').trim()
        return k.isEmpty() || LibraryGrouping.isUnknown(k) || TextNorm.fold(k).replace(Regex("\\s+"), " ") in unknownNames.map { TextNorm.fold(it) }
    }

    private val marks = Regex("[\\u064B-\\u065F\\u0670\\u0640]")
    private fun persian(s: String): String =
        marks.replace(s, "").replace('ي', 'ی').replace('ى', 'ی').replace('ك', 'ک').replace(Regex("\\s+"), " ").trim()

    private const val TLD = "(?:com|ir|net|org|info|me|co|io|fm|biz|xyz|app)"
    private val fromSite = Regex("(?i)\\b(?:from|by|@)\\s+(?:www\\.)?[a-z0-9-]+\\.$TLD\\b")
    private val domain = Regex("(?i)\\b(?:www\\.)?[a-z0-9-]+\\.$TLD\\b")
    private val handle = Regex("@[\\p{L}\\p{N}_.]+")
    private val persianTail = Regex("[(\\[]\\s*([^()\\[\\]]*[\\u0600-\\u06FF][^()\\[\\]]*?)\\s*[)\\]]\\s*$")
    private val junkBracket = Regex(
        "(?i)[(\\[{【]\\s*(?:official\\s*(?:music\\s*)?(?:video|audio|clip|visuali[sz]er|lyric\\s*video)?|lyrics?\\s*video|lyric|lyrics|audio|video|music\\s*video|" +
            "visuali[sz]er|hq|hd|4k|mp3|\\d{2,3}\\s*(?:kbps|k)?|explicit|clean|new|جدید|موزیک\\s*ویدیو|کیفیت\\s*\\d+|[^\\])}】]*\\.$TLD|)\\s*[)\\]}】]",
    )
    private val junkWords = Regex("(?i)\\b(?:official\\s+(?:music\\s+)?(?:video|audio)|lyrics?\\s+video|music\\s+video)\\b")
    private val bitrate = Regex("(?i)\\b(?:320|256|192|128|64)\\s*(?:kbps|k)\\b|\\((?:320|256|192|128|64)\\)|\\b(?:320|128)\\b(?=\\s*$)")
    private val leadingNumber = Regex("^\\d{1,3}\\s*[-._)]\\s+|^\\d{1,3}\\s*[._)]\\s*")
    private val feat = Regex("(?i)\\s*[(\\[]?\\s*(?:\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|همراه با|به همراهی|با حضور)\\s[^)\\]]*[)\\]]?\\s*$")
    private val persianJunk = Regex("^\\s*(?:دانلود\\s+)?آهنگ\\s+(?:جدید\\s+)?")
    private val dash = Regex("\\s+[-–—]\\s+|\\s*[–—]\\s*")

    // Words after " - " that are a version or a note, not a title: "Kish - Live".
    private val notATitle = Regex(
        "(?i)^(?:live|remix|rmx|acoustic|instrumental|karaoke|remaster(?:ed)?(?:\\s*\\d{4})?|\\d{4}\\s*remaster(?:ed)?|radio\\s*edit|edit|version|demo|" +
            "sped\\s*up|slowed(?:\\s*\\+?\\s*reverb)?|original\\s*mix|extended(?:\\s*mix)?|بی\\s*کلام|ریمیکس|لایو|اجرای\\s*زنده|.*\\b(?:mix|version|remix)\\b.*)$",
    )

    // One title cleaned: brackets with notes, sites, bitrate, track number,
    // "feat." guests. A version note in brackets ("(Remix)") is kept, so the
    // matching still tells a remix from the original; numbers that are part
    // of the name ("Gol Pari 2") stay.
    fun cleanTitle(raw: String): String {
        var s = raw.replace('_', ' ')
        s = fromSite.replace(s, " ")
        s = junkBracket.replace(s, " ")
        s = junkWords.replace(s, " ")
        s = domain.replace(s, " ")
        s = handle.replace(s, " ")
        s = bitrate.replace(s, " ")
        s = feat.replace(s, "")
        s = persianJunk.replace(s, "")
        s = s.replace(Regex("[(\\[]\\s*[)\\]]"), " ")
        s = leadingNumber.replace(s.trim(), "")
        return persian(s).trim(' ', '-', '.', '|', ',', '–', '—')
    }

    // Every artist named in an artist tag, deduplicated: "A, A, B," -> A, B;
    // "A feat. B", "A & B", "A x B", "A و B" -> A, B.
    fun splitArtists(raw: String): List<String> {
        if (raw.isBlank()) return emptyList()
        var s = fromSite.replace(raw, " ")
        s = Regex("[(\\[][^)\\]]*[)\\]]").replace(s, " ")
        s = domain.replace(s, " ")
        s = handle.replace(s, " ")
        val parts = s.split(Regex("(?i)\\s*(?:,|،|;|/|&|\\+|\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|\\bx\\b|\\bvs\\.?|\\band\\b|\\sو\\s|همراه با|با حضور)\\s*"))
        val out = LinkedHashMap<String, String>()
        for (p in parts) {
            val a = persian(p).trim(' ', '-', '.', '|', ',')
            if (a.isEmpty() || isUnknown(a)) continue
            out.putIfAbsent(TextNorm.searchKey(a), a)
        }
        return out.values.toList()
    }

    // Whether two artist names are the same person: equal after folding,
    // Finglish against Persian through the skeleton, or one's words all
    // inside the other's ("Fadaei" / "Ashkan Fadaei").
    fun sameArtistName(a: String, b: String): Boolean {
        val x = TextNorm.searchKey(a)
        val y = TextNorm.searchKey(b)
        if (x.isEmpty() || y.isEmpty()) return false
        if (x == y || Translit.sameName(x, y)) return true
        val xs = x.split(' ').filter { it.isNotEmpty() }
        val ys = y.split(' ').filter { it.isNotEmpty() }
        val (small, big) = if (xs.size <= ys.size) xs to ys else ys to xs
        if (small.size == big.size) return false
        // Each word of the shorter name is a real name word (3+ letters) found in the longer one.
        return small.all { w -> w.length >= 3 && !w.all(Char::isDigit) && big.any { it == w || Translit.sameName(it, w) } }
    }

    fun artistsOverlap(ours: List<String>, theirs: String): Boolean {
        val ys = splitArtists(theirs).ifEmpty { listOf(theirs) }
        return ours.any { x -> ys.any { y -> sameArtistName(x, y) } }
    }

    fun clean(rawTitle: String, rawArtist: String, path: String = ""): Clean {
        val titles = ArrayList<String>()
        val artists = ArrayList<String>()
        val queries = ArrayList<Query>()
        var doubtful = false
        fun addTitle(t: String) { if (t.isNotBlank() && titles.none { TextNorm.searchKey(it) == TextNorm.searchKey(t) }) titles += t }
        fun addArtist(a: String) { if (a.isNotBlank() && !isUnknown(a) && artists.none { TextNorm.searchKey(it) == TextNorm.searchKey(a) }) artists += a }

        val tagsAreFileName = path.isNotBlank() && FilenameParser.looksLikeFileName(rawTitle, path)
        val tagArtists = splitArtists(rawArtist)
        if (!tagsAreFileName && rawTitle.isNotBlank()) {
            var t = rawTitle
            // A Persian copy of a Latin title at the end, in brackets.
            var persianCopy: String? = null
            persianTail.find(t)?.let { m ->
                val before = t.substring(0, m.range.first)
                if (before.any { it in 'A'..'Z' || it in 'a'..'z' }) { persianCopy = m.groupValues[1]; t = before }
            }
            val (titleArtist, title) = splitTitle(cleanTitleKeepDash(t))
            val tagMatches = titleArtist != null && tagArtists.any { a -> splitArtists(titleArtist).any { sameArtistName(a, it) } }
            val fromTitle = titleArtist?.let { splitArtists(it) }.orEmpty()
            if (titleArtist != null && !tagMatches) {
                if (tagArtists.isNotEmpty() && fromTitle.isNotEmpty()) doubtful = true
                fromTitle.forEach(::addArtist)
                tagArtists.forEach(::addArtist)
            } else {
                tagArtists.forEach(::addArtist)
                fromTitle.forEach(::addArtist)
            }
            addTitle(cleanTitle(title))
            // The tag artist does not match the name before the dash: the
            // whole title may be the name ("Love - Hate"), kept as a spelling.
            if (titleArtist != null && tagArtists.isNotEmpty() && !tagMatches) addTitle(cleanTitle(t))
            var persianQuery: Query? = null
            persianCopy?.let { pc ->
                val (pa, pt) = splitTitle(cleanTitleKeepDash(pc))
                val ptc = cleanTitle(pt)
                addTitle(ptc)
                val pas = pa?.let { splitArtists(it) }.orEmpty()
                pas.forEach(::addArtist)
                pas.firstOrNull()?.let { if (ptc.isNotEmpty()) persianQuery = Query(it, ptc) }
            }
            // Half-spaces as spaces: another spelling LRCLIB sometimes has.
            titles.toList().forEach { if ('\u200C' in it) addTitle(it.replace('\u200C', ' ')) }
            val first = titles.firstOrNull()
            if (first != null) {
                for (a in artists.filter { Translit.isPersian(it) == Translit.isPersian(first) }.take(2).ifEmpty { artists.take(1) }) queries += Query(a, first)
            }
            persianQuery?.let { queries += it }
        }
        // The file name: when the tags are the file name, have no artist, or
        // are only in Persian (LRCLIB and Deezer list most Persian songs in Finglish).
        val name = path.substringAfterLast('/')
        val persianOnly = rawTitle.isNotBlank() && Translit.isPersian(rawTitle + rawArtist) && (rawTitle + rawArtist).none { it in 'A'..'Z' || it in 'a'..'z' }
        if (name.isNotBlank() && (tagsAreFileName || artists.isEmpty() || persianOnly)) {
            val g = FilenameParser.parse(name)
            val ga = splitArtists(g.artist)
            val gt = cleanTitle(g.title)
            if (gt.isNotEmpty()) {
                addTitle(gt)
                ga.forEach(::addArtist)
                ga.firstOrNull()?.let { queries += Query(it, gt) }
            }
        }
        return Clean(titles, artists, queries.distinct().take(4), doubtful)
    }

    // Like cleanTitle, but the " - " between an artist and a title stays.
    private fun cleanTitleKeepDash(raw: String): String {
        var s = raw.replace('_', ' ')
        s = fromSite.replace(s, " ")
        s = junkBracket.replace(s, " ")
        s = junkWords.replace(s, " ")
        s = domain.replace(s, " ")
        s = handle.replace(s, " ")
        s = s.replace(Regex("[(\\[]\\s*[)\\]]"), " ")
        s = leadingNumber.replace(s.trim(), "")
        return s.replace(Regex("\\s+"), " ").trim(' ', '.', '|', ',')
    }

    // "Artist - Title" -> (Artist, Title); "Title - Live" stays whole.
    fun splitTitle(s: String): Pair<String?, String> {
        val m = dash.find(s) ?: return null to s
        val left = s.substring(0, m.range.first).trim()
        val right = s.substring(m.range.last + 1).trim()
        if (left.isEmpty() || right.isEmpty() || left.all { it.isDigit() } || notATitle.matches(TextNorm.fold(right).trim())) return null to s
        if (isUnknown(left)) return null to right
        return left to right
    }
}
