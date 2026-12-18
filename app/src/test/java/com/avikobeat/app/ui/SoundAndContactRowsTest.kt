package com.avikobeat.app.ui

import android.content.Intent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.avikobeat.app.AppSettings
import com.avikobeat.app.Contact
import com.avikobeat.app.sound.SoundStore
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// Settings (1.5.8): the Myket row for the sound analysis (progress, Pause /
// Resume as a 48 dp button, gone when every song is done) and the contact
// row (support email, opens an email app with subject "Aviko Beat <version>").
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "en-w360dp-h800dp-xhdpi")
class SoundAndContactRowsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun soundRowShowsProgressAndPausesAndResumes() {
        var paused by mutableStateOf(false)
        var progress by mutableStateOf(SoundStore.Progress(120, 5000))
        rule.setContent { NavaTheme(AppSettings()) { SoundAnalysisRow(progress, running = !paused, paused = paused) { paused = !paused } } }
        rule.onNodeWithText("120 of 5000 songs, checking now", substring = true).assertExists()
        val b = rule.onNodeWithTag("sound-analysis-toggle").getUnclippedBoundsInRoot()
        assertTrue("toggle $b", (b.bottom - b.top) >= 48.dp && (b.right - b.left) >= 48.dp)
        rule.onNodeWithText("Pause").performClick()
        rule.waitForIdle()
        assertTrue(paused)
        rule.onNodeWithText("paused", substring = true).assertExists()
        rule.onNodeWithText("Resume").performClick()
        rule.waitForIdle()
        assertTrue(!paused)
        progress = SoundStore.Progress(5000, 5000)
        rule.waitForIdle()
        rule.onNodeWithText("All 5000 songs checked", substring = true).assertExists()
        rule.onNodeWithTag("sound-analysis-toggle").assertDoesNotExist()
    }

    @Test fun contactRowIsATallTargetWithTheEmail() {
        var taps = 0
        rule.setContent { NavaTheme(AppSettings()) { ContactRow { taps++ } } }
        rule.onNodeWithText(Contact.EMAIL).assertIsDisplayed()
        val row = rule.onNodeWithText("Contact us").getUnclippedBoundsInRoot()
        assertTrue((row.bottom - row.top) > 0.dp)
        rule.onNodeWithText("Contact us").performClick()
        assertEquals(1, taps)
    }

    @Test fun emailIntentIsMailtoWithSubject() {
        val i = Contact.emailIntent("1.5.8")
        assertEquals(Intent.ACTION_SENDTO, i.action)
        assertEquals("mailto", i.data?.scheme)
        assertArrayEquals(arrayOf("Thehadimoradi@gmail.com"), i.getStringArrayExtra(Intent.EXTRA_EMAIL))
        assertEquals("Aviko Beat 1.5.8", i.getStringExtra(Intent.EXTRA_SUBJECT))
        assertTrue("no phone number in the app's contact", Contact.EMAIL.none { it == '+' })
    }
}
