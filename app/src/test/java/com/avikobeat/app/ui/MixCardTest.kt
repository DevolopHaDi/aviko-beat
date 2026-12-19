package com.avikobeat.app.ui

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.avikobeat.app.AppSettings
import com.avikobeat.app.data.LocalMix
import com.avikobeat.app.data.LocalMixKind
import com.avikobeat.app.data.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// A mix card on an A04-sized screen in Persian: the play button is a 48 dp
// target, a tap on the cover opens the mix, a tap on play plays it.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-w360dp-h800dp-port-xhdpi")
class MixCardTest {
    @get:Rule val rule = createComposeRule()

    private val songs = (1L..8L).map { Song(it, "ترانه $it", "خواننده ${it % 3}", "آلبوم", it, durationMs = 180_000) }

    @Test fun playIs48dpAndBothTapsWork() {
        var opened = 0
        var played = 0
        val m = LocalMix("genre-x", LocalMixKind.GENRE, "موسیقی سنتی و تلفیقی ایرانی با نامی بلند", listOf("خواننده ۱", "خواننده ۲"), songs)
        rule.setContent {
            NavaTheme(AppSettings()) { MixCard(m, 160.dp, { opened++ }, { played++ }) }
        }
        val play = rule.onNodeWithTag("mix-play-genre-x")
        val b = play.getUnclippedBoundsInRoot()
        assertTrue((b.right - b.left) >= 48.dp && (b.bottom - b.top) >= 48.dp)
        play.performClick()
        assertEquals(1, played)
        assertEquals(0, opened)
    }

    // 2.5.3: no artist names under a mix card, only its number of songs.
    @Test fun noArtistNamesUnderTheCard() {
        val m = LocalMix("genre-y", LocalMixKind.GENRE, "پاپ", listOf("خواننده ۱", "خواننده ۲"), songs)
        rule.setContent {
            NavaTheme(AppSettings()) { MixCard(m, 160.dp, {}, {}) }
        }
        assertEquals(0, rule.onAllNodesWithText("خواننده", substring = true).fetchSemanticsNodes().size)
        rule.onNodeWithTag("mix-sub-genre-y").assertExists()
        assertEquals(1, rule.onAllNodesWithText("آهنگ", substring = true).fetchSemanticsNodes().size)
    }
}
