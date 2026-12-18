package com.avikobeat.app.lyrics

import com.avikobeat.app.lyrics.LyricsRules.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

// 1.5.3: lyrics can be added only to phone songs. Catalog songs show the
// owner's lyrics file or nothing, never an add button or an "add it
// yourself" line.
class LyricsRulesTest {
    @Test fun kindBySong() {
        assertEquals(Kind.PHONE, LyricsRules.kind(5, null))
        assertEquals(Kind.CATALOG, LyricsRules.kind(null, "a1"))
        assertEquals(Kind.NONE, LyricsRules.kind(null, null))
    }

    @Test fun onlyPhoneSongsAreEditable() {
        assertTrue(LyricsRules.canEdit(Kind.PHONE))
        assertFalse(LyricsRules.canEdit(Kind.CATALOG))
        assertFalse(LyricsRules.canEdit(Kind.NONE))
        assertEquals(LyricsTarget(songId = 5), LyricsRules.target(5, null))
        assertNull(LyricsRules.target(null, "a1"))
        assertNull(LyricsRules.target(null, null))
    }

    @Test fun emptyViewOffersAddOnlyForPhoneSongs() {
        assertTrue(LyricsRules.showsAddInEmpty(Kind.PHONE))
        assertTrue(LyricsRules.showsHintInEmpty(Kind.PHONE))
        assertFalse(LyricsRules.showsAddInEmpty(Kind.CATALOG))
        assertFalse(LyricsRules.showsHintInEmpty(Kind.CATALOG))
    }

    @Test fun catalogLyricsComeOnlyFromThePublishedFile() {
        assertEquals("https://x/a.lrc", LyricsRules.catalogUrl("https://x/a.lrc", flagOn = true))
        assertNull(LyricsRules.catalogUrl("https://x/a.lrc", flagOn = false))
        assertNull(LyricsRules.catalogUrl(null, flagOn = true))
        assertNull(LyricsRules.catalogUrl("  ", flagOn = true))
    }
}
