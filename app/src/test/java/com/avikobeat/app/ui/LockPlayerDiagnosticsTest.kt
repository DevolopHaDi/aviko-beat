package com.avikobeat.app.ui

import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import com.avikobeat.app.AppSettings
import com.avikobeat.app.playback.LockPlayerIssue
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// The row under the lock player setting on an A04-sized screen: one row per
// reason, each at least 48 dp and opening its own system screen.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-w360dp-h800dp-port-xhdpi")
class LockPlayerDiagnosticsTest {
    @get:Rule val rule = createComposeRule()

    @Test fun everyReasonIsAFullSizeRowThatOpensItsScreen() {
        val opened = mutableListOf<LockPlayerIssue>()
        val all = LockPlayerIssue.entries.toList()
        rule.setContent {
            NavaTheme(AppSettings()) { LockPlayerDiagnostics(all) { opened += it } }
        }
        all.forEach { issue ->
            val node = rule.onNodeWithTag("lock-issue-" + issue.name)
            val b = node.getUnclippedBoundsInRoot()
            assertTrue("${issue.name} at least 48 dp", (b.bottom - b.top) >= 48.dp)
            node.performClick()
        }
        assertEquals(all, opened)
    }
}
