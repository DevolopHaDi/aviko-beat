package com.avikobeat.app.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.avikobeat.app.R
import com.avikobeat.app.data.LocalMix
import com.avikobeat.app.data.LocalMixKind
import com.avikobeat.app.data.LocalSearch
import com.avikobeat.app.data.Song
import com.avikobeat.app.playback.MediaItems
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

// The name of a mix, in the app's language.
@Composable
fun mixTitle(m: LocalMix): String = when (m.kind) {
    LocalMixKind.DAILY -> if (m.feel.isNotEmpty()) stringResource(R.string.mix_daily_feel, num(m.label.toIntOrNull() ?: 1), feelName(m.feel))
        else stringResource(R.string.mix_daily, num(m.label.toIntOrNull() ?: 1))
    LocalMixKind.ON_REPEAT -> stringResource(R.string.mix_on_repeat)
    LocalMixKind.MOST_PLAYED -> stringResource(R.string.mix_most_played)
    LocalMixKind.RECENTLY_ADDED -> stringResource(R.string.mix_recently_added)
    LocalMixKind.FORGOTTEN -> stringResource(R.string.mix_forgotten)
    LocalMixKind.LIKED -> stringResource(R.string.mix_liked)
    LocalMixKind.UNHEARD -> stringResource(R.string.mix_unheard)
    LocalMixKind.GENRE -> stringResource(R.string.mix_genre, m.label)
    LocalMixKind.DECADE -> stringResource(R.string.mix_decade, num(m.label.toIntOrNull() ?: 0))
    LocalMixKind.CALM -> stringResource(R.string.mix_calm)
    LocalMixKind.ENERGY -> stringResource(R.string.mix_energy)
    LocalMixKind.FOLDER -> stringResource(R.string.mix_folder, m.label)
    LocalMixKind.PARTY -> stringResource(R.string.mix_party)
    LocalMixKind.FOCUS -> stringResource(R.string.mix_focus)
    LocalMixKind.NIGHT -> stringResource(R.string.mix_night)
    LocalMixKind.UPBEAT -> stringResource(R.string.mix_upbeat)
    LocalMixKind.MELANCHOLY -> stringResource(R.string.mix_melancholy)
    LocalMixKind.RADIO -> stringResource(R.string.mix_radio, m.label)
}

// What a sound-made daily mix sounds like (SoundMixes.Feel).
@Composable
fun feelName(feel: String): String = when (feel) {
    "UPBEAT" -> stringResource(R.string.feel_upbeat)
    "INTENSE" -> stringResource(R.string.feel_intense)
    "BRIGHT" -> stringResource(R.string.feel_bright)
    "MELLOW" -> stringResource(R.string.feel_mellow)
    "WARM" -> stringResource(R.string.feel_warm)
    else -> stringResource(R.string.feel_wistful)
}

// Each kind keeps its own two colours (a daily mix by its number, a genre
// by its name), so a mix is recognised at a glance.
fun mixColors(m: LocalMix): List<Color> = when (m.kind) {
    LocalMixKind.DAILY -> listOf(
        listOf(Color(0xFFFA2D48), Color(0xFF7A1030)),
        listOf(Color(0xFF3A86FF), Color(0xFF1B3A7A)),
        listOf(Color(0xFF06A77D), Color(0xFF064E3B)),
        listOf(Color(0xFFFF9F0A), Color(0xFF8A3B00)),
    )[((m.label.toIntOrNull() ?: 1) - 1).mod(4)]
    LocalMixKind.ON_REPEAT -> listOf(Color(0xFFFF375F), Color(0xFF6A0D2B))
    LocalMixKind.MOST_PLAYED -> listOf(Color(0xFFFF8A3D), Color(0xFFE0336A))
    LocalMixKind.RECENTLY_ADDED -> listOf(Color(0xFF30D5C8), Color(0xFF0B5D6B))
    LocalMixKind.FORGOTTEN -> listOf(Color(0xFFB57EDC), Color(0xFF4A2370))
    LocalMixKind.LIKED -> listOf(Brand.Pink, Brand.Violet)
    LocalMixKind.UNHEARD -> listOf(Color(0xFF64D2FF), Color(0xFF1C4E80))
    LocalMixKind.CALM -> listOf(Color(0xFF7FB3D5), Color(0xFF2C3E50))
    LocalMixKind.ENERGY -> listOf(Color(0xFFFFD60A), Color(0xFFFF453A))
    LocalMixKind.PARTY -> listOf(Color(0xFFFF2D95), Color(0xFF5E17EB))
    LocalMixKind.FOCUS -> listOf(Color(0xFF5AC8FA), Color(0xFF1D3557))
    LocalMixKind.NIGHT -> listOf(Color(0xFF6C5CE7), Color(0xFF0B0C2A))
    LocalMixKind.UPBEAT -> listOf(Color(0xFFFFB800), Color(0xFFFF5E3A))
    LocalMixKind.MELANCHOLY -> listOf(Color(0xFF8E9AAF), Color(0xFF3D405B))
    LocalMixKind.RADIO -> listOf(Color(0xFF34C759), Color(0xFF0B4F2A))
    LocalMixKind.GENRE, LocalMixKind.DECADE, LocalMixKind.FOLDER -> tagColors(m.id)
}

// A mix's cover, made from its songs' own artwork: up to four covers in a
// grid, a wash of the mix's colours over the lower half and its name.
@Composable
fun MixCover(m: LocalMix, size: Dp, modifier: Modifier = Modifier, showTitle: Boolean = true) {
    val colors = mixColors(m)
    Box(modifier.size(size).clip(RoundedCornerShape(12.dp)).background(Brush.linearGradient(colors))) {
        Collage(m.songs, size)
        Box(
            Modifier.matchParentSize().background(
                Brush.verticalGradient(listOf(colors[0].copy(alpha = 0.10f), colors[1].copy(alpha = 0.55f), colors[1].copy(alpha = 0.92f))),
            ),
        )
        if (showTitle) FitText(
            mixTitle(m),
            Modifier.align(Alignment.BottomStart).padding(horizontal = 12.dp, vertical = 10.dp),
            style = MaterialTheme.typography.titleMedium.copy(fontSize = if (size >= 200.dp) 24.sp else 17.sp),
            color = Color.White, maxLines = 2, minSize = 11.sp,
        )
    }
}

// One mix: its cover (tap opens it), a 48 dp play button over it, and the
// number of its songs under it (no artist names, since 2.5.3).
@Composable
fun MixCard(m: LocalMix, size: Dp, onOpen: () -> Unit, onPlay: () -> Unit, modifier: Modifier = Modifier) {
    val interaction = remember { MutableInteractionSource() }
    val label = mixTitle(m)
    Column(modifier.width(size).testTag("mix-" + m.id)) {
        Box(Modifier.pressScale(interaction, 0.97f).clickable(interaction, null, onClickLabel = label, role = Role.Button, onClick = onOpen)) {
            MixCover(m, size)
            Box(
                Modifier.align(Alignment.TopEnd).padding(4.dp).size(48.dp).clip(CircleShape)
                    .clickable(onClickLabel = stringResource(R.string.action_play), role = Role.Button, onClick = onPlay)
                    .testTag("mix-play-" + m.id),
                contentAlignment = Alignment.Center,
            ) {
                Box(Modifier.size(36.dp).clip(CircleShape).background(Color.Black.copy(alpha = 0.32f)), contentAlignment = Alignment.Center) {
                    NIcon(Ic.play, stringResource(R.string.action_play), tint = Color.White, size = 20.dp)
                }
            }
        }
        Spacer(Modifier.size(6.dp))
        // 2.5.3: no artist names under a mix card, only how many songs it has.
        val sub = pluralStringResource(R.plurals.count_songs, m.songs.size, num(m.songs.size))
        Text(sub, style = MaterialTheme.typography.bodySmall, color = muted, modifier = Modifier.testTag("mix-sub-" + m.id))
    }
}

// Home of the Myket build: the mixes of the phone's own songs are the main
// content. Daily mixes in a row at the top, the others in a grid below.
@Composable
fun LocalHomeScreen(vm: MainViewModel, onGrant: () -> Unit) {
    val lib by vm.library.collectAsState()
    val mixes by vm.localMixes.collectAsState()
    val list = rememberLazyListState()
    val title = stringResource(R.string.nav_home)
    val daily = remember(mixes) { mixes.filter { it.kind == LocalMixKind.DAILY } }
    val others = remember(mixes) { mixes.filter { it.kind != LocalMixKind.DAILY } }
    TabPage(title, list) { collapse ->
        LazyColumn(Modifier.fillMaxSize().testTag("local-home"), list, contentPadding = ScreenBottomPadding) {
            item(key = "head") {
                LargeTitle(title, subtitle = greeting(), collapse = collapse) {
                    GlassCircle(Ic.settings, stringResource(R.string.settings_title)) { vm.nav.push(Screen.SettingsScreen) }
                }
            }
            when {
                !lib.hasPermission && !lib.loading -> item(key = "perm") {
                    EmptyState(Ic.lock, stringResource(R.string.perm_denied_title), stringResource(R.string.local_perm_body), action = stringResource(R.string.action_grant), onAction = onGrant)
                }
                lib.loading && lib.songs.isEmpty() -> item(key = "load") {
                    Row(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                        androidx.compose.material3.CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                    }
                }
                lib.songs.isEmpty() -> item(key = "empty") {
                    EmptyState(Ic.note, stringResource(R.string.local_home_empty_title), stringResource(R.string.local_home_empty_body))
                }
                else -> {
                    if (daily.isNotEmpty()) {
                        item(key = "todayH") { SectionHeader(stringResource(R.string.local_home_today)) }
                        item(key = "todayS") {
                            Text(stringResource(R.string.mix_new_every_day), Modifier.padding(horizontal = 20.dp), style = MaterialTheme.typography.bodySmall, color = muted)
                        }
                        item(key = "today") {
                            LazyRow(Modifier.padding(top = 10.dp), contentPadding = PaddingValues(horizontal = 20.dp), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                                items(daily, key = { it.id }) { m ->
                                    MixCard(m, 200.dp, { vm.nav.push(Screen.LocalMixDetail(m.id)) }, { vm.player.playSongs(m.songs) })
                                }
                            }
                        }
                    }
                    if (others.isNotEmpty()) {
                        item(key = "moreH") { SectionHeader(stringResource(R.string.local_home_more)) }
                        // Two cards a row; plain rows of a LazyColumn (no
                        // nested grid), light on a slow phone.
                        val rows = others.chunked(2)
                        itemsIndexed(rows, key = { _, r -> "row-" + r.first().id }) { _, row ->
                            androidx.compose.foundation.layout.BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 8.dp)) {
                                val w = (maxWidth - 16.dp) / 2
                                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                                    row.forEach { m -> MixCard(m, w, { vm.nav.push(Screen.LocalMixDetail(m.id)) }, { vm.player.playSongs(m.songs) }) }
                                }
                            }
                        }
                    }
                    if (mixes.size <= 2) item(key = "few") {
                        Text(stringResource(R.string.local_home_few_body), Modifier.fillMaxWidth().padding(24.dp), style = MaterialTheme.typography.bodyMedium, color = muted)
                    }
                }
            }
        }
    }
}

// One mix, as a list of songs with play and shuffle.
@Composable
fun LocalMixScreen(vm: MainViewModel, id: String, onMore: (Song) -> Unit) {
    val mixes by vm.localMixes.collectAsState()
    val radio by vm.radio.collectAsState()
    val m = mixes.firstOrNull { it.id == id } ?: radio?.takeIf { it.id == id }
    if (m == null) {
        // The day changed (the mixes were made again) or the songs went.
        Missing(vm)
        return
    }
    CollectionScreen(
        vm, mixTitle(m), m.artists.joinToString("، "),
        pluralStringResource(R.plurals.count_songs, m.songs.size, num(m.songs.size)) +
            (if (m.kind == com.avikobeat.app.data.LocalMixKind.RADIO) "" else " · " + stringResource(R.string.mix_new_every_day)),
        m.songs, { s, _ -> onMore(s) },
        art = { mod -> MixCover(m, 264.dp, mod, showTitle = false) },
    )
}

// Search of the Myket build: the songs on the phone only.
@Composable
fun LocalSearchScreen(vm: MainViewModel, onMore: (Song) -> Unit) {
    var query by rememberSaveable { mutableStateOf("") }
    val ui by vm.player.flow.collectAsState()
    val lib by vm.library.collectAsState()
    val found by produceState(emptyList<Song>() to "", query, lib.songs) {
        if (query.isBlank()) { value = emptyList<Song>() to query; return@produceState }
        delay(150)
        value = withContext(Dispatchers.Default) { LocalSearch.find(query, lib.songs) } to query
    }
    val (songs, forQuery) = found
    val list = rememberLazyListState()
    val pageTitle = stringResource(R.string.nav_search)
    val currentId = MediaItems.songId(ui.current)
    TabPage(pageTitle, list) { collapse ->
        LazyColumn(Modifier.fillMaxSize(), list, contentPadding = ScreenBottomPadding) {
            item(key = "field") {
                Column {
                    LargeTitle(pageTitle, collapse = collapse)
                    SearchField(query, { query = it }, stringResource(R.string.search_hint), Modifier.padding(horizontal = 16.dp))
                }
            }
            if (query.isBlank()) {
                item(key = "empty") { EmptyState(Ic.search, stringResource(R.string.search_empty_title), stringResource(R.string.search_empty_body)) }
                return@LazyColumn
            }
            if (forQuery == query && songs.isEmpty()) {
                item(key = "none") { EmptyState(Ic.search, stringResource(R.string.search_no_results, query.trim()), stringResource(R.string.search_no_results_body)) }
            }
            itemsIndexed(songs, key = { _, s -> "s" + s.id }) { i, s ->
                SongRow(s, s.id == currentId, ui.isPlaying, { vm.player.playSongs(songs, i) }, { onMore(s) }, Modifier.heightIn(min = 56.dp))
            }
        }
    }
}
