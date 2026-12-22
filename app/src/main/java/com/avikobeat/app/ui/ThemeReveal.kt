package com.avikobeat.app.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionOnScreen
import androidx.compose.ui.unit.IntSize
import kotlin.math.hypot
import kotlin.math.max

// 2.5.4: switching between light and dark reveals the new theme in a circle
// that grows from the exact spot the person tapped (the theme choice in
// Settings) until it covers the screen, about 450 ms, ease-out.
//
// Cheap on a Galaxy A04 (armeabi-v7a): the old frame is captured once into a
// bitmap (from the GraphicsLayer the screen is drawn into anyway); the tree
// recomposes once with the new colors underneath, and each animation frame
// only redraws: the old bitmap with a growing circle cut out of it. Nothing
// recomposes per frame.
//
// "Follow the phone" picked in the app: from the middle of the screen. A
// change made by the phone (dark mode at night) is animated from the middle
// only while the app is on screen; in the background it just switches.
// Reduced motion (the app's setting or the phone's animations off): instant.
object ThemeReveal {
    const val DURATION_MS = 450
    val Easing = CubicBezierEasing(0.2f, 0f, 0f, 1f)

    // Where the last tap that may change the theme was, on the screen, and when.
    @Volatile private var tapOnScreen: Offset? = null
    @Volatile private var tapAt = 0L
    // Set when a choice made in the app asks for the reveal (null origin: center).
    @Volatile private var pending: Request? = null

    class Request(val originOnScreen: Offset?, val atMs: Long)

    // A finger went down on a choice (PickSheet records every one).
    fun noteTap(onScreen: Offset, nowMs: Long = System.currentTimeMillis()) {
        tapOnScreen = onScreen
        tapAt = nowMs
    }

    // The theme choice was made in the app: reveal from the tap, or from the
    // middle of the screen (fromCenter, "follow the phone").
    fun requestFromApp(fromCenter: Boolean, nowMs: Long = System.currentTimeMillis()) {
        val tap = tapOnScreen?.takeIf { !fromCenter && nowMs - tapAt in 0..TAP_FRESH_MS }
        pending = Request(tap, nowMs)
    }

    // The request for a change now seen, if it is fresh; used once.
    internal fun take(nowMs: Long = System.currentTimeMillis()): Request? {
        val p = pending ?: return null
        pending = null
        return p.takeIf { nowMs - it.atMs in 0..REQUEST_FRESH_MS }
    }

    const val TAP_FRESH_MS = 3_000L
    const val REQUEST_FRESH_MS = 3_000L

    enum class Mode { NONE, INSTANT, REVEAL }

    // What to do when the shown theme and the wanted one differ.
    fun mode(changed: Boolean, reduceMotion: Boolean, onScreen: Boolean): Mode = when {
        !changed -> Mode.NONE
        reduceMotion || !onScreen -> Mode.INSTANT
        else -> Mode.REVEAL
    }

    // The circle's center inside the app's root: the tap moved by where the
    // root sits on the screen, kept inside the root; the middle without a tap.
    fun origin(tapOnScreen: Offset?, rootOnScreen: Offset, size: Size): Offset {
        if (tapOnScreen == null || size.width <= 0f || size.height <= 0f) return Offset(size.width / 2f, size.height / 2f)
        val p = tapOnScreen - rootOnScreen
        return Offset(p.x.coerceIn(0f, size.width), p.y.coerceIn(0f, size.height))
    }

    // The radius that covers the whole root from the origin: the farthest corner.
    fun coverRadius(origin: Offset, size: Size): Float = max(
        max(hypot(origin.x, origin.y), hypot(size.width - origin.x, origin.y)),
        max(hypot(origin.x, size.height - origin.y), hypot(size.width - origin.x, size.height - origin.y)),
    )
}

// Wraps the app below NavaTheme. wantDark is the theme the settings and the
// phone ask for; content gets the theme to draw with (the old one until the
// old frame is captured, then the new one under the reveal).
@Composable
fun ThemeRevealHost(wantDark: Boolean, reduceMotion: Boolean, onScreen: () -> Boolean, content: @Composable (dark: Boolean) -> Unit) {
    var shownDark by remember { mutableStateOf(wantDark) }
    var snapshot by remember { mutableStateOf<ImageBitmap?>(null) }
    var center by remember { mutableStateOf(Offset.Zero) }
    var cover by remember { mutableStateOf(0f) }
    val radius = remember { Animatable(0f) }
    val layer = rememberGraphicsLayer()
    var rootOnScreen by remember { mutableStateOf(Offset.Zero) }
    var rootSize by remember { mutableStateOf(IntSize.Zero) }
    val reduce by rememberUpdatedState(reduceMotion)

    LaunchedEffect(wantDark) {
        val request = ThemeReveal.take()
        when (ThemeReveal.mode(wantDark != shownDark, reduce, onScreen())) {
            ThemeReveal.Mode.NONE -> return@LaunchedEffect
            ThemeReveal.Mode.INSTANT -> { snapshot = null; shownDark = wantDark; return@LaunchedEffect }
            ThemeReveal.Mode.REVEAL -> Unit
        }
        val size = Size(rootSize.width.toFloat(), rootSize.height.toFloat())
        // The old theme's last frame, once; a failed capture just switches.
        val old = if (size.width > 0f) runCatching { layer.toImageBitmap() }.getOrNull() else null
        if (old == null) { shownDark = wantDark; return@LaunchedEffect }
        center = ThemeReveal.origin(request?.originOnScreen, rootOnScreen, size)
        cover = ThemeReveal.coverRadius(center, size)
        radius.snapTo(0f)
        snapshot = old
        shownDark = wantDark
        try {
            radius.animateTo(cover, tween(ThemeReveal.DURATION_MS, easing = ThemeReveal.Easing))
        } finally {
            snapshot = null
        }
    }

    val path = remember { Path() }
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { rootOnScreen = it.positionOnScreen(); rootSize = it.size }
            .drawWithContent {
                // The screen is drawn into the layer (so its last frame can be
                // captured), then the layer is drawn.
                layer.record { this@drawWithContent.drawContent() }
                drawLayer(layer)
                val old = snapshot ?: return@drawWithContent
                path.reset()
                path.addOval(androidx.compose.ui.geometry.Rect(center, radius.value))
                clipPath(path, ClipOp.Difference) { drawImage(old) }
            },
    ) {
        content(shownDark)
    }
}
