package com.avikobeat.app.ui

import android.os.Build
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avikobeat.app.Nava
import com.avikobeat.app.R
import com.avikobeat.app.playback.LockScreenRules
import com.avikobeat.app.playback.PlayerConnection
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

// The player over the lock screen, Samsung Music style: the time, a big
// rounded cover on a blurred copy of itself, title and artist, the seek
// line, previous / play / next, and a row with shuffle, queue, heart and
// repeat. A swipe up or back closes it and leaves the system lock screen.
// Only the queue leads into the app, after the system unlock (onQueue).
// Light for a Galaxy A04: the blurred backdrop is a small picture (48 dp)
// stretched and blurred once (Android 12+; on older phones the stretched
// small picture alone), no moving effects, and with reduced motion the
// swipe does not follow the finger.
@Composable
fun LockPlayerScreen(
    player: PlayerConnection,
    liked: Set<String>,
    onLike: () -> Unit,
    onDismiss: () -> Unit,
    onStopped: () -> Unit = onDismiss,
    onQueue: (() -> Unit)? = null,
) {
    val ui by player.flow.collectAsState()
    val now = rememberNowItem(ui) { id -> id?.let { Nava.library.flow.value.byId[it] } }
    val motion = LocalMotion.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val offset = remember { Animatable(0f) }
    // Nothing queued any more (stopped): close.
    LaunchedEffect(ui.connected, ui.hasMedia) {
        if (ui.connected && !ui.hasMedia) onStopped()
    }
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
            .testTag("lockPlayer")
            .pointerInput(motion.reduced) {
                var total = 0f
                detectVerticalDragGestures(
                    onDragStart = { total = 0f },
                    onDragEnd = {
                        val dp = with(density) { total.toDp().value }
                        if (LockScreenRules.dismisses(dp)) onDismiss()
                        else if (!motion.reduced) scope.launch { offset.animateTo(0f, tween(180)) }
                    },
                    onDragCancel = { if (!motion.reduced) scope.launch { offset.snapTo(0f) } },
                ) { change, dy ->
                    change.consume()
                    total += dy
                    // Up only: the player follows the finger upwards.
                    if (!motion.reduced) scope.launch { offset.snapTo(total.coerceAtMost(0f)) }
                }
            },
    ) {
        if (now != null) {
            val blur = Build.VERSION.SDK_INT >= 31
            Cover(
                now.art,
                Modifier.fillMaxSize().then(if (blur) Modifier.blur(28.dp) else Modifier),
                shape = RectangleShape, size = 48.dp,
            )
        }
        Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
        Column(
            Modifier
                .fillMaxSize()
                .graphicsLayer { translationY = offset.value; alpha = 1f - (kotlin.math.abs(offset.value) / (size.height.coerceAtLeast(1f))).coerceIn(0f, 0.6f) }
                .safeDrawingPadding()
                .padding(horizontal = 24.dp, vertical = 16.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Clock()
            Spacer(Modifier.height(12.dp))
            // The cover takes the room left over, so small screens and large
            // fonts never push the buttons off the screen.
            BoxWithConstraints(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                if (now != null) {
                    val side = minOf(maxWidth, maxHeight, 320.dp)
                    Cover(now.art, Modifier.size(side), shape = RoundedCornerShape(24.dp), size = side)
                }
            }
            if (now != null) {
                Spacer(Modifier.height(20.dp))
                FitText(now.title, Modifier.fillMaxWidth(), style = MaterialTheme.typography.titleLarge, color = Color.White, maxLines = 2, textAlign = TextAlign.Center)
                Spacer(Modifier.height(4.dp))
                FitText(now.subtitle, Modifier.fillMaxWidth(), style = MaterialTheme.typography.bodyLarge, color = Color.White.copy(alpha = 0.72f), maxLines = 2, textAlign = TextAlign.Center)
                Spacer(Modifier.height(12.dp))
                val pos = rememberPosition(player, ui)
                GlassSeekBar(durationMs = ui.durationMs, position = pos, playing = ui.isPlaying, tone = null, onSeek = { player.seekTo(it) })
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Ltr) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically) {
                        TransportButton(Ic.prev, stringResource(R.string.cd_prev), 48.dp) { player.previous() }
                        TransportButton(
                            if (ui.playWhenReady) Ic.pause else Ic.play,
                            stringResource(if (ui.playWhenReady) R.string.cd_pause else R.string.cd_play), 56.dp, playPause = ui.playWhenReady,
                        ) { player.togglePlay() }
                        TransportButton(Ic.next, stringResource(R.string.cd_next), 48.dp) { player.next() }
                    }
                }
                Row(
                    Modifier.fillMaxWidth().testTag("lockPlayerExtras"),
                    horizontalArrangement = Arrangement.SpaceEvenly, verticalAlignment = Alignment.CenterVertically,
                ) {
                    LockToggle(Ic.shuffle, stringResource(R.string.cd_shuffle), ui.shuffle) { player.toggleShuffle() }
                    if (onQueue != null) LockToggle(Ic.queue, stringResource(R.string.player_queue), null, onQueue)
                    val key = com.avikobeat.app.library.LikeStore.keyOf(ui.current)
                    if (key != null) {
                        val on = key in liked
                        LockToggle(
                            if (on) Ic.heartFilled else Ic.heart,
                            stringResource(if (on) R.string.action_favorite_remove else R.string.action_favorite_add),
                            null, onLike,
                        )
                    }
                    val repeat = ui.repeat
                    LockToggle(
                        if (repeat == androidx.media3.common.Player.REPEAT_MODE_ONE) Ic.repeatOne else Ic.repeat,
                        stringResource(
                            when (repeat) {
                                androidx.media3.common.Player.REPEAT_MODE_ALL -> R.string.cd_repeat_all_on
                                androidx.media3.common.Player.REPEAT_MODE_ONE -> R.string.cd_repeat_one_on
                                else -> R.string.cd_repeat_off
                            },
                        ),
                        repeat != androidx.media3.common.Player.REPEAT_MODE_OFF,
                    ) { player.cycleRepeat() }
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.lock_player_dismiss_hint),
                style = MaterialTheme.typography.labelMedium, color = Color.White.copy(alpha = 0.6f), textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

// A 48 dp button of the lower row. on = null for a plain action; true/false
// for shuffle and repeat, shown by a dim icon when off and a dot when on.
@Composable
private fun LockToggle(icon: Int, label: String, on: Boolean?, onClick: () -> Unit) {
    Box(
        Modifier
            .size(56.dp)
            .clip(CircleShape)
            .clickable(role = Role.Button, onClickLabel = label, onClick = onClick)
            .semantics {
                contentDescription = label
                if (on != null) selected = on
            },
        contentAlignment = Alignment.Center,
    ) {
        NIcon(icon, null, tint = if (on == false) Color.White.copy(alpha = 0.5f) else Color.White, size = 24.dp)
        if (on == true) {
            Box(Modifier.align(Alignment.BottomCenter).padding(bottom = 8.dp).size(4.dp).clip(CircleShape).background(Color.White))
        }
    }
}

// The time, as the lock screen shows it (the player covers the system clock).
@Composable
private fun Clock() {
    val context = LocalContext.current
    val text by produceState("") {
        val f = android.text.format.DateFormat.getTimeFormat(context)
        while (true) {
            val now = System.currentTimeMillis()
            value = f.format(java.util.Date(now))
            delay(60_000 - now % 60_000 + 50)
        }
    }
    Text(text, style = MaterialTheme.typography.headlineMedium.copy(fontSize = 56.sp, lineHeight = 64.sp), color = Color.White, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth())
}
