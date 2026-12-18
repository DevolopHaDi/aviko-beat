package com.avikobeat.app.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.avikobeat.app.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Settings «بررسی دوبارهٔ آهنگ‌ها»: the icon turns while the rescan runs, a
// second tap does nothing then, reduced motion shows a still ring, the row is
// a 48 dp+ target with its label read out.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "fa-w360dp-h800dp-xhdpi")
class RescanRowTest {
    @get:Rule val rule = createComposeRule()

    private fun show(reduced: Boolean, scanning: () -> Boolean, onClick: () -> Unit) {
        rule.setContent {
            NavaTheme(AppSettings()) {
                CompositionLocalProvider(LocalMotion provides MotionPrefs(reduced)) {
                    RescanRow(scanning(), 12, onClick)
                }
            }
        }
    }

    @Test fun spinsWhileScanningAndTakesNoSecondTap() {
        var scanning by mutableStateOf(false)
        var taps = 0
        show(false, { scanning }) { taps++; scanning = true }
        rule.waitForIdle()
        rule.onNodeWithTag("rescan-idle", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("rescan").assertIsEnabled().performClick()
        rule.waitForIdle()
        assertEquals(1, taps)
        rule.onNodeWithTag("rescan-spinning", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("rescan").assertIsNotEnabled()
        rule.onNodeWithTag("rescan").performClick()
        rule.waitForIdle()
        assertEquals(1, taps)
        scanning = false
        rule.waitForIdle()
        rule.onNodeWithTag("rescan-idle", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("rescan").assertIsEnabled()
    }

    @Test fun reducedMotionShowsAStillRing() {
        show(true, { true }) {}
        rule.onNodeWithTag("rescan-still", useUnmergedTree = true).assertExists()
        rule.onNodeWithTag("rescan-spinning", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test fun bigTargetWithLabel() {
        show(false, { false }) {}
        val node = rule.onNodeWithTag("rescan")
        val b = node.getUnclippedBoundsInRoot()
        assertTrue((b.bottom - b.top) >= 48.dp)
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.ContentDescription, listOf("بررسی دوبارهٔ آهنگ‌ها")))
    }

    @Test fun libraryRescanIgnoresASecondCallWhileRunning() {
        val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<android.app.Application>()
        com.avikobeat.app.Settings.init(app)
        val scope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.Dispatchers.Main.immediate)
        val lib = com.avikobeat.app.library.Library(app, scope)
        assertTrue(lib.rescan())
        assertTrue(lib.scanning.value)
        assertFalse(lib.rescan())
        // Ends by itself (no permission here: nothing found, the spin stops).
        val deadline = System.currentTimeMillis() + 5_000
        while (lib.scanning.value && System.currentTimeMillis() < deadline) {
            org.robolectric.shadows.ShadowLooper.idleMainLooper(100, java.util.concurrent.TimeUnit.MILLISECONDS)
        }
        assertFalse(lib.scanning.value)
    }
}
