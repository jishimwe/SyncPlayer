package com.jpishimwe.syncplayer.ui.components

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Box
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.material.icons.filled.Star
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.selection.ReportSelecting
import com.jpishimwe.syncplayer.ui.selection.SelectionState

/**
 * The verbs select mode offers on a list of songs (list-row plan section 7). Every callback gets
 * the selection in the *list's* order, not the order rows were ticked in. [onRemove] is the
 * list's own removal -- playlist detail has one, the library lists do not.
 */
class SongBatchActions(
    val onPlay: (List<Song>) -> Unit = {},
    val onPlayNext: (List<Song>) -> Unit = {},
    val onAddToQueue: (List<Song>) -> Unit = {},
    val onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    val onRate: (songIds: List<Long>) -> Unit = {},
    val onRemove: ((List<Song>) -> Unit)? = null,
)

/**
 * The bottom bar for [actions]. [selected] is read when a verb is tapped, and every verb ends
 * select mode through [onDone]: the ticks have done their job.
 */
@Composable
fun SongSelectionBar(
    actions: SongBatchActions,
    selected: () -> List<Song>,
    onDone: () -> Unit,
    modifier: Modifier = Modifier,
) {
    fun then(action: (List<Song>) -> Unit): () -> Unit =
        {
            action(selected())
            onDone()
        }

    val removeAction = actions.onRemove
    SelectionActionBar(
        modifier = modifier,
        actions =
            buildList {
                add(
                    SelectionAction(
                        Icons.Default.PlayArrow,
                        stringResource(R.string.selection_action_play),
                        SelectionPriority.PLAY,
                        then(actions.onPlay),
                    ),
                )
                add(
                    SelectionAction(
                        Icons.AutoMirrored.Filled.PlaylistPlay,
                        stringResource(R.string.menu_play_next),
                        SelectionPriority.PLAY_NEXT,
                        then(actions.onPlayNext),
                    ),
                )
                add(
                    SelectionAction(
                        Icons.AutoMirrored.Filled.QueueMusic,
                        stringResource(R.string.menu_add_to_queue),
                        SelectionPriority.ADD_TO_QUEUE,
                        then(actions.onAddToQueue),
                    ),
                )
                add(
                    SelectionAction(
                        Icons.AutoMirrored.Filled.PlaylistAdd,
                        stringResource(R.string.menu_add_to_playlist),
                        SelectionPriority.ADD_TO_PLAYLIST,
                        then { songs -> actions.onAddToPlaylist(songs.map { it.id }) },
                    ),
                )
                add(
                    SelectionAction(
                        Icons.Default.Star,
                        stringResource(R.string.selection_action_rate),
                        SelectionPriority.RATE,
                        then { songs -> actions.onRate(songs.map { it.id }) },
                    ),
                )
                if (removeAction != null) {
                    add(
                        SelectionAction(
                            Icons.Default.RemoveCircleOutline,
                            stringResource(R.string.selection_action_remove),
                            SelectionPriority.REMOVE,
                            then(removeAction),
                        ),
                    )
                }
            },
    )
}

/**
 * Select mode for a detail screen: [content] with the [SelectionHeader] over its top and the
 * [SongSelectionBar] over its foot while [selection] is non-empty. Reports the mode up so the
 * mini player and the overlay step aside, and back leaves the mode before it leaves the screen.
 *
 * [songs] is the list the rows are drawn from, in display order -- what Select all ticks and what
 * the verbs receive.
 */
@Composable
fun SongSelectionScaffold(
    songs: List<Song>,
    selection: SelectionState<Long>,
    actions: SongBatchActions,
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit,
) {
    val selecting = selection.isActive
    ReportSelecting(selecting, onExit = selection::clear)
    BackHandler(enabled = selecting) { selection.clear() }

    Box(modifier) {
        content()
        if (selecting) {
            SelectionHeader(
                count = selection.count,
                onClose = selection::clear,
                onSelectAll = { selection.selectAll(songs.map { it.id }) },
                modifier = Modifier.align(Alignment.TopStart),
            )
            SongSelectionBar(
                actions = actions,
                selected = { songs.filter { selection.isSelected(it.id) } },
                onDone = selection::clear,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }
    }
}
