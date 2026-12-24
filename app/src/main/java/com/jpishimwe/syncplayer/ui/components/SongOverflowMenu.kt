package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

@Composable
fun SongMenuOverflow(
    actions: List<SongMenuAction>,
    onAction: (SongMenuAction) -> Unit,
) {
    var expanded by remember { mutableStateOf(false) }
    // Muted in every state. The accent belongs to the row title alone, so the menu no
    // longer takes an isPlaying flag to tint itself by.
    val iconTint = MaterialTheme.colorScheme.onSurfaceVariant

    Box {
        Icon(
            imageVector = Icons.Default.MoreVert,
            contentDescription = stringResource(R.string.menu_more_options),
            tint = iconTint,
            modifier =
                Modifier
                    // TouchTarget, not spacing: the Material minimum hit area (task 27c).
                    .size(TouchTarget)
                    // Ripple restored (task 29a/29b) -- this icon drew no pressed state of its own.
                    .clickable { expanded = true }
                    .padding(Spacing.md),
        )

        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            actions.forEach { action ->
                DropdownMenuItem(
                    text = {
                        Text(
                            text =
                                stringResource(
                                    when (action) {
                                        SongMenuAction.PlayNext -> R.string.menu_play_next
                                        SongMenuAction.AddToQueue ->
                                            R.string.menu_add_to_queue
                                        SongMenuAction.AddToPlaylist ->
                                            R.string.menu_add_to_playlist
                                        SongMenuAction.GoToAlbum -> R.string.menu_go_to_album
                                        SongMenuAction.GoToArtist ->
                                            R.string.menu_go_to_artist
                                        SongMenuAction.Details -> R.string.menu_details
                                        is SongMenuAction.Remove -> action.label
                                    },
                                ),
                        )
                    },
                    onClick = {
                        expanded = false
                        onAction(action)
                    },
                )
            }
        }
    }
}

/** The overflow for one [song]'s [menu]; draws nothing when the menu offers no actions. */
@Composable
fun SongMenuOverflow(
    song: Song,
    menu: SongMenu,
) {
    if (menu.actions.isEmpty()) return
    SongMenuOverflow(actions = menu.actions, onAction = { menu.dispatch(song, it) })
}

/**
 * The menu is collapsed in a static preview -- the [DropdownMenu] only mounts once [expanded], and
 * preview cannot drive that -- so this shows the trigger's resting state and touch target. The
 * item labels are exercised by `SongItemPreview`, which renders `SongItem` with a full action list.
 */
@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun SongMenuOverflowPreview() {
    SyncPlayerTheme(darkTheme = true) {
        SongMenuOverflow(
            actions =
                listOf(
                    SongMenuAction.PlayNext,
                    SongMenuAction.AddToQueue,
                    SongMenuAction.AddToPlaylist,
                    SongMenuAction.GoToAlbum,
                    SongMenuAction.GoToArtist,
                    SongMenuAction.Details,
                ),
            onAction = {},
        )
    }
}
