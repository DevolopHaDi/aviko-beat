package com.avikobeat.app.lyrics

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

// 2.5.2, the owner's rules for online lyrics:
// - only for a song with no lyrics of its own; the user's and the file's
//   lyrics are never replaced;
// - the lyrics view never shows where lyrics came from (no credit line, no
//   source link); the sources are named only in the privacy text.
class LyricsOwnerRulesTest {
    private val timed = LrcParser.parse("[00:01.00]from the file")!!
    private val plain = Lyrics.Plain("plain from the file")

    @Test fun userAndEmbeddedLyricsAreNeverOverwritten() {
        assertFalse("user lyrics", OnlineRule.asks(hasUserLyrics = true, phone = emptyList(), toggleOn = true))
        assertFalse("timed lyrics in the file or an .lrc", OnlineRule.asks(hasUserLyrics = false, phone = listOf(timed), toggleOn = true))
        assertFalse("plain lyrics in the file", OnlineRule.asks(hasUserLyrics = false, phone = listOf(plain), toggleOn = true))
        assertFalse("toggle off", OnlineRule.asks(hasUserLyrics = false, phone = emptyList(), toggleOn = false))
        assertTrue("nothing of its own", OnlineRule.asks(hasUserLyrics = false, phone = emptyList(), toggleOn = true))
    }

    @Test fun repositoryAsksOnlyThroughTheRuleAfterTheUsersAndThePhones() {
        val repo = src("lyrics/LyricsRepository.kt")
        val find = repo.substring(repo.indexOf("private suspend fun find("), repo.indexOf("// song.mp3 -> song.lrc"))
        val user = find.indexOf("Nava.db.dao().lyrics(song.id)")
        val rule = find.indexOf("OnlineRule.asks(")
        val lookup = find.indexOf("online.lookup(song)")
        assertTrue(user in 0 until rule)
        assertTrue(rule in 0 until lookup)
        // The online answer is never mixed into the phone's lyrics.
        assertFalse("LyricsChoice.pick(phone, web" in find)
    }

    private fun root(): File = listOf(File("src/main"), File("app/src/main")).first { it.isDirectory }
    private fun src(rel: String) = File(root(), "java/com/avikobeat/app/$rel").readText()

    private val sourceWords = listOf("lrclib", "clashgram", "lastwave", "musixmatch", "genius")

    @Test fun noSourceLabelInTheLyricsView() {
        for (f in listOf("ui/LyricsPane.kt", "ui/LyricsEditor.kt")) {
            val text = src(f).lowercase()
            for (w in sourceWords) assertFalse("$w in $f", w in text)
            assertFalse("the privacy text is not shown in $f", "about_network" in text)
        }
        // The lyrics model carries no source to show.
        for (c in listOf(Lyrics.Synced::class.java, Lyrics.Plain::class.java, LyricLine::class.java, LyricWord::class.java)) {
            assertFalse(c.name, c.declaredFields.any { it.name.contains("source", ignoreCase = true) || it.name.contains("credit", ignoreCase = true) })
        }
    }

    @Test fun sourcesNamedOnlyInThePrivacyText() {
        val res = listOf(File(root(), "res"), File(root(), "../github/res"), File(root(), "../myket/res"))
        val string = Regex("""<string name="([^"]+)"[^>]*>(.*?)</string>""", RegexOption.DOT_MATCHES_ALL)
        var privacyNamesLrclib = 0
        for (dir in res) {
            dir.walkTopDown().filter { it.isFile && it.name == "strings.xml" }.forEach { f ->
                for (m in string.findAll(f.readText())) {
                    val (name, value) = m.destructured
                    val hit = sourceWords.filter { it in value.lowercase() }
                    if (name == "about_network_body") {
                        if ("lrclib" in hit) privacyNamesLrclib++
                        continue
                    }
                    assertTrue("$name in ${f.path} names a lyrics source: $hit", hit.isEmpty())
                }
            }
        }
        // fa + en, GitHub and Myket.
        assertTrue("privacy text names LRCLIB in every build and language", privacyNamesLrclib >= 4)
    }
}
