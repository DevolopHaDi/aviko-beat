package com.avikobeat.app.lyrics

// 2.5.3: each lyric line is laid out in its own direction, whatever the
// app's language: the first strong character decides (Unicode bidi rule P2:
// Latin, Finglish and English are left-to-right; Persian and Arabic
// right-to-left). A left-to-right line is aligned left and its sung part
// fills from the left; a right-to-left line is aligned right and fills from
// the right. A song with both kinds of lines handles each line on its own.
// Used by the lyrics view of the player (synced and plain lyrics) and the
// lyrics editor's preview.
object LyricsDirection {
    // Character.DIRECTIONALITY_*_ISOLATE (Unicode 6.3), by value: the named
    // constants are newer than the app's lowest Android version.
    private const val LRI: Byte = 19
    private const val RLI: Byte = 20
    private const val FSI: Byte = 21
    private const val PDI: Byte = 22

    // true = right-to-left, false = left-to-right, null = no strong
    // character (numbers, punctuation, an empty line). Text inside bidi
    // isolates (LRI/RLI/FSI ... PDI) is skipped, as rule P2 says.
    fun firstStrongRtl(text: String): Boolean? {
        var isolate = 0
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            i += Character.charCount(cp)
            when (Character.getDirectionality(cp)) {
                LRI, RLI, FSI -> isolate++
                PDI -> if (isolate > 0) isolate--
                Character.DIRECTIONALITY_LEFT_TO_RIGHT,
                Character.DIRECTIONALITY_LEFT_TO_RIGHT_EMBEDDING,
                Character.DIRECTIONALITY_LEFT_TO_RIGHT_OVERRIDE -> if (isolate == 0) return false
                Character.DIRECTIONALITY_RIGHT_TO_LEFT,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_ARABIC,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_EMBEDDING,
                Character.DIRECTIONALITY_RIGHT_TO_LEFT_OVERRIDE -> if (isolate == 0) return true
            }
        }
        return null
    }

    fun isRtl(text: String, fallback: Boolean = false): Boolean = firstStrongRtl(text) ?: fallback

    // One direction per line. A line with no letters ("...", "♪", "2x")
    // takes the line before it (or, at the top, the next line with letters),
    // so it sits on the same side as its neighbours; a song with no letters
    // at all is left-to-right.
    fun of(lines: List<String>): List<Boolean> {
        val own = lines.map { firstStrongRtl(it) }
        val out = ArrayList<Boolean>(lines.size)
        var last: Boolean? = null
        for (k in own.indices) {
            val d = own[k] ?: last ?: own.drop(k + 1).firstOrNull { it != null } ?: false
            out += d
            last = d
        }
        return out
    }

    // The part of a line drawn bright when `fraction` of it is sung. `spans`
    // are the left and right edges of the line's rows as laid out (a long
    // line wraps). The rows fill one after another, each from its start
    // side: the left edge for a left-to-right line, the right edge for a
    // right-to-left one. Returns one (x0, x1) per row that shows some fill.
    fun reveal(spans: List<Pair<Float, Float>>, fraction: Float, rtl: Boolean): List<Pair<Float, Float>> {
        val total = spans.sumOf { (l, r) -> (r - l).toDouble().coerceAtLeast(0.0) }.toFloat()
        var left = fraction.coerceIn(0f, 1f) * total
        val out = ArrayList<Pair<Float, Float>>()
        for ((l, r) in spans) {
            val w = (r - l).coerceAtLeast(0f)
            val take = left.coerceIn(0f, w)
            left -= take
            if (take <= 0f) break
            out += if (rtl) (r - take) to r else l to (l + take)
        }
        return out
    }
}

// How much of a synced line is sung at a position: word by word when the
// line has word times (by letters, so a long word takes longer to fill),
// otherwise across most of the line's time.
object LyricsFill {
    fun fraction(lyrics: Lyrics.Synced, i: Int, posMs: Long): Float {
        val line = lyrics.lines[i]
        val end = lyrics.endOf(i)
        if (line.words.isNotEmpty()) {
            val total = line.words.sumOf { it.text.length }.coerceAtLeast(1)
            var before = 0
            for ((k, w) in line.words.withIndex()) {
                val wEnd = line.words.getOrNull(k + 1)?.startMs ?: end
                if (posMs < w.startMs) return before.toFloat() / total
                if (posMs < wEnd) {
                    val f = (posMs - w.startMs).toFloat() / (wEnd - w.startMs).coerceAtLeast(1)
                    return (before + w.text.length * f) / total
                }
                before += w.text.length
            }
            return 1f
        }
        val span = ((end - line.timeMs) * 0.85f).coerceAtLeast(400f)
        return ((posMs - line.timeMs) / span).coerceIn(0f, 1f)
    }
}
