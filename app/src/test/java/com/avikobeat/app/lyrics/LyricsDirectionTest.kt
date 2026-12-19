package com.avikobeat.app.lyrics

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// 2.5.3: each lyric line in its own direction (first strong character),
// whatever the app's language; the sung part fills from the line's start.
class LyricsDirectionTest {
    private val rowLeft = 10f
    private val rowRight = 210f

    private fun wordLine(start: Long, vararg words: Pair<String, Long>) =
        LyricLine(start, words.joinToString("") { it.first }, words.map { LyricWord(it.first, it.second) })

    @Test fun firstStrongCharacterDecides() {
        assertEquals(false, LyricsDirection.firstStrongRtl("I love you"))
        assertEquals(false, LyricsDirection.firstStrongRtl("Dooset daram"))
        assertEquals(true, LyricsDirection.firstStrongRtl("دوستت دارم"))
        assertEquals(true, LyricsDirection.firstStrongRtl("كيميا")) // Arabic letter forms
        // Numbers and punctuation are weak: the first letter decides.
        assertEquals(false, LyricsDirection.firstStrongRtl("2x ... Baby"))
        assertEquals(true, LyricsDirection.firstStrongRtl("(2) «عشق»"))
        assertNull(LyricsDirection.firstStrongRtl("... 123 ♪"))
        // An isolate is skipped (Unicode rule P2).
        assertEquals(true, LyricsDirection.firstStrongRtl("\u2066Baby\u2069 من"))
    }

    @Test fun ltrLineHighlightsLeftToRight() {
        val line = wordLine(1000, "I " to 1000, "love " to 2000, "you" to 3000)
        val lyrics = Lyrics.Synced(listOf(line, LyricLine(4000, "next", emptyList())))
        val rtl = LyricsDirection.of(lyrics.lines.map { it.text })[0]
        assertEquals(false, rtl)
        var lastEnd = rowLeft
        for (t in listOf(1500L, 2100L, 2600L, 3200L, 3900L)) {
            val f = LyricsFill.fraction(lyrics, 0, t)
            val r = LyricsDirection.reveal(listOf(rowLeft to rowRight), f, rtl).single()
            assertEquals("starts at the left edge", rowLeft, r.first, 0.001f)
            assertTrue("grows to the right at $t", r.second > lastEnd)
            lastEnd = r.second
        }
        // Word by word: inside "love" the fill has passed "I " and not reached "you".
        val f = LyricsFill.fraction(lyrics, 0, 2500)
        assertTrue(f > 2f / 10 && f < 7f / 10)
    }

    @Test fun rtlLineHighlightsRightToLeft() {
        val line = wordLine(1000, "دوستت " to 1000, "دارم" to 2000)
        val lyrics = Lyrics.Synced(listOf(line, LyricLine(3000, "", emptyList())))
        val rtl = LyricsDirection.of(lyrics.lines.map { it.text })[0]
        assertEquals(true, rtl)
        var lastStart = rowRight
        for (t in listOf(1200L, 1800L, 2300L, 2900L)) {
            val r = LyricsDirection.reveal(listOf(rowLeft to rowRight), LyricsFill.fraction(lyrics, 0, t), rtl).single()
            assertEquals("starts at the right edge", rowRight, r.second, 0.001f)
            assertTrue("grows to the left at $t", r.first < lastStart)
            lastStart = r.first
        }
    }

    @Test fun wrappedLineFillsRowAfterRow() {
        val rows = listOf(0f to 100f, 0f to 60f)
        // Left to right: the first row whole, then the second from its left.
        assertEquals(listOf(0f to 100f, 0f to 30f), LyricsDirection.reveal(rows, 130f / 160f, false))
        // Right to left: each row from its right edge.
        assertEquals(listOf(0f to 100f, 30f to 60f), LyricsDirection.reveal(rows, 130f / 160f, true))
        assertTrue(LyricsDirection.reveal(rows, 0f, false).isEmpty())
    }

    @Test fun mixedSongEachLineOnItsOwn() {
        val lines = listOf("دلم برات تنگه", "Baby I miss you", "Baby من عاشقتم", "من عاشقتم baby", "...", "Oh oh", "♪")
        assertEquals(listOf(true, false, false, true, true, false, false), LyricsDirection.of(lines))
        // A song that opens with a line with no letters takes the next line's direction.
        assertEquals(listOf(true, true), LyricsDirection.of(listOf("(2) ...", "سلام")))
        assertEquals(listOf(false), LyricsDirection.of(listOf("123")))
    }

    @Test fun editorPreviewLinesWithoutTimes() {
        val text = "[00:01.00]Hello there\n[00:03.00]سلام\n[00:05.00]"
        val preview = com.avikobeat.app.ui.previewLines(text)
        assertEquals(listOf("Hello there", "سلام"), preview)
        assertEquals(listOf(false, true), LyricsDirection.of(preview))
        assertEquals(listOf("one", "دو"), com.avikobeat.app.ui.previewLines("one\n\nدو"))
    }
}
