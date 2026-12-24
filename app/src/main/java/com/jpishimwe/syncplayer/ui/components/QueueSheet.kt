package com.jpishimwe.syncplayer.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.ui.player.QueueRemovalSignal
import com.jpishimwe.syncplayer.ui.player.rememberCoverSwatch
import com.jpishimwe.syncplayer.ui.player.rememberNowPlayingSkin
import com.jpishimwe.syncplayer.ui.rating.RatedSnackbarEffect
import com.jpishimwe.syncplayer.ui.selection.rememberSelectionState
import com.jpishimwe.syncplayer.ui.songdetails.QueueSongActions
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
    // Select mode (plan section 8). Play next here *moves* the selection up as a block; Remove
    // drops it, with no per-item Undo. No defaults on these three: the sheet always draws their
    // buttons, so a caller that forgot one would ship a button that does nothing (#232).
    onMoveNext: (Set<String>) -> Unit,
    onRemoveItems: (Set<String>) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    removalSignal: QueueRemovalSignal? = null,
    onUndoRemoval: () -> Unit = {},
    onRemovalSignalConsumed: () -> Unit = {},
    // Details and rating, by song id: neither touches the queue or what is playing (#215).
    songActions: QueueSongActions = QueueSongActions(),
) {
    val skin = rememberNowPlayingSkin(rememberCoverSwatch(albumArtUri))
    // Keyed on the queue-item id, not the song id: the queue can hold one song twice.
    val selection = rememberSelectionState<String>()
    LaunchedEffect(queue) { selection.retainOnly(queue.map { it.id }) }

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
    RatedSnackbarEffect(
        signal = songActions.ratedSignal,
        hostState = snackbarHostState,
        onUndo = songActions.onUndoRating,
        onMessageGone = songActions.onRatedMessageGone,
    )
    val onOpenChanged by rememberUpdatedState(songActions.onOpenChanged)
    DisposableEffect(Unit) {
        onOpenChanged(true)
        onDispose { onOpenChanged(false) }
    }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        containerColor = skin.panel,
        shape = RectangleShape,
        dragHandle = { SheetGrabber(skin.muted) },
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        // Inside the content lambda on purpose: the sheet is its own dialog window with its own
        // back dispatcher, and a BackHandler outside it registers on the Activity's instead.
        BackHandler(enabled = selection.isActive) { selection.clear() }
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
                onAddToPlaylist = onAddToPlaylist,
                onShowDetails = songActions.onShowDetails,
            )
            if (selection.isActive) {
                QueueSelectionBar(
                    queue = queue,
                    selection = selection,
                    skin = skin,
                    onMoveNext = onMoveNext,
                    onRemoveItems = onRemoveItems,
                    onAddToPlaylist = onAddToPlaylist,
                    onRate = songActions.onRate,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            // The Undo snackbar draws above the select bar, not behind it.
            SnackbarHost(
                hostState = snackbarHostState,
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(bottom = if (selection.isActive) selectionBarHeight() else 0.dp),
            )
        }
    }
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
