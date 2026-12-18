package com.avikobeat.app.ui

import android.graphics.Bitmap
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import com.avikobeat.app.R
import com.avikobeat.app.art.Artwork
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.currentCoroutineContext

// The cover of the track that plays now. All of its state is keyed by the
// track: on a new track the old picture is dropped at once and the
// placeholder shows until this track's own picture arrives (at once when it
// is already in memory). A load still running for the old track is
// cancelled with it, and a result that comes back anyway is thrown away.
@Composable
fun TrackCover(
    model: ArtModel,
    size: Dp,
    modifier: Modifier = Modifier,
    peek: (ArtModel, Int) -> Bitmap? = ::peekArt,
    load: suspend (ArtModel, Int) -> Bitmap? = { m, px -> loadArt(m, px, priority = true) },
    // The phone only (memory, the song's file, saved covers): no network.
    loadLocal: suspend (ArtModel, Int) -> Bitmap? = { m, px -> loadArt(m, px, allowNetwork = false) },
    onBitmap: (Bitmap?) -> Unit = {},
) {
    val motion = LocalMotion.current
    val px = with(LocalDensity.current) { size.roundToPx() }.coerceAtLeast(400)
    val shownKey by rememberUpdatedState(model.key)
    val report by rememberUpdatedState(onBitmap)
    val gen by Artwork.generation.collectAsState()
    key(model.key, px, gen) {
        val trackKey = model.key
        val cached = remember { peek(model, px) }
        var image by remember { mutableStateOf(cached?.asImageBitmap()) }
        val alpha = remember { Animatable(1f) }
        var phase by remember { mutableStateOf(CoverLoad.initial(cached != null)) }
        val opaque by remember { derivedStateOf { alpha.value >= 1f } }
        val tick by Artwork.retryTick.collectAsState()
        val arrived by Artwork.arrived.collectAsState()
        // The parent hears about the new track at once: its picture, or none.
        LaunchedEffect(Unit) { report(cached) }
        LaunchedEffect(if (image == null) tick to arrived else null) {
            if (image != null) return@LaunchedEffect
            // A saved cover is drawn at once: no placeholder before it, no fade.
            if (phase == CoverPhase.PENDING) {
                val local = loadLocal(model, px)
                currentCoroutineContext().ensureActive()
                if (shownKey != trackKey) return@LaunchedEffect
                if (local != null) {
                    image = local.asImageBitmap()
                    phase = CoverPhase.SHOWN
                    report(local)
                    return@LaunchedEffect
                }
                phase = CoverLoad.afterDisk(false)
            }
            val b = load(model, px)
            currentCoroutineContext().ensureActive()
            if (b == null || shownKey != trackKey) return@LaunchedEffect
            val fade = CoverLoad.fades(fromNetwork = true, reducedMotion = motion.reduced)
            if (fade) alpha.snapTo(0f)
            image = b.asImageBitmap()
            phase = CoverPhase.SHOWN
            report(b)
            if (fade) alpha.animateTo(1f, tween(320))
        }
        Box(modifier) {
            if (CoverLoad.showsPlaceholder(phase) || (image != null && !opaque)) GeneratedCover(model, Modifier.fillMaxSize().testTag("coverPlaceholder"))
            else if (image == null) Box(Modifier.fillMaxSize().background(LocalExtra.current.grouped).testTag("coverPending"))
            image?.let {
                Image(
                    it, stringResource(R.string.cd_cover),
                    Modifier.fillMaxSize().testTag("coverImage").graphicsLayer { this.alpha = alpha.value },
                    contentScale = ContentScale.Crop,
                )
            }
        }
    }
}
