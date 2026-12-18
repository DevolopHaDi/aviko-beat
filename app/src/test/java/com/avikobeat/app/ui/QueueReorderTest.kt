package com.avikobeat.app.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.avikobeat.app.playback.QueueLogic
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

// The up-next queue's drag to reorder (ListReorder, the same code QueuePane
// uses): the row follows the finger, the list does not jump when the first
// row moves, holding a row at the top edge scrolls up and at the bottom edge
// down, the drop lands where the finger let go, and a plain finger scroll
// follows the finger. Persian (RTL) and English (LTR).
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], qualifiers = "w360dp-h640dp-mdpi")
class QueueReorderTest {
    @get:Rule val rule = createComposeRule()

    private val rowDp = 64
    private var drops = mutableListOf<Pair<Int, Int>>()
    private lateinit var state: androidx.compose.foundation.lazy.LazyListState
    private var order by mutableStateOf((0 until 40).toList())

    private fun show(dir: LayoutDirection, startAt: Int = 0) {
        drops = mutableListOf()
        order = (0 until 40).toList()
        rule.setContent {
            CompositionLocalProvider(LocalLayoutDirection provides dir) {
                val list = rememberLazyListState(startAt)
                state = list
                val scope = rememberCoroutineScope()
                val density = LocalDensity.current
                val reorder = remember(list) {
                    ListReorder(
                        list, scope,
                        edgePx = with(density) { 64.dp.toPx() }, maxStepPx = with(density) { 14.dp.toPx() },
                        onLiveMove = { f, t -> order = QueueLogic.move(order, f, t) },
                        onDrop = { f, t -> drops += f to t },
                    )
                }
                LazyColumn(state = list, modifier = Modifier.size(360.dp, 400.dp).testTag("list")) {
                    itemsIndexed(order, key = { _, v -> v }) { _, v ->
                        val dragging = reorder.draggingKey == v
                        Row(
                            Modifier.fillMaxWidth().height(rowDp.dp)
                                .then(if (dragging) Modifier.zIndex(1f) else Modifier)
                                .graphicsLayer { if (dragging) translationY = reorder.offset.floatValue },
                        ) {
                            Text("row $v", Modifier.weight(1f))
                            Box(Modifier.size(48.dp).testTag("handle-$v").reorderHandle(reorder, v))
                        }
                    }
                }
            }
        }
        rule.waitForIdle()
    }

    private fun drag(key: Int, dyPx: Float, holdMs: Long = 0) {
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("handle-$key").performTouchInput {
            down(center)
            // Over the slop first, then in small steps like a finger.
            val steps = 20
            repeat(steps) { moveBy(Offset(0f, dyPx / steps)) }
        }
        rule.mainClock.advanceTimeBy(100)
        if (holdMs > 0) {
            var t = 0L
            while (t < holdMs) {
                rule.onNodeWithTag("list").performTouchInput { moveBy(Offset(0f, if (dyPx < 0) -0.5f else 0.5f)) }
                rule.mainClock.advanceTimeBy(32)
                t += 32
            }
        }
        rule.onNodeWithTag("list").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(300)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
    }

    private fun px(dp: Int) = dp * 1f // mdpi: 1 dp = 1 px

    private fun moveDownTwoRows(dir: LayoutDirection) {
        show(dir)
        drag(2, px(rowDp * 2 + 4))
        assertEquals(listOf(2 to 4), drops)
        assertEquals(listOf(0, 1, 3, 4, 2), order.take(5))
    }

    @Config(qualifiers = "fa")
    @Test fun dropLandsUnderTheFingerFa() = moveDownTwoRows(LayoutDirection.Rtl)

    @Config(qualifiers = "en")
    @Test fun dropLandsUnderTheFingerEn() = moveDownTwoRows(LayoutDirection.Ltr)

    // The first visible row is dragged down: the list must stay put (1.5.7
    // scrolled with it, the opposite of the finger).
    @Test fun firstRowMovedListDoesNotJump() {
        show(LayoutDirection.Rtl)
        drag(0, px(rowDp + 8))
        assertEquals(0, state.firstVisibleItemIndex)
        assertEquals(listOf(0 to 1), drops)
        assertEquals(listOf(1, 0, 2), order.take(3))
    }

    // Moving a song higher: hold it at the top edge and the list scrolls up.
    private fun edgeUp(dir: LayoutDirection) {
        show(dir, startAt = 20)
        val before = state.firstVisibleItemIndex
        // Row 22 sits at about 2 rows from the top; take it to the top edge.
        drag(22, -px(rowDp * 2 + 10), holdMs = 1_500)
        assertTrue("list scrolled up (${state.firstVisibleItemIndex} < $before)", state.firstVisibleItemIndex < before)
        val (f, t) = drops.single()
        assertEquals(22, f)
        assertTrue("moved higher ($t)", t < 20)
        assertEquals(t, order.indexOf(22))
    }

    @Config(qualifiers = "fa")
    @Test fun topEdgeScrollsUpFa() = edgeUp(LayoutDirection.Rtl)

    @Config(qualifiers = "en")
    @Test fun topEdgeScrollsUpEn() = edgeUp(LayoutDirection.Ltr)

    @Test fun bottomEdgeScrollsDown() {
        show(LayoutDirection.Rtl)
        drag(3, px(400 - 3 * rowDp - 20), holdMs = 1_500)
        assertTrue(state.firstVisibleItemIndex > 0)
        val (f, t) = drops.single()
        assertEquals(3, f)
        assertTrue(t > 6)
        assertEquals(t, order.indexOf(3))
    }

    // No drag: a finger moving up moves the content up (later rows come in).
    @Test fun plainScrollFollowsTheFinger() {
        show(LayoutDirection.Rtl)
        rule.onNodeWithTag("list").performTouchInput { swipeUp(startY = bottom * 0.9f, endY = bottom * 0.2f) }
        rule.waitForIdle()
        assertTrue(state.firstVisibleItemIndex > 0)
        assertTrue(drops.isEmpty())
    }

    @Test fun edgeStepRules() {
        // Near the top, moving up: scroll up; moving down there: nothing.
        assertTrue(ListReorder.edgeStep(10f, 74f, 0f, 400f, 64f, 14f, travel = -50f) < 0f)
        assertEquals(0f, ListReorder.edgeStep(10f, 74f, 0f, 400f, 64f, 14f, travel = 50f))
        // Near the bottom, moving down: scroll down.
        assertTrue(ListReorder.edgeStep(340f, 398f, 0f, 400f, 64f, 14f, travel = 50f) > 0f)
        // In the middle: nothing.
        assertEquals(0f, ListReorder.edgeStep(150f, 214f, 0f, 400f, 64f, 14f, travel = -50f))
        // Faster at the very edge.
        assertTrue(ListReorder.edgeStep(-20f, 44f, 0f, 400f, 64f, 14f, -1f) < ListReorder.edgeStep(50f, 114f, 0f, 400f, 64f, 14f, -1f))
    }
}
