package com.avikobeat.app.ui

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.avikobeat.app.Nava
import com.avikobeat.app.R
import com.avikobeat.app.lyrics.LyricsInput
import com.avikobeat.app.lyrics.LyricsTarget
import kotlinx.coroutines.launch

// Where the user's lyrics for what is playing go: phone songs only, catalog
// songs show the owner's lyrics and take none from the user (1.5.3).
fun lyricsTargetOf(now: NowItem): LyricsTarget? =
    com.avikobeat.app.lyrics.LyricsRules.target(now.song?.id, now.catalog?.id)

// Add, change or remove the user's own lyrics for one phone song: paste the text, or pick an .lrc / .txt file (its text comes
// into the box to check before saving). LRC time tags make synced lyrics;
// plain text scrolls. Kept on the phone only (Room), per song.
@Composable
fun LyricsEditorSheet(vm: MainViewModel, target: LyricsTarget, art: ArtModel?, title: String, subtitle: String?, onDismiss: () -> Unit) {
    val res = androidx.compose.ui.platform.LocalResources.current
    val scope = rememberCoroutineScope()
    var text by remember { mutableStateOf("") }
    var existing by remember { mutableStateOf<String?>(null) }
    var loaded by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    LaunchedEffect(target) {
        existing = Nava.lyrics.userText(target)
        if (text.isEmpty()) text = existing.orEmpty()
        loaded = true
    }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) scope.launch {
            val t = Nava.lyrics.readFile(uri)
            if (t == null) vm.toast(res.getString(R.string.lyrics_import_failed)) else text = t
        }
    }
    NavaSheet(onDismiss) {
        Column(Modifier.fillMaxWidth().imePadding()) {
            SheetHeader(art, stringResource(if (existing != null) R.string.lyrics_edit_title else R.string.lyrics_add_title), listOfNotNull(title, subtitle).joinToString(" · "))
            Text(
                stringResource(R.string.lyrics_add_body),
                Modifier.padding(horizontal = 24.dp),
                style = MaterialTheme.typography.bodyMedium, color = muted,
            )
            Spacer(Modifier.size(12.dp))
            OutlinedTextField(
                text, { text = it.take(LyricsInput.MAX_CHARS) },
                Modifier.fillMaxWidth().padding(horizontal = 20.dp).heightIn(min = 180.dp, max = 320.dp),
                label = { Text(stringResource(R.string.lyrics_paste_hint)) },
                // Each pasted line takes its own direction while typing.
                textStyle = androidx.compose.material3.LocalTextStyle.current.copy(textDirection = androidx.compose.ui.text.style.TextDirection.Content),
                enabled = loaded,
            )
            if (text.isNotBlank()) {
                Text(
                    stringResource(if (LyricsInput.isSynced(text)) R.string.lyrics_kind_synced else R.string.lyrics_kind_plain),
                    Modifier.padding(horizontal = 24.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.bodySmall, color = muted,
                )
                // 2.5.3: a preview of the first lines as the player shows
                // them, each in its own direction (left for English or
                // Finglish, right for Persian), whatever the app's language.
                val preview = remember(text) { previewLines(text) }
                if (preview.isNotEmpty()) {
                    Text(
                        stringResource(R.string.lyrics_preview),
                        Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium, color = muted,
                    )
                    PlainLyrics(
                        preview.joinToString("\n"),
                        Modifier.fillMaxWidth().padding(horizontal = 24.dp, vertical = 2.dp),
                        MaterialTheme.typography.bodyMedium,
                        MaterialTheme.colorScheme.onSurface,
                    )
                }
            }
            Spacer(Modifier.size(8.dp))
            MenuRow(Ic.file, stringResource(R.string.lyrics_pick_file)) {
                picker.launch(arrayOf("text/*", "application/octet-stream", "*/*"))
            }
            if (existing != null) MenuRow(Ic.delete, stringResource(R.string.lyrics_remove), tint = MaterialTheme.colorScheme.error) { confirmRemove = true }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp), horizontalArrangement = Arrangement.End) {
                TextButton(onDismiss, Modifier.heightIn(min = 48.dp)) { Text(stringResource(R.string.action_cancel)) }
                Spacer(Modifier.size(8.dp))
                TextButton(
                    {
                        scope.launch {
                            val ok = Nava.lyrics.save(target, text)
                            vm.toast(res.getString(if (ok) R.string.lyrics_saved else R.string.lyrics_import_failed))
                            if (ok) onDismiss()
                        }
                    },
                    Modifier.heightIn(min = 48.dp),
                    enabled = loaded && text.isNotBlank(),
                ) { Text(stringResource(R.string.action_save)) }
            }
        }
    }
    if (confirmRemove) ConfirmDialog(stringResource(R.string.lyrics_remove_confirm), stringResource(R.string.action_delete), { confirmRemove = false }) {
        scope.launch {
            Nava.lyrics.remove(target)
            vm.toast(res.getString(R.string.lyrics_removed))
            onDismiss()
        }
    }
}

// The first lines of what the editor holds, as the player would show them
// (time tags left out).
internal fun previewLines(text: String, max: Int = 8): List<String> =
    when (val l = com.avikobeat.app.lyrics.LrcParser.parse(text)) {
        is com.avikobeat.app.lyrics.Lyrics.Synced -> l.lines.filter { !it.isBreak && it.text.isNotBlank() }.map { it.text }
        is com.avikobeat.app.lyrics.Lyrics.Plain -> l.text.lines().filter { it.isNotBlank() }
        null -> emptyList()
    }.take(max)
