package com.avikobeat.app.ui

import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.lazy.LazyListItemInfo
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch

// Drag-to-reorder for a LazyColumn (the player's up-next queue).
//
// 1.5.7 bug (owner, A04): moving a song up made the list jump and scroll the
// wrong way, and nothing scrolled at the edges. Causes: (1) a LazyColumn
// keeps its first visible item in place by key, so when the dragged row was
// (or swapped with) the first visible row the whole list moved with it, the
// opposite of the finger; (2) there was no edge scrolling at all. Now the
// first visible position is pinned on every swap (requestScrollToItem), the
// dragged row stays under the finger (its offset is corrected by every swap
// and every edge scroll), and holding the row near the top edge scrolls up,
// near the bottom edge down, faster the closer it is. A swap waits until the
// list has drawn the last one, so one finger move never swaps twice.
// Vertical only, so it is the same in Persian (RTL) and English.
class ListReorder(
    val list: LazyListState,
    private val scope: CoroutineScope,
    private val edgePx: Float,
    private val maxStepPx: Float,
    private val onLiveMove: (from: Int, to: Int) -> Unit,
    private val onDrop: (from: Int, to: Int) -> Unit,
    private val onCancel: () -> Unit = {},
) {
    var draggingKey by mutableStateOf<Any?>(null)
        private set
    // The dragged row's shift from its laid-out place, in px (down positive).
    val offset = mutableFloatStateOf(0f)
    private var from = -1
    private var current = -1
    // Where the finger went since the grab (down positive): edge scrolling
    // goes only the way the person is moving the row.
    private var travel = 0f
    private var scroller: Job? = null

    val dragging: Boolean get() = draggingKey != null

    fun start(key: Any) {
        val info = item(key) ?: return
        draggingKey = key
        from = info.index
        current = info.index
        travel = 0f
        offset.floatValue = 0f
        scroller?.cancel()
        scroller = scope.launch { edgeLoop() }
    }

    fun drag(dy: Float) {
        if (draggingKey == null) return
        offset.floatValue += dy
        travel += dy
        swapIfNeeded()
    }

    fun end() {
        val f = from
        val t = current
        reset()
        if (f >= 0 && t >= 0 && f != t) onDrop(f, t)
    }

    fun cancel() {
        val moved = from >= 0 && from != current
        reset()
        if (moved) onCancel()
    }

    private fun reset() {
        scroller?.cancel()
        scroller = null
        draggingKey = null
        offset.floatValue = 0f
        from = -1
        current = -1
        travel = 0f
    }

    private fun item(key: Any): LazyListItemInfo? = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key }

    private fun swapIfNeeded() {
        val key = draggingKey ?: return
        val visible = list.layoutInfo.visibleItemsInfo
        val info = visible.firstOrNull { it.key == key } ?: return
        // The last swap is not drawn yet: wait for it.
        if (info.index != current) return
        val center = info.offset + offset.floatValue + info.size / 2f
        val target = visible.firstOrNull { it.key != key && center > it.offset && center < it.offset + it.size } ?: return
        val first = list.firstVisibleItemIndex
        val firstOffset = list.firstVisibleItemScrollOffset
        onLiveMove(info.index, target.index)
        current = target.index
        offset.floatValue -= (target.offset - info.offset)
        // Keep the list where it is; otherwise it follows the moved first row.
        if (info.index == first || target.index == first) list.requestScrollToItem(first, firstOffset)
    }

    private suspend fun edgeLoop() {
        while (scope.isActive && draggingKey != null) {
            withFrameNanos { }
            val key = draggingKey ?: break
            val info = item(key) ?: continue
            val top = info.offset + offset.floatValue
            val step = edgeStep(
                top, top + info.size,
                list.layoutInfo.viewportStartOffset.toFloat(),
                (list.layoutInfo.viewportEndOffset - list.layoutInfo.afterContentPadding).toFloat(),
                edgePx, maxStepPx, travel,
            )
            if (step == 0f) continue
            val moved = list.scrollBy(step)
            if (moved != 0f) {
                // The content moved by `moved`; the row stays under the finger.
                offset.floatValue += moved
                swapIfNeeded()
            }
        }
    }

    companion object {
        // How far to scroll this frame (negative = up) for a row from top to
        // bottom in a viewport from start to end. Within edge px of the top
        // while moving up it scrolls up, near the bottom while moving down it
        // scrolls down, up to maxStep at the very edge.
        fun edgeStep(top: Float, bottom: Float, start: Float, end: Float, edge: Float, maxStep: Float, travel: Float): Float {
            if (edge <= 0f) return 0f
            return when {
                travel < 0f && top < start + edge -> -maxStep * ((start + edge - top) / edge).coerceIn(0.1f, 1f)
                travel > 0f && bottom > end - edge -> maxStep * ((bottom - (end - edge)) / edge).coerceIn(0.1f, 1f)
                else -> 0f
            }
        }
    }
}

// The drag handle of a row: grab and move; the row follows the finger.
fun Modifier.reorderHandle(reorder: ListReorder, key: Any, onStart: () -> Unit = {}): Modifier =
    pointerInput(reorder, key) {
        detectDragGestures(
            onDragStart = {
                reorder.start(key)
                if (reorder.dragging) onStart()
            },
            onDragEnd = { reorder.end() },
            onDragCancel = { reorder.cancel() },
        ) { change, amount ->
            change.consume()
            reorder.drag(amount.y)
        }
    }
