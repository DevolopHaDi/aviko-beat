package com.avikobeat.app.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import com.avikobeat.app.AppSettings
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File

// 1.5.8 audit: a toast does not move with reduced motion (it only fades),
// and slides without it; the artist links under the player title and under
// a collection's title are 48 dp touch targets.
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "fa-w360dp-h800dp-xhdpi")
class AuditTargetsTest {
    @get:Rule val rule = createComposeRule()

    private fun topsWhileEntering(reduced: Boolean): List<Float> {
        var shown by mutableStateOf(false)
        rule.mainClock.autoAdvance = false
        rule.setContent { NavaTheme(AppSettings()) { ToastBubble("پیام", shown, reduced) } }
        rule.mainClock.advanceTimeByFrame()
        shown = true
        val tops = ArrayList<Float>()
        repeat(6) {
            rule.mainClock.advanceTimeBy(40)
            runCatching { tops += rule.onNodeWithTag("toast").getUnclippedBoundsInRoot().top.value }
        }
        rule.mainClock.advanceTimeBy(1000)
        tops += rule.onNodeWithTag("toast").getUnclippedBoundsInRoot().top.value
        return tops
    }

    @Test fun reducedMotionToastDoesNotMove() {
        val tops = topsWhileEntering(reduced = true)
        assertTrue(tops.size >= 2)
        assertEquals("one position all the way: $tops", 1, tops.map { (it * 10).toInt() }.toSet().size)
    }

    @Test fun toastSlidesWithoutReducedMotion() {
        val tops = topsWhileEntering(reduced = false)
        assertTrue("it moves: $tops", tops.map { (it * 10).toInt() }.toSet().size > 1)
    }

    // Source check: both artist links keep their 48 dp minimum.
    @Test fun artistLinksAreTallTargets() {
        val root = listOf(File("src/main/java"), File("app/src/main/java")).first { it.exists() }
        val np = File(root, "com/avikobeat/app/ui/NowPlaying.kt").readText()
        val ds = File(root, "com/avikobeat/app/ui/DetailScreens.kt").readText()
        assertTrue(Regex("minimumInteractiveComponentSize\\(\\)\\.clickable\\(enabled = now.song != null\\)").containsMatchIn(np))
        assertTrue("Modifier.minimumInteractiveComponentSize().clickable(onClick = onSubtitle)" in ds)
    }
}
