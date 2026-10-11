package com.jpishimwe.syncplayer.ui.components

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.automirrored.filled.PlaylistPlay
import androidx.compose.material.icons.filled.RemoveCircleOutline
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.ui.player.NowPlayingSkin
import com.jpishimwe.syncplayer.ui.selection.SelectionState

/**
 * The queue's select-mode bar, pinned to the sheet's foot (list-row plan section 8). Three verbs,
 * not the library's four: Play and Add to queue mean nothing on songs already queued.
 *
 * Play next moves the selection after the current track as a block; Remove drops it, and when the
 * selection holds the current track playback simply moves on -- the controller's own behaviour.
 * Add to playlist takes the songs behind the ticked items, once each: two queue copies of one
 * song are two ticks but one song.
 */
@Composable
fun QueueSelectionBar(
    queue: List<QueueItem>,
    selection: SelectionState<String>,
    skin: NowPlayingSkin,
    onMoveNext: (Set<String>) -> Unit,
    onRemoveItems: (Set<String>) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    fun then(action: (Set<String>) -> Unit): () -> Unit =
        {
            action(selection.selected)
            selection.clear()
        }

    SelectionActionBar(
        modifier = modifier,
        colors = SelectionColors(skin.cell, skin.title, skin.muted),
        containerColor = skin.cell,
        insetNavigationBar = false,
        actions =
            listOf(
                SelectionAction(
                    Icons.AutoMirrored.Filled.PlaylistPlay,
                    stringResource(R.string.menu_play_next),
                    then(onMoveNext),
                ),
                SelectionAction(
                    Icons.AutoMirrored.Filled.PlaylistAdd,
                    stringResource(R.string.menu_add_to_playlist),
                    then { ids ->
                        onAddToPlaylist(
                            queue.filter { it.id in ids }.map { it.song.id }.distinct(),
                        )
                    },
                ),
                SelectionAction(
                    Icons.Default.RemoveCircleOutline,
                    stringResource(R.string.selection_action_remove),
                    then(onRemoveItems),
                ),
            ),
    )
}
