package com.avikobeat.app.ui

import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.awaitHorizontalTouchSlopOrCancellation
import androidx.compose.foundation.gestures.horizontalDrag
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.input.pointer.util.addPointerInputChange
import kotlin.math.abs

// Sideways swipes on the player (mini bar and big cover) by the finger's
// PHYSICAL direction on the glass: to the LEFT is the next song and to the
// right the previous one, in Persian (RTL) and English (LTR) alike (owner's
// choice, 1.5.9; 1.5.8 had it the other way).
//
// 1.5.7 and earlier used Modifier.draggable(Orientation.Horizontal) for the
// big cover; on the owner's phone (Persian, RTL) a swipe to the right went to
// the previous song. This reads raw pointer positions, which are always in
// left-to-right screen coordinates whatever the layout direction, so nothing
// can flip it. A vertical move (the list or the sheet) never starts it: the
// horizontal touch slop must be crossed first, and a tap never moves.
object Swipe {
    // A swipe needs to travel this far (or be a quick flick the same way).
    const val MIN_FLING_PX_PER_S = 800f

    // 1 = next (finger moved right), -1 = previous (finger moved left),
    // 0 = nothing. dx and velocity are physical: positive is to the right.
    fun step(dx: Float, velocity: Float, distance: Float): Int = when {
        dx >= distance || (velocity > MIN_FLING_PX_PER_S && dx > distance / 3f) -> 1
        dx <= -distance || (velocity < -MIN_FLING_PX_PER_S && dx < -distance / 3f) -> -1
        else -> 0
    }

    // The queue step (1 next, -1 previous) for a physical step (1 = finger
    // moved right): a swipe to the left is the next song.
    fun queueStep(physical: Int): Int = -physical

    fun isNext(physical: Int): Boolean = queueStep(physical) > 0
}

// Reports the finger's sideways move in physical px (right is positive).
// onDrag gets each move, onEnd the release velocity (px/s, right positive).
fun Modifier.physicalHorizontalSwipe(
    key: Any?,
    enabled: Boolean = true,
    onStart: () -> Unit = {},
    onDrag: (dx: Float) -> Unit,
    onEnd: (velocity: Float) -> Unit,
    onCancel: () -> Unit = {},
): Modifier = if (!enabled) this else pointerInput(key) {
    awaitEachGesture {
        val down = awaitFirstDown(requireUnconsumed = false)
        val tracker = VelocityTracker()
        tracker.addPointerInputChange(down)
        var over = 0f
        val first = awaitHorizontalTouchSlopOrCancellation(down.id) { change, overSlop ->
            change.consume()
            over = overSlop
        } ?: return@awaitEachGesture
        tracker.addPointerInputChange(first)
        onStart()
        if (abs(over) > 0f) onDrag(over)
        val done = horizontalDrag(first.id) { change ->
            tracker.addPointerInputChange(change)
            val d = change.positionChange().x
            change.consume()
            if (d != 0f) onDrag(d)
        }
        if (done) onEnd(tracker.calculateVelocity().x) else onCancel()
    }
}
