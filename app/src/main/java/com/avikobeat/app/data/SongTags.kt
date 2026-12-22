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

    private const val TLD = "(?:com|ir|net|org|info|me|co|io|fm|biz|xyz|app|dk|de|uk|tv|cc|us|se|nl|fr|ru|ws|to|eu|ca|au|in|tk)"
    private val fromSite = Regex("(?i)\\b(?:from|by|@)\\s+(?:www\\.)?[a-z0-9-]+\\.$TLD\\b")
    // 2.5.4: "www.tmbax.dk" and any other www. address too.
    private val domain = Regex("(?i)\\bwww\\.[a-z0-9.-]+[a-z]|\\b[a-z0-9-]+\\.$TLD\\b(?!\\.)")
    private val handle = Regex("@[\\p{L}\\p{N}_.]+")
    private val persianTail = Regex("[(\\[]\\s*([^()\\[\\]]*[\\u0600-\\u06FF][^()\\[\\]]*?)\\s*[)\\]]\\s*$")
    private val junkBracket = Regex(
        "(?i)[(\\[{【]\\s*(?:official\\s*(?:music\\s*)?(?:video|audio|clip|visuali[sz]er|lyric\\s*video)?|lyrics?\\s*video|lyric|lyrics|audio|video|music\\s*video|" +
            "visuali[sz]er|hq|hd|4k|mp3|\\d{2,3}\\s*(?:kbps|k)?|explicit|clean|new|leaked|leak|جدید|موزیک\\s*ویدیو|کیفیت\\s*\\d+|[^\\])}】]*\\.$TLD|)\\s*[)\\]}】]",
    )
    // Notes without brackets: "OFFICIAL AUDIO", "Official Music Video", "LEAKED".
    private val junkWords = Regex("(?i)\\b(?:official\\s+(?:music\\s+)?(?:video|audio|clip)|lyrics?\\s+video|music\\s+video|leaked)\\b")
    // Quotes around a title: "Benji - \"Bade To\"".
    private val quotes = Regex("[\"“”„«»]")
    private val bitrate = Regex("(?i)\\b(?:320|256|192|128|64)\\s*(?:kbps|k)\\b|\\((?:320|256|192|128|64)\\)|\\b(?:320|128)\\b(?=\\s*$)")
    private val leadingNumber = Regex("^\\d{1,3}\\s*[-._)]\\s+|^\\d{1,3}\\s*[._)]\\s*")
    private val feat = Regex("(?i)\\s*[(\\[]?\\s*(?:\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|همراه با|به همراهی|با حضور)\\s[^)\\]]*[)\\]]?\\s*$")
    private val persianJunk = Regex("^\\s*(?:دانلود\\s+)?آهنگ\\s+(?:جدید\\s+)?")
    private val dash = Regex("\\s+[-–—]\\s+|\\s*[–—]\\s*")
    // A version note in brackets anywhere in the title ("( Acoustic)"), kept
    // on every title asked with, so an acoustic song never takes the original.
    private val versionNote = Regex(
        "(?i)[(\\[]\\s*([^()\\[\\]]*\\b(?:acoustic|remix|rmx|live|instrumental|unplugged|version|slowed|sped\\s*up|reverb|demo)\\b[^()\\[\\]]*?)\\s*[)\\]]",
    )

    // 2.5.4: an artist tag that is the uploader's channel or a site, not a
    // singer: "Radio Javan", "... Official Channel", "... Music", "... TV",
    // an @handle ("debabaaa@"), an address. Treated as no artist; the title
    // then names the artist.
    private val channels = setOf("radio javan", "radiojavan", "rj", "rj music", "radio javan music", "pmc", "manoto", "bbc persian", "upmusic", "upmusics", "mytehranmusic", "melovaz", "nex1music", "musicfa", "ahangify")
    private val channelEnd = Regex("(?i)\\s*(?:\\bofficial\\s+channel|\\bofficial\\s+music|\\bofficial|\\bmusic|\\btv|\\bchannel|\\brecords|\\bvevo)\\s*$")

    fun isChannel(raw: String): Boolean {
        val s = raw.trim()
        if (s.isEmpty()) return false
        if ('@' in s || Regex("(?i)https?://|\\bwww\\.").containsMatchIn(s) || domain.containsMatchIn(s)) return true
        if (TextNorm.fold(s).replace(Regex("\\s+"), " ").trim() in channels) return true
        return channelEnd.containsMatchIn(s) && channelEnd.replace(s, "").isNotBlank()
    }

    // The name left of "Official Channel" ("Hassan Shamaizadeh"), when there is one.
    fun channelStem(raw: String): String? {
        if ('@' in raw || domain.containsMatchIn(raw)) return null
        var s = raw.trim()
        repeat(2) { s = channelEnd.replace(s, "").trim() }
        if (s.isEmpty() || TextNorm.fold(s) in channels || s.length < 3) return null
        return s.takeIf { it != raw.trim() }
    }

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
        s = quotes.replace(s, " ")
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
        val parts = s.split(Regex("(?i)\\s*(?:,|،|;|/|&|\\+|\\bfeat\\.?|\\bft\\.?|\\bfeaturing\\b|\\bx\\b|\\bvs\\.?|\\band\\b|\\sو\\s|\\sفیت\\s|\\sفت\\s|همراه با|با حضور)\\s*"))
        val out = LinkedHashMap<String, String>()
        for (p in parts) {
            val a = persian(p).trim(' ', '-', '.', '|', ',')
            if (a.isEmpty() || isUnknown(a) || isChannel(a)) continue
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

    // 2.5.4: one part of a title (the whole title, or one side of "|"),
    // split into the artist it names and its title: "Artist - Title",
    // "Artist-Title" when the left side is one of our artists ("TM BAX-LALEH"),
    // or the artist's name in front ("Hassan Shamaeezadeh Zendeh Bad Eshgh",
    // also in Persian letters) when it is one of our artists.
    data class Part(val artist: String?, val title: String)

    fun parsePart(raw: String, known: List<String>): Part {
        val k = cleanTitleKeepDash(raw)
        val (left, right) = splitTitle(k)
        if (left != null) return Part(left, right)
        // Glued "Artist-Title": only for an artist we already know.
        for (a in known) {
            val m = Regex("^\\s*" + Regex.escape(a) + "\\s*[-–—]\\s*(.+)$", RegexOption.IGNORE_CASE).find(k) ?: continue
            val rest = m.groupValues[1].trim()
            if (rest.isNotEmpty() && !notATitle.matches(TextNorm.fold(rest).trim())) return Part(a, rest)
        }
        // The artist's name in front, without a dash.
        val words = k.split(Regex("\\s+")).filter { it.isNotEmpty() }
        if (words.size >= 2 && known.isNotEmpty()) {
            for (n in minOf(5, words.size - 1) downTo 1) {
                val head = words.take(n).joinToString(" ")
                if (known.any { a -> TextNorm.searchKey(head) == TextNorm.searchKey(a) || (n >= 2 && Translit.sameName(head, a)) ||
                        (n == 1 && Translit.sameName(head, a) && Translit.isPersian(head) != Translit.isPersian(a)) }) {
                    return Part(head, words.drop(n).joinToString(" "))
                }
            }
        }
        return Part(null, k)
    }

    // A title cut at "|" ("Latin | Persian", "Title | Artists (Acoustic)").
    private fun parts(raw: String): List<String> =
        raw.split('|', '｜').map { it.trim() }.filter { it.isNotEmpty() }.ifEmpty { listOf(raw) }

    // A part that only lists artists: "Arta & Koorosh & Arman Miladi ( Acoustic)".
    private fun artistList(part: String): List<String>? {
        val bare = versionNote.replace(cleanTitleKeepDash(part), " ").trim()
        if (bare.isEmpty() || dash.containsMatchIn(bare)) return null
        if (!Regex("(?i)\\s(?:&|x|ft\\.?|feat\\.?|و)\\s|,|،").containsMatchIn(bare)) return null
        return splitArtists(bare).takeIf { it.size >= 2 }
    }

    // The version note of a whole title ("(Acoustic)"), or null.
    fun versionOf(raw: String): String? =
        versionNote.find(raw)?.groupValues?.get(1)?.replace(Regex("\\s+"), " ")?.trim()?.takeIf { it.isNotEmpty() }?.let { "($it)" }

    fun clean(rawTitle: String, rawArtist: String, path: String = ""): Clean {
        val titles = ArrayList<String>()
        val artists = ArrayList<String>()
        val queries = ArrayList<Query>()
        var doubtful = false
        fun isArtistName(t: String) = artists.any { TextNorm.searchKey(it) == TextNorm.searchKey(t) }
        fun addTitle(t: String) {
            if (t.isNotBlank() && !isArtistName(t) && titles.none { TextNorm.searchKey(it) == TextNorm.searchKey(t) }) titles += t
        }
        fun addArtist(a: String) { if (a.isNotBlank() && !isUnknown(a) && !isChannel(a) && artists.none { TextNorm.searchKey(it) == TextNorm.searchKey(a) }) artists += a }

        val tagsAreFileName = path.isNotBlank() && FilenameParser.looksLikeFileName(rawTitle, path)
        // An uploader's channel or a site in the artist tag is no artist (2.5.4);
        // "X Official Channel" still says who to look for in the title.
        val channel = isChannel(rawArtist)
        val tagArtists = if (channel) emptyList() else splitArtists(rawArtist)
        val hints = (tagArtists + listOfNotNull(if (channel) channelStem(rawArtist) else null)).distinct()
        if (!tagsAreFileName && rawTitle.isNotBlank()) {
            val version = versionOf(rawTitle)
            // A Persian copy of a Latin title at the end, in brackets, is one more part.
            val split = parts(rawTitle).flatMap { p ->
                val m = persianTail.find(p)
                val before = m?.let { p.substring(0, it.range.first) }
                if (m != null && before!!.any { it in 'A'..'Z' || it in 'a'..'z' }) listOf(before, m.groupValues[1]) else listOf(p)
            }
            // "Title | Artist & Artist (Acoustic)": that side names the artists.
            var listed: List<String> = emptyList()
            var titleParts = split
            if (split.size >= 2 && tagArtists.isEmpty()) {
                val i = split.indexOfFirst { artistList(it) != null }
                if (i >= 0 && split.indices.any { it != i && artistList(split[it]) == null }) {
                    listed = artistList(split[i])!!
                    titleParts = split.filterIndexed { j, _ -> j != i }
                }
            }
            val known = (hints + listed).distinct()
            val parsed = titleParts.map { parsePart(it, known) }
            val main = parsed.first()
            val titleArtist = main.artist
            val fromTitle = titleArtist?.let { splitArtists(it) }.orEmpty()
            val tagMatches = titleArtist != null && tagArtists.any { a -> fromTitle.any { sameArtistName(a, it) } }
            if (titleArtist != null && !tagMatches) {
                if (tagArtists.isNotEmpty() && fromTitle.isNotEmpty()) doubtful = true
                fromTitle.forEach(::addArtist)
                tagArtists.forEach(::addArtist)
            } else {
                tagArtists.forEach(::addArtist)
                fromTitle.forEach(::addArtist)
            }
            // The channel's own name, when the title names that artist too.
            if (channel) hints.filter { h -> fromTitle.any { sameArtistName(h, it) } }.forEach(::addArtist)
            listed.forEach(::addArtist)
            fun withVersion(t: String): String {
                val c = cleanTitle(t)
                return if (version != null && c.isNotEmpty() && versionOf(c) == null) "$c $version" else c
            }
            addTitle(withVersion(main.title))
            // The tag artist does not match the name before the dash: the
            // whole title may be the name ("Love - Hate"), kept as a spelling.
            // Never for a channel, and never a title that is only an artist
            // ("Benji Ft Koorosh - ..." cut at "Ft" gave "Benji": 2.5.3 then
            // took LRCLIB's songs named "Benji" for it).
            if (titleArtist != null && tagArtists.isNotEmpty() && !tagMatches) {
                val whole = cleanTitle(titleParts.first())
                if (dash.containsMatchIn(whole)) addTitle(whole)
            }
            val extra = ArrayList<Query>()
            for (p in parsed.drop(1)) {
                val pt = withVersion(p.title)
                addTitle(pt)
                val pas = p.artist?.let { splitArtists(it) }.orEmpty()
                pas.forEach(::addArtist)
                val qa = pas.firstOrNull() ?: artists.firstOrNull { Translit.isPersian(it) == Translit.isPersian(pt) }
                if (qa != null && pt.isNotEmpty()) extra += Query(qa, pt)
            }
            // Half-spaces as spaces: another spelling LRCLIB sometimes has.
            titles.toList().forEach { if ('\u200C' in it) addTitle(it.replace('\u200C', ' ')) }
            val first = titles.firstOrNull()
            if (first != null) {
                for (a in artists.filter { Translit.isPersian(it) == Translit.isPersian(first) }.take(2).ifEmpty { artists.take(1) }) queries += Query(a, first)
            }
            queries += extra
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
                ga.forEach(::addArtist)
                addTitle(gt)
                ga.firstOrNull()?.let { queries += Query(it, gt) }
            }
        }
        return Clean(titles, artists, queries.distinct().take(4), doubtful)
    }

    // A title from a source without its artist in front: "TM BAX-LALEH
    // (OFFICIAL VIDEO) www.tmbax.dk" by TM BAX is "LALEH"; "Hassan Shamaizadeh
    // - Nagoo" by Hassan Shamaizadeh is "Nagoo". Another name in front stays.
    fun theirTitle(title: String, artist: String): String {
        val known = splitArtists(artist).ifEmpty { listOf(artist.trim()) }.filter { it.isNotBlank() }
        val p = parsePart(title, known)
        val a = p.artist
        if (a == null || known.none { k -> splitArtists(a).ifEmpty { listOf(a) }.any { sameArtistName(k, it) } }) return cleanTitle(title).ifEmpty { title }
        return cleanTitle(p.title).ifEmpty { title }
    }

    // Like cleanTitle, but the " - " between an artist and a title stays.
    private fun cleanTitleKeepDash(raw: String): String {
        var s = raw.replace('_', ' ')
        s = quotes.replace(s, " ")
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
