package com.avikobeat.app.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.DragInteraction
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avikobeat.app.Nava
import com.avikobeat.app.R
import com.avikobeat.app.lyrics.LyricLine
import com.avikobeat.app.lyrics.Lyrics
import com.avikobeat.app.playback.PlayerUi

private val White = Color.White
private val Dim = Color.White.copy(alpha = 0.38f)

@Composable
fun LyricsPane(vm: MainViewModel, ui: PlayerUi, now: NowItem, modifier: Modifier) {
    val song = now.song
    val cat = now.catalog
    // A catalog song shows only the owner's lyrics file (lyricsUrl), unless the
    // remote config turns catalog lyrics off; a phone song its own lyrics.
    val catalogLyrics = Nava.config.flag("lyrics")
    val version by Nava.lyrics.version.collectAsState()
    // 2.5.2: a lookup the network broke off is asked again when the network
    // changes (Wi-Fi, mobile data, a VPN on or off) or the online toggle
    // changes; what is shown stays until the new answer is in.
    val netTick by com.avikobeat.app.net.LookupNet.changes.collectAsState()
    val settings by com.avikobeat.app.Settings.flow.collectAsState()
    val lyricsOnline = settings.lyricsOnline
    val shownFor = remember { arrayOf<Any?>(null) }
    val loaded by produceState<Pair<Boolean, Lyrics?>>(false to null, song?.id, cat?.id, cat?.lyricsUrl, version, netTick, lyricsOnline) {
        val songKey = song?.id to cat?.id
        if (shownFor[0] != songKey) value = false to null
        shownFor[0] = songKey
        value = true to when {
            song != null -> Nava.lyrics.load(song)
            cat != null -> Nava.lyrics.loadCatalog(cat, ownersToo = catalogLyrics)
            else -> null
        }
    }
    var editing by remember { mutableStateOf(false) }
    val target = lyricsTargetOf(now)
    val (done, lyrics) = loaded
    Box(modifier) {
        when {
            !done -> Unit
            lyrics is Lyrics.Synced -> SyncedLyrics(lyrics, vm, ui, Modifier.fillMaxSize())
            lyrics is Lyrics.Plain -> PlainLyrics(
                lyrics.text,
                Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 24.dp, vertical = 16.dp),
                MaterialTheme.typography.titleLarge.copy(lineHeight = 36.sp),
                White,
            )
            else -> LyricsEmpty(com.avikobeat.app.lyrics.LyricsRules.kind(song?.id, cat?.id), Modifier.fillMaxSize()) { editing = true }
        }
    }
    if (editing && target != null) LyricsEditorSheet(vm, target, now.art, now.title, now.subtitle) { editing = false }
}

// 2.5.3: one Text per line, each in its own direction (LyricsDirection),
// so an English or Finglish line sits on the left and a Persian line on the
// right whatever the app's language. Also used by the lyrics editor's preview.
@Composable
internal fun PlainLyrics(text: String, modifier: Modifier, style: androidx.compose.ui.text.TextStyle, color: Color) {
    val lines = remember(text) { text.replace("\r\n", "\n").split('\n') }
    val dirs = remember(lines) { com.avikobeat.app.lyrics.LyricsDirection.of(lines) }
    Column(modifier) {
        lines.forEachIndexed { k, line ->
            Text(line, Modifier.fillMaxWidth(), style = directed(style, dirs[k]), color = color, textAlign = alignOf(dirs[k]))
        }
    }
}

// A line's own direction and side, not the app's (TextAlign.Start would
// follow the app's right-to-left layout).
internal fun directed(style: androidx.compose.ui.text.TextStyle, rtl: Boolean) =
    style.copy(textDirection = if (rtl) TextDirection.Rtl else TextDirection.Ltr)

internal fun alignOf(rtl: Boolean) = if (rtl) TextAlign.Right else TextAlign.Left

// No lyrics. A phone song: how lyrics get here, and «افزودن متن». A catalog
// song: only a plain line, nothing to add.
@Composable
internal fun LyricsEmpty(kind: com.avikobeat.app.lyrics.LyricsRules.Kind, modifier: Modifier = Modifier, onAdd: () -> Unit) {
    val rules = com.avikobeat.app.lyrics.LyricsRules
    Column(modifier.verticalScroll(rememberScrollState()), horizontalAlignment = Alignment.CenterHorizontally) {
        EmptyState(
            Ic.lyrics,
            stringResource(R.string.player_no_lyrics),
            if (rules.showsHintInEmpty(kind)) stringResource(R.string.player_no_lyrics_hint) else null,
            action = if (rules.showsAddInEmpty(kind)) stringResource(R.string.action_add_lyrics) else null,
            onAction = onAdd,
        )
    }
}

// Lines scroll to keep the sung one a third of the way down; it is drawn
// bright and fills from the start of the line as it is sung, word by word
// when the file has word times. 2.5.3: the start is the line's own
// (LyricsDirection): left for an English or Finglish line, right for a
// Persian one, in either app language.
@Composable
private fun SyncedLyrics(lyrics: Lyrics.Synced, vm: MainViewModel, ui: PlayerUi, modifier: Modifier) {
    val pos = rememberPosition(vm.player, ui)
    val current by remember(lyrics) { derivedStateOf { lyrics.indexAt(pos.value + 120) } }
    val dirs = remember(lyrics) { com.avikobeat.app.lyrics.LyricsDirection.of(lyrics.lines.map { it.text }) }
    val list = rememberLazyListState()
    val motion = LocalMotion.current
    var userAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(list) {
        list.interactionSource.interactions.collect { if (it is DragInteraction.Start || it is DragInteraction.Stop) userAt = System.currentTimeMillis() }
    }
    LaunchedEffect(current) {
        if (System.currentTimeMillis() - userAt < 3500) return@LaunchedEffect
        val target = current.coerceAtLeast(0)
        if (motion.reduced) list.scrollToItem(target) else list.animateScrollToItem(target)
    }
    BoxWithConstraints(modifier) {
        val top = maxHeight * 0.3f
        LazyColumn(
            state = list,
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(top = top, bottom = maxHeight * 0.6f, start = 24.dp, end = 24.dp),
        ) {
            itemsIndexed(lyrics.lines, key = { i, _ -> i }) { i, line ->
                LyricRow(
                    line = line,
                    rtl = dirs[i],
                    state = when {
                        i == current -> 0
                        i < current -> -1
                        else -> 1
                    },
                    fill = { com.avikobeat.app.lyrics.LyricsFill.fraction(lyrics, i, pos.value) },
                    onClick = { vm.player.seekTo(line.timeMs) },
                )
            }
        }
    }
}

@Composable
private fun LyricRow(line: LyricLine, rtl: Boolean, state: Int, fill: () -> Float, onClick: () -> Unit) {
    val motion = LocalMotion.current
    val active = state == 0
    val softBlur = !motion.reduced && android.os.Build.VERSION.SDK_INT >= 31
    val blurPx = with(androidx.compose.ui.platform.LocalDensity.current) { 1.6.dp.toPx() }
    val scale by animateFloatAsState(if (active) 1f else 0.9f, motion.spring(0.7f, 300f), label = "s")
    val alpha by animateFloatAsState(if (active) 1f else if (state < 0) 0.30f else 0.42f, motion.tween(300), label = "a")
    Box(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clickable(onClick = onClick)
            .padding(vertical = 10.dp)
            .graphicsLayer {
                scaleX = scale; scaleY = scale
                this.alpha = alpha
                transformOrigin = TransformOrigin(0.5f, 0.5f)
                // Lines away from the sung one go soft (Android 12+, not
                // when motion is reduced). One static blur per line, so a
                // scroll costs no extra passes.
                if (!active && softBlur) renderEffect = androidx.compose.ui.graphics.BlurEffect(blurPx, blurPx)
            },
    ) {
        if (line.isBreak) {
            Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
                PlayingBars(active, color = White)
            }
            return@Box
        }
        val style = directed(MaterialTheme.typography.headlineMedium.copy(fontWeight = FontWeight.ExtraBold, fontSize = 27.sp, lineHeight = 38.sp), rtl)
        val align = alignOf(rtl)
        if (!active) {
            Text(line.text, Modifier.fillMaxWidth(), style = style, color = if (state < 0) White else Dim, textAlign = align)
        } else {
            var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
            Text(line.text, Modifier.fillMaxWidth(), style = style, color = White.copy(alpha = 0.62f), textAlign = align, onTextLayout = { layout = it })
            // The bright copy, revealed line by line up to the sung point.
            Text(
                line.text,
                Modifier.fillMaxWidth().drawWithContent {
                    val l = layout ?: return@drawWithContent drawContent()
                    // Each row fills from the line's own start side (LyricsDirection.reveal).
                    val spans = (0 until l.lineCount).map { k -> l.getLineLeft(k) to l.getLineRight(k) }
                    for ((k, x) in com.avikobeat.app.lyrics.LyricsDirection.reveal(spans, fill(), rtl).withIndex()) {
                        clipRect(x.first, l.getLineTop(k), x.second, l.getLineBottom(k)) { this@drawWithContent.drawContent() }
                    }
                },
                style = style, color = White, textAlign = align,
            )
        }
    }
}
