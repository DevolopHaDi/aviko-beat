package com.avikobeat.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.avikobeat.app.AppSettings
import com.avikobeat.app.Nava
import com.avikobeat.app.catalog.CatalogItem
import com.avikobeat.app.db.CatalogLyricsEntity
import com.avikobeat.app.lyrics.LyricsRules
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The empty lyrics view by song type, in Persian: a phone song offers
// «افزودن متن» and says how lyrics get there; a catalog song shows only
// «متنی برای این آهنگ نیست», with no way to add lyrics and no line asking for
// them. Lyrics a user saved for a catalog song in 1.5.2 are not shown.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "fa")
class LyricsVisibilityTest {
    @get:Rule val rule = createComposeRule()

    private fun show(kind: LyricsRules.Kind) {
        rule.setContent {
            NavaTheme(AppSettings(reduceMotion = true)) {
                CompositionLocalProvider(LocalMotion provides MotionPrefs(true)) {
                    LyricsEmpty(kind) {}
                }
            }
        }
    }

    @Test fun phoneSongOffersAdd() {
        show(LyricsRules.Kind.PHONE)
        rule.onNodeWithText("متنی برای این آهنگ نیست").assertExists()
        rule.onNodeWithText("افزودن متن").assertExists()
        rule.onNodeWithText("می‌توانی متن را خودت هم اضافه کنی", substring = true).assertExists()
    }

    @Test fun catalogSongHasNoAddAndNoAskForLyrics() {
        show(LyricsRules.Kind.CATALOG)
        rule.onNodeWithText("متنی برای این آهنگ نیست").assertExists()
        rule.onNodeWithText("افزودن متن").assertDoesNotExist()
        rule.onNodeWithText("اضافه", substring = true).assertDoesNotExist()
        rule.onNodeWithText("اگر متنش را داری", substring = true).assertDoesNotExist()
    }

    @Test fun catalogSongIgnoresLyricsSavedBy152() = runBlocking {
        val id = "lyrics-test-song"
        Nava.db.dao().putCatalogLyrics(CatalogLyricsEntity(id, "[00:01.00]saved by the user", 1))
        val item = CatalogItem(id = id, title = "T", artist = "A", audioUrl = "https://example.com/a.mp3", lyricsUrl = null)
        assertNull(Nava.lyrics.loadCatalog(item))
        // Kept in the database (no destructive migration).
        assertTrue(Nava.db.dao().catalogLyrics(id) != null)
    }

    @Test fun catalogTargetIsNull() {
        val now = NowItem("T", "A", ArtModel.OfName("A", "T"), catalog = CatalogItem(id = "x", title = "T", artist = "A", audioUrl = "u"))
        assertNull(lyricsTargetOf(now))
    }
}
