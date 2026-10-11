package com.jpishimwe.syncplayer.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.ui.player.NowPlayingSkin
import com.jpishimwe.syncplayer.ui.player.QueueRemovalSignal
import com.jpishimwe.syncplayer.ui.player.rememberCoverSwatch
import com.jpishimwe.syncplayer.ui.player.rememberNowPlayingSkin
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.selection.rememberSelectionState
import com.jpishimwe.syncplayer.ui.theme.MetaLabelLarge
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/**
 * Direction B -- "opaque sectioned sheet".
 *
 * The queue keeps its [ModalBottomSheet] container and is rebuilt inside it as an opaque,
 * hard-edged panel whose colour is sampled from the current cover -- the same [NowPlayingSkin] Now
 * Playing 2A and the mini-player DF1 paint from. It carries three bands: a collapsed HISTORY
 * count, the pinned now-playing row with a swatch seek-rule under it, and the reorderable UP NEXT
 * list, under a header stating the up-next count and the time remaining.
 *
 * `syncQueueState()` already puts every controller media item in [queue], so the partition is pure
 * UI: `queue[0 until currentIndex]` is history, `queue[currentIndex]` plays, the rest is up next.
 * The up-next list's lazy indices are local, so reorder and click indices are offset by
 * `currentIndex + 1` back to absolute queue positions before they leave this file.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun QueueSheet(
    queue: List<QueueItem>,
    currentIndex: Int,
    currentPosition: Long,
    duration: Long,
    albumArtUri: String?,
    onDismiss: () -> Unit,
    onSongClick: (index: Int) -> Unit,
    onRemove: (String) -> Unit,
    onReorder: (String, Int) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier,
    removalSignal: QueueRemovalSignal? = null,
    onUndoRemoval: () -> Unit = {},
    onRemovalSignalConsumed: () -> Unit = {},
    // Select mode (plan section 8). Play next here *moves* the selection up as a block; Remove
    // drops it, with no per-item Undo.
    onMoveNext: (Set<String>) -> Unit = {},
    onRemoveItems: (Set<String>) -> Unit = {},
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
) {
    val skin = rememberNowPlayingSkin(rememberCoverSwatch(albumArtUri))
    // Keyed on the queue-item id, not the song id: the queue can hold one song twice.
    val selection = rememberSelectionState<String>()
    LaunchedEffect(queue) { selection.retainOnly(queue.map { it.id }) }
    BackHandler(enabled = selection.isActive) { selection.clear() }

    // The Undo snackbar has to render *inside* the modal sheet's own window -- a host hoisted in
    // NavGraph sits behind the sheet scrim and is never seen while the queue is open.
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current
    LaunchedEffect(removalSignal) {
        val signal = removalSignal ?: return@LaunchedEffect
        val result =
            snackbarHostState.showSnackbar(
                message = context.getString(R.string.removed_snackbar, signal.title),
                actionLabel = context.getString(R.string.snackbar_undo),
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) onUndoRemoval()
        onRemovalSignalConsumed()
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = skin.panel,
        shape = RectangleShape,
        dragHandle = { QueueGrabber(skin) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Box {
            QueueSheetContent(
                queue = queue,
                currentIndex = currentIndex,
                progressFraction = progressFraction(currentPosition, duration),
                skin = skin,
                onDismiss = onDismiss,
                onSongClick = onSongClick,
                onRemove = onRemove,
                onReorder = onReorder,
                onClearQueue = onClearQueue,
                selection = selection,
                onMoveNext = onMoveNext,
                onRemoveItems = onRemoveItems,
                onAddToPlaylist = onAddToPlaylist,
            )
            if (selection.isActive) {
                QueueSelectionBar(
                    queue = queue,
                    selection = selection,
                    skin = skin,
                    onMoveNext = onMoveNext,
                    onRemoveItems = onRemoveItems,
                    onAddToPlaylist = onAddToPlaylist,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            // The Undo snackbar draws above the select bar, not behind it.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (selection.isActive) SelectionBarHeight else 0.dp),
            )
        }
    }
}

/** A hard 32x3dp block, not the Material pill -- square is the default. */
@Composable
private fun QueueGrabber(skin: NowPlayingSkin) {
    Box(
        modifier = Modifier.fillMaxWidth().padding(vertical = Spacing.sm),
        contentAlignment = Alignment.Center,
    ) {
        Box(modifier = Modifier.size(width = 32.dp, height = 3.dp).background(skin.muted))
    }
}

@Composable
fun QueueSheetContent(
    queue: List<QueueItem>,
    currentIndex: Int,
    progressFraction: Float,
    skin: NowPlayingSkin,
    onDismiss: () -> Unit,
    onSongClick: (index: Int) -> Unit,
    onRemove: (String) -> Unit,
    onReorder: (String, Int) -> Unit,
    onClearQueue: () -> Unit,
    modifier: Modifier = Modifier,
    selection: SelectionState<String>? = null,
    onMoveNext: (Set<String>) -> Unit = {},
    onRemoveItems: (Set<String>) -> Unit = {},
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
) {
    val selecting = selection?.isActive == true
    val hasCurrent = currentIndex in queue.indices
    val firstUpNext = if (currentIndex >= 0) currentIndex + 1 else 0

    // `take`/`drop` each allocate a new List, and this function recomposes at [progressFraction]'s
    // ~500ms cadence even though the partition itself only ever depends on `queue` and
    // `currentIndex` -- so without remembering it, every tick re-sliced a queue that can run into
    // the hundreds of items for no reason (#63). Keying on both means a real queue change (a skip,
    // a reorder, a removal) still repartitions immediately.
    val (history, current, upNext) =
        remember(queue, currentIndex) {
            val history =
                if (currentIndex > 0) {
                    queue.take(currentIndex.coerceAtMost(queue.size))
                } else {
                    emptyList()
                }
            val current = if (hasCurrent) queue[currentIndex] else null
            val upNext = if (firstUpNext <= queue.size) queue.drop(firstUpNext) else emptyList()
            Triple(history, current, upNext)
        }

    var historyExpanded by rememberSaveable { mutableStateOf(false) }
    var showClearConfirm by rememberSaveable { mutableStateOf(false) }

    Column(modifier = modifier.fillMaxSize().background(skin.panel)) {
        if (selecting) {
            // Select mode replaces the sheet's own chrome (plan section 7). Select all ticks every
            // queue item -- the folded history, the current track and up next -- so "N selected"
            // can exceed the visible ticks.
            SelectionHeader(
                count = selection.count,
                onClose = selection::clear,
                onSelectAll = { selection.selectAll(queue.map { it.id }) },
                colors = SelectionColors(skin.panel, skin.title, skin.muted),
                insetStatusBar = false,
            )
        } else {
            QueueHeader(
                upNext = upNext,
                skin = skin,
                onClearQueue =
                    if (upNext.isEmpty()) {
                        null
                    } else {
                        { showClearConfirm = true }
                    },
                onDismiss = onDismiss,
            )
        }

        if (history.isNotEmpty()) {
            QueueHistorySection(
                history = history,
                expanded = historyExpanded,
                skin = skin,
                onToggle = { historyExpanded = !historyExpanded },
                onSongClick = onSongClick,
                selection = selection,
            )
        }

        if (current != null) {
            SongItem(
                song = current.song,
                onClick = {
                    if (selecting) {
                        selection.toggle(
                            current.id,
                        )
                    } else {
                        onSongClick(currentIndex)
                    }
                },
                isPlaying = true,
                variant = SongItemVariant.Default,
                playingTitleUsesAccent = false,
                selectMode = selecting,
                checked = selection?.isSelected(current.id) == true,
                onLongClick = selection?.let { { it.select(current.id) } },
                modifier = Modifier.background(skin.cell),
            )
            NowPlayingSeekRule(fraction = progressFraction, skin = skin)
        }

        if (upNext.isEmpty()) {
            NothingQueued(
                skin = skin,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .weight(1f)
                        .padding(Spacing.lg),
            )
        } else {
            Text(
                text = stringResource(R.string.queue_up_next_label),
                style = MetaLabelSmall,
                color = skin.muted,
                modifier =
                    Modifier.padding(
                        start = Spacing.lg,
                        top = Spacing.md,
                        bottom = Spacing.sm,
                    ),
            )
            QueueUpNextList(
                upNext = upNext,
                firstUpNext = firstUpNext,
                onSongClick = onSongClick,
                onRemove = onRemove,
                onReorder = onReorder,
                modifier = Modifier.weight(1f),
                selection = selection,
                menuFor = { item ->
                    SongMenu(
                        // Move this one up to follow the current track, not a second copy.
                        onPlayNext = { onMoveNext(setOf(item.id)) },
                        onAddToPlaylist = onAddToPlaylist,
                        onRemove = { onRemove(item.id) },
                        removeLabel = R.string.menu_remove_from_queue,
                    )
                },
                // Last rows must clear the select bar pinned to the sheet's foot.
                bottomPadding = if (selecting) SelectionBarHeight else 0.dp,
            )
        }
    }

    if (showClearConfirm) {
        ClearQueueConfirmDialog(
            onConfirm = {
                showClearConfirm = false
                onClearQueue()
            },
            onDismiss = { showClearConfirm = false },
        )
    }
}

/**
 * Clear-queue is the one destructive queue action that is not per-item, so it keeps a confirm
 * dialog on top of the Undo pattern the swipe-removal gets. Modelled on the sign-out dialog in
 * Settings (same title / message / button string shape).
 */
@Composable
private fun ClearQueueConfirmDialog(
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
private fun QueueHeader(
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

@Preview(showBackground = true, backgroundColor = 0xFF1C1B1B)
@Composable
private fun QueueSheetEmptyPreview() {
    SyncPlayerTheme(darkTheme = true) {
        QueueSheetContent(
            queue = emptyList(),
            currentIndex = -1,
            progressFraction = 0f,
            skin = rememberNowPlayingSkin(null),
            onDismiss = {},
            onSongClick = {},
            onRemove = {},
            onReorder = { _, _ -> },
            onClearQueue = {},
        )
    }
}
