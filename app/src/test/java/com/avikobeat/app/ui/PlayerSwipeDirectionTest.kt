package com.avikobeat.app.ui

import android.Manifest
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeLeft
import androidx.compose.ui.test.swipeRight
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ActivityScenario
import com.avikobeat.app.MainActivity
import com.avikobeat.app.Nava
import com.avikobeat.app.Settings
import com.avikobeat.app.ThemeMode
import com.avikobeat.app.art.Artwork
import com.avikobeat.app.data.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows
import org.robolectric.annotation.Config
import java.util.Locale

// The swipe direction is the finger's physical one: to the left is the next
// song, to the right the previous one, in Persian (RTL) and English (LTR)
// (owner's choice in 1.5.9).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerSwipeDirectionTest {
    @get:Rule val rule = createComposeRule()

    private fun steps(dir: LayoutDirection, swipe: androidx.compose.ui.test.TouchInjectionScope.() -> Unit): List<Int> {
        val out = mutableListOf<Int>()
        var dx = 0f
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides dir) {
                Box(
                    Modifier.size(300.dp, 120.dp).testTag("area").physicalHorizontalSwipe(
                        Unit,
                        onDrag = { dx += it },
                        onEnd = { v -> out += Swipe.queueStep(Swipe.step(dx, v, 72f)); dx = 0f },
                        onCancel = { dx = 0f },
                    ),
                )
            }
        }
        rule.onNodeWithTag("area").performTouchInput(swipe)
        rule.waitForIdle()
        return out
    }

    @Config(qualifiers = "fa")
    @Test fun rightIsPreviousInRtl() = assertEquals(listOf(-1), steps(LayoutDirection.Rtl) { swipeRight() })

    @Config(qualifiers = "fa")
    @Test fun leftIsNextInRtl() = assertEquals(listOf(1), steps(LayoutDirection.Rtl) { swipeLeft() })

    @Config(qualifiers = "en")
    @Test fun rightIsPreviousInLtr() = assertEquals(listOf(-1), steps(LayoutDirection.Ltr) { swipeRight() })

    @Config(qualifiers = "en")
    @Test fun leftIsNextInLtr() = assertEquals(listOf(1), steps(LayoutDirection.Ltr) { swipeLeft() })

    @Test fun verticalMovesAndTapsDoNothing() {
        assertEquals(emptyList<Int>(), steps(LayoutDirection.Rtl) { swipeUp() })
    }

    @Test fun tapDoesNothing() {
        assertEquals(emptyList<Int>(), steps(LayoutDirection.Ltr) { down(center); up() })
    }

    @Test fun stepNeedsDistanceOrFlick() {
        assertEquals(0, Swipe.step(30f, 100f, 72f))
        assertEquals(1, Swipe.step(80f, 0f, 72f))
        assertEquals(-1, Swipe.step(-80f, 0f, 72f))
        assertEquals(1, Swipe.step(30f, 2000f, 72f))
        assertEquals(0, Swipe.step(30f, -2000f, 72f))
        assertEquals(0, Swipe.step(10f, 2000f, 72f))
    }
}

// The real mini player and big cover in the app, Persian and English: a swipe
// to the left asks for the next queue index, to the right the previous one.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class PlayerSwipeInAppTest {
    @get:Rule val rule = createComposeRule()

    private val songs = (1L..6L).map { Song(it, "Song $it", "Artist", "Album", 1, durationMs = 180_000) }

    private fun run(lang: String, block: () -> Unit) {
        Locale.setDefault(Locale.forLanguageTag(lang))
        val app = RuntimeEnvironment.getApplication()
        Shadows.shadowOf(app).grantPermissions(Manifest.permission.READ_MEDIA_AUDIO)
        Shadows.shadowOf(app).declareComponentUnbindable(android.content.ComponentName(app, com.avikobeat.app.playback.PlaybackService::class.java))
        Settings.init(app)
        Settings.update {
            it.copy(
                onboarded = true, reduceMotion = true, onlineCovers = false, theme = ThemeMode.DARK,
                language = if (lang == "fa") com.avikobeat.app.Language.FA else com.avikobeat.app.Language.EN,
            )
        }
        Artwork.init(app)
        Nava.player.showForTest(com.avikobeat.app.playback.PlayerUi(), emptyList())
        ActivityScenario.launch(MainActivity::class.java).use { scenario ->
            rule.waitForIdle()
            // Persian really lays out right to left here, English left to right.
            scenario.onActivity { a ->
                assertEquals(
                    if (lang == "fa") android.view.View.LAYOUT_DIRECTION_RTL else android.view.View.LAYOUT_DIRECTION_LTR,
                    a.window.decorView.layoutDirection,
                )
            }
            Nava.library.publish(songs)
            val items = songs.map { com.avikobeat.app.playback.MediaItems.of(it) }
            Nava.player.showForTest(
                com.avikobeat.app.playback.PlayerUi(connected = true, current = items[2], index = 2, playWhenReady = true, durationMs = 180_000),
                items,
            )
            rule.waitForIdle()
            block()
        }
        Nava.player.jumpsForTest = null
        Nava.player.showForTest(com.avikobeat.app.playback.PlayerUi(), emptyList())
        Settings.update { it.copy(language = com.avikobeat.app.Language.FA) }
    }

    private fun swipeMini(lang: String, right: Boolean): List<Int> {
        val jumps = mutableListOf<Int>()
        run(lang) {
            Nava.player.jumpsForTest = jumps
            rule.onAllNodes(hasTestTag("miniPlayer"))[0].performTouchInput { if (right) swipeRight() else swipeLeft() }
            rule.waitForIdle()
        }
        return jumps
    }

    private fun swipeCover(lang: String, right: Boolean): List<Int> {
        val jumps = mutableListOf<Int>()
        run(lang) {
            rule.onAllNodes(hasTestTag("miniPlayer"))[0].performClick()
            rule.waitForIdle()
            Nava.player.jumpsForTest = jumps
            rule.onAllNodes(hasTestTag("artSwipe"))[0].performTouchInput { if (right) swipeRight() else swipeLeft() }
            rule.mainClock.advanceTimeBy(3_000)
            rule.waitForIdle()
        }
        return jumps
    }

    @Config(qualifiers = "fa-w360dp-h800dp-xhdpi")
    @Test fun miniRightIsPreviousFa() = assertEquals(listOf(1), swipeMini("fa", right = true))

    @Config(qualifiers = "fa-w360dp-h800dp-xhdpi")
    @Test fun miniLeftIsNextFa() = assertEquals(listOf(3), swipeMini("fa", right = false))

    @Config(qualifiers = "en-w360dp-h800dp-xhdpi")
    @Test fun miniRightIsPreviousEn() = assertEquals(listOf(1), swipeMini("en", right = true))

    @Config(qualifiers = "en-w360dp-h800dp-xhdpi")
    @Test fun miniLeftIsNextEn() = assertEquals(listOf(3), swipeMini("en", right = false))

    @Config(qualifiers = "fa-w360dp-h800dp-xhdpi")
    @Test fun coverRightIsPreviousFa() = assertEquals(listOf(1), swipeCover("fa", right = true))

    @Config(qualifiers = "fa-w360dp-h800dp-xhdpi")
    @Test fun coverLeftIsNextFa() = assertEquals(listOf(3), swipeCover("fa", right = false))

    @Config(qualifiers = "en-w360dp-h800dp-xhdpi")
    @Test fun coverRightIsPreviousEn() = assertEquals(listOf(1), swipeCover("en", right = true))

    @Config(qualifiers = "en-w360dp-h800dp-xhdpi")
    @Test fun coverLeftIsNextEn() = assertEquals(listOf(3), swipeCover("en", right = false))
}
