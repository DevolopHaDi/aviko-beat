package com.avikobeat.app.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.awaitCancellation
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// A cover saved on the phone shows at once: no placeholder before it and no
// fade. The placeholder is only for a cover that is not on the phone, and
// only a cover that came over the network fades in.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35])
class CoverLoadTest {
    @get:Rule val rule = createComposeRule()
    private val picture: Bitmap = Bitmap.createBitmap(8, 8, Bitmap.Config.ARGB_8888)

    @Test fun rules() {
        assertEquals(CoverPhase.SHOWN, CoverLoad.initial(inMemory = true))
        assertEquals(CoverPhase.PENDING, CoverLoad.initial(inMemory = false))
        assertEquals(CoverPhase.SHOWN, CoverLoad.afterDisk(found = true))
        assertEquals(CoverPhase.MISSING, CoverLoad.afterDisk(found = false))
        assertFalse(CoverLoad.showsPlaceholder(CoverPhase.PENDING))
        assertTrue(CoverLoad.showsPlaceholder(CoverPhase.MISSING))
        assertFalse(CoverLoad.fades(fromNetwork = false, reducedMotion = false))
        assertTrue(CoverLoad.fades(fromNetwork = true, reducedMotion = false))
        assertFalse(CoverLoad.fades(fromNetwork = true, reducedMotion = true))
    }

    @Test fun savedCoverShowsWithoutPlaceholder() {
        var networkAsked = false
        rule.mainClock.autoAdvance = false
        rule.setContent {
            TrackCover(
                ArtModel.OfName("A", "Saved"), 100.dp, Modifier.size(100.dp),
                peek = { _, _ -> null },
                loadLocal = { _, _ -> picture },
                load = { _, _ -> networkAsked = true; awaitCancellation() },
            )
        }
        // Every frame from the first one: never the placeholder.
        repeat(5) {
            rule.onNodeWithTag("coverPlaceholder").assertDoesNotExist()
            rule.mainClock.advanceTimeByFrame()
        }
        rule.onNodeWithTag("coverImage").assertExists()
        rule.runOnIdle { assertFalse(networkAsked) }
    }

    @Test fun missingCoverShowsPlaceholder() {
        rule.setContent {
            TrackCover(
                ArtModel.OfName("A", "Missing"), 100.dp, Modifier.size(100.dp),
                peek = { _, _ -> null },
                loadLocal = { _, _ -> null },
                load = { _, _ -> awaitCancellation() },
            )
        }
        rule.onNodeWithTag("coverPlaceholder").assertExists()
        rule.onNodeWithTag("coverImage").assertDoesNotExist()
    }
}
