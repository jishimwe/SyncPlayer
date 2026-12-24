package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.ui.player.NowPlayingSkin
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.Spacing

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
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onShowDetails: (songId: Long) -> Unit = {},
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
                        onShowDetails = onShowDetails,
                        onRemove = { onRemove(item.id) },
                        removeLabel = R.string.menu_remove_from_queue,
                    )
                },
                // Last rows must clear the select bar pinned to the sheet's foot.
                bottomPadding = if (selecting) selectionBarHeight() else 0.dp,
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
