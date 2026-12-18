package com.avikobeat.app.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.text.TextLayoutResult
import com.avikobeat.app.Settings
import com.avikobeat.app.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

// The owner's announcement card on Home (remote config): a long message is
// shown whole, wrapped over as many lines as it needs (1.5.4 stopped it at
// four lines), on a 360 dp phone like the Galaxy A04. Dismiss and the link
// button are at least 48 dp.
@RunWith(RobolectricTestRunner::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "fa-w360dp-h800dp-port-xhdpi")
class MessageCardTest {
    @get:Rule val rule = createComposeRule()

    private val body = List(14) { "آهنگ‌های تازهٔ این هفته در اویکو بیت آمده‌اند؛ سر بزنید و گوش کنید." }.joinToString(" ")

    @Before fun setUp() {
        Settings.init(RuntimeEnvironment.getApplication())
        Settings.update { it.copy(onboarded = true, reduceMotion = true, theme = ThemeMode.DARK) }
    }

    @Test fun longBodyIsShownWhole() {
        rule.setContent {
            NavaTheme(Settings.value) {
                Column { MessageCard("خبر تازه", body, "باز کردن", {}, {}) }
            }
        }
        rule.waitForIdle()
        val node = rule.onNodeWithText(body).fetchSemanticsNode()
        val res = mutableListOf<TextLayoutResult>()
        node.config[SemanticsActions.GetTextLayoutResult].action?.invoke(res)
        val l = res.single()
        assertTrue("wraps over more than four lines: ${l.lineCount}", l.lineCount > 4)
        assertFalse("cut below", l.didOverflowHeight)
        assertFalse("ellipsis", (0 until l.lineCount).any { l.isLineEllipsized(it) })
        assertEquals("every character laid out", body.length, l.getLineEnd(l.lineCount - 1, visibleEnd = false))
        val density = rule.onRoot().fetchSemanticsNode().layoutInfo.density.density
        val buttons = rule.onAllNodes(hasClickAction()).fetchSemanticsNodes()
        assertEquals("link and dismiss", 2, buttons.size)
        for (b in buttons) {
            val name = b.config.getOrNull(SemanticsProperties.ContentDescription)?.joinToString().orEmpty()
            assertTrue("$name ${b.boundsInRoot.width / density}x${b.boundsInRoot.height / density}",
                b.boundsInRoot.width / density >= 47.9f && b.boundsInRoot.height / density >= 47.9f)
        }
    }
}
