package com.jpishimwe.syncplayer.ui.playlists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PlaylistAddCheckCircle
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.ListItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Text
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.AppShapes
import com.jpishimwe.syncplayer.ui.theme.Spacing

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SongPickerSheet(
    allSongs: List<Song>,
    selectedSongs: List<Song>,
    onDismiss: () -> Unit,
    onAddSongs: (songsIdsToAdd: List<Long>) -> Unit,
    onRemoveSongs: (songsIdsToRemove: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
) {
    val lazyListState = rememberLazyListState()
    // rememberSaveable so an in-progress selection survives rotation / process death while the
    // sheet is open. Stored as a List<Long> (a Bundle-serialisable ArrayList) so the default
    // saver can persist it.
    var songsToAdd by rememberSaveable { mutableStateOf(selectedSongs.map { it.id }) }
    val selectedSongIds = selectedSongs.map { it.id }.toSet()

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        modifier = modifier,
        // Half-height would leave Confirm below the screen edge, and dismissing from there
        // drops every tick (#171).
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
    ) {
        Column {
            LazyColumn(state = lazyListState, modifier = Modifier.weight(1f)) {
                itemsIndexed(
                    items = allSongs,
                    key = { _, item -> item.id },
                ) { _, item ->
                    SongSelectorItem(
                        song = item,
                        isSelected = songsToAdd.contains(item.id),
                        onSelected = { isChecked ->
                            songsToAdd =
                                if (isChecked) songsToAdd + (item.id) else songsToAdd - (item.id)
                        },
                    )
                }
            }

            Button(
                onClick = {
                    onAddSongs(
                        (songsToAdd - selectedSongIds).toSet().toList(),
                    )
                    onRemoveSongs(
                        (selectedSongIds - songsToAdd.toSet()).toSet().toList(),
                    )
                    onDismiss()
                },
                modifier = Modifier.fillMaxWidth().padding(Spacing.lg),
            ) {
                Icon(
                    Icons.Default.PlaylistAddCheckCircle,
                    contentDescription = stringResource(R.string.cd_add_songs_picker),
                )
                Spacer(Modifier.width(Spacing.sm))
                Text(stringResource(R.string.button_confirm))
            }
        }
    }
}

@Composable
fun SongSelectorItem(
    song: Song,
    isSelected: Boolean,
    onSelected: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    ListItem(
        modifier = modifier,
        leadingContent = {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                // One toggleable node on the Row -- the Checkbox is decorative
                // (onCheckedChange = null), so the row is a single Role.Checkbox target
                // rather than two overlapping ones (A11Y, #62).
                modifier =
                    Modifier.toggleable(
                        value = isSelected,
                        role = Role.Checkbox,
                        onValueChange = onSelected,
                    ),
            ) {
                Checkbox(
                    checked = isSelected,
                    onCheckedChange = null,
                )
                Spacer(Modifier.width(Spacing.sm))
                AsyncImage(
                    model = song.albumArtUri,
                    contentDescription = null,
                    // 40.dp: off-scale one-off (album-art thumbnail), no matching Spacing token.
                    modifier = Modifier.size(40.dp).clip(AppShapes.subtle),
                )
            }
        },
        headlineContent = {
            Text(
                text = song.title,
                style = MaterialTheme.typography.bodyMedium,
            )
        },
        supportingContent = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text =
                        "${song.artist}${stringResource(R.string.song_separator)}${song.album}",
                    style = MaterialTheme.typography.bodySmall,
                )
            }
        },
    )
}
