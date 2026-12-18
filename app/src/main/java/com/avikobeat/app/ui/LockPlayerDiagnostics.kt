package com.avikobeat.app.ui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import com.avikobeat.app.R
import com.avikobeat.app.playback.LockPlayerIssue

// Under the lock player setting: why the phone may keep the player away, one
// plain row per reason, each opening the system screen that fixes it. Rows
// are at least 48 dp tall and the text wraps, never cut.
@Composable
fun LockPlayerDiagnostics(issues: List<LockPlayerIssue>, onOpen: (LockPlayerIssue) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        issues.forEach { issue ->
            val title = stringResource(titleOf(issue))
            Row(
                Modifier.fillMaxWidth().heightIn(min = 48.dp)
                    .clickable(onClickLabel = stringResource(R.string.lock_issue_open), role = Role.Button) { onOpen(issue) }
                    .testTag("lock-issue-" + issue.name)
                    .padding(horizontal = 14.dp, vertical = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                NIcon(Ic.info, null, tint = MaterialTheme.colorScheme.error, size = 20.dp)
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.bodyMedium)
                    Text(stringResource(R.string.lock_issue_open), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
}

// The last screen-on to lock-player time, so the owner can read it out and
// report it: "120 ms, it was already open" / "did not show". Read only.
@Composable
fun LockTimingRow(r: com.avikobeat.app.playback.LockTiming.Reading) {
    val value = when (r.path) {
        com.avikobeat.app.playback.LockTiming.Path.MISSED -> stringResource(R.string.lock_timing_missed)
        com.avikobeat.app.playback.LockTiming.Path.RESIDENT -> stringResource(R.string.lock_timing_resident, num(r.ms.toInt()))
        com.avikobeat.app.playback.LockTiming.Path.LAUNCHED -> stringResource(R.string.lock_timing_launched, num(r.ms.toInt()))
    }
    Column(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).testTag("lock-timing")
            .androidxSemanticsMerge()
            .padding(horizontal = 14.dp, vertical = 8.dp),
    ) {
        Text(stringResource(R.string.lock_timing_title), style = MaterialTheme.typography.bodyMedium)
        Text(value, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

private fun Modifier.androidxSemanticsMerge(): Modifier = semantics(mergeDescendants = true) {}

fun titleOf(issue: LockPlayerIssue): Int = when (issue) {
    LockPlayerIssue.NOTIFICATIONS_OFF -> R.string.lock_issue_notifications
    LockPlayerIssue.FULL_SCREEN_OFF -> R.string.lock_issue_full_screen
    LockPlayerIssue.CHANNEL_OFF -> R.string.lock_issue_channel
    LockPlayerIssue.LOCK_SCREEN_NOTIFICATIONS_HIDDEN -> R.string.lock_issue_lock_screen
}
