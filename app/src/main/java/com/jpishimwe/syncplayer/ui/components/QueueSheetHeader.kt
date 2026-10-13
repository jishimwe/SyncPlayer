package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.ui.player.NowPlayingSkin
import com.jpishimwe.syncplayer.ui.theme.MetaLabelLarge
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.Spacing

/**
 * Clear-queue is the one destructive queue action that is not per-item, so it keeps a confirm
 * dialog on top of the Undo pattern the swipe-removal gets. Modelled on the sign-out dialog in
 * Settings (same title / message / button string shape).
 */
@Composable
internal fun ClearQueueConfirmDialog(
    onConfirm: () -> Unit,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.queue_clear_confirm_title)) },
        text = { Text(stringResource(R.string.queue_clear_confirm_message)) },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(stringResource(R.string.queue_clear_confirm_button))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.cancel))
            }
        },
    )
}

@Composable
internal fun QueueHeader(
    upNext: List<QueueItem>,
    skin: NowPlayingSkin,
    onClearQueue: (() -> Unit)?,
    onDismiss: () -> Unit,
) {
    val summary = queueHeaderSummary(upNext)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .padding(start = Spacing.lg, end = Spacing.sm, top = Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = stringResource(R.string.queue_heading),
                style = MetaLabelLarge,
                color = skin.title,
            )
            Spacer(Modifier.height(3.dp))
            Text(text = summary, style = MetaLabelSmall, color = skin.muted)
        }
        if (onClearQueue != null) {
            Text(
                text = stringResource(R.string.queue_clear),
                style = MetaLabelSmall,
                color = skin.dim,
                modifier =
                    Modifier
                        // Announce as a button and clear the 48dp minimum -- a bare clickable
                        // Text read as text and measured ~32dp (A11Y, #62).
                        .minimumInteractiveComponentSize()
                        .clickable(role = Role.Button, onClick = onClearQueue)
                        .padding(horizontal = Spacing.md, vertical = Spacing.sm),
            )
        }
        IconButton(onClick = onDismiss) {
            Icon(
                Icons.Default.KeyboardArrowDown,
                contentDescription = stringResource(R.string.cd_collapse_queue),
                tint = skin.muted,
            )
        }
    }
}

/**
 * "12 UP NEXT - 33 MIN", or just "12 UP NEXT" when the slice's total rounds to zero minutes --
 * which is what a queue of tracks with no duration metadata does, and "- ~0 MIN" is only noise
 * there. "NOTHING UP NEXT" when the slice is empty.
 */
@Composable
private fun queueHeaderSummary(upNext: List<QueueItem>): String {
    if (upNext.isEmpty()) return stringResource(R.string.queue_up_next_none)

    val count = pluralStringResource(R.plurals.queue_up_next_count, upNext.size, upNext.size)
    val minutes = queueMinutes(upNextTotalMillis(upNext))
    if (minutes <= 0) return count

    val time =
        if (upNextHasUnknownDuration(upNext)) {
            stringResource(R.string.queue_minutes_approx, minutes)
        } else {
            stringResource(R.string.queue_minutes, minutes)
        }
    return stringResource(R.string.queue_up_next_summary, count, time)
}
