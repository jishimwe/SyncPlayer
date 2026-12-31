package com.jpishimwe.syncplayer.ui.playlists

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongItemVariant
import com.jpishimwe.syncplayer.ui.components.SongMenu
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.selection.SelectionState
import com.jpishimwe.syncplayer.ui.shared.BlockWidth
import com.jpishimwe.syncplayer.ui.shared.CornerBlock
import com.jpishimwe.syncplayer.ui.shared.DetailGround
import com.jpishimwe.syncplayer.ui.shared.EmptyNameGround
import com.jpishimwe.syncplayer.ui.shared.GROUND_SURVIVING_BAND_FRACTION
import com.jpishimwe.syncplayer.ui.shared.HardBlock
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState

// Sub-composables for PlaylistDetailScreen.kt (issue #37 split): the ground, the song list, the
// corner blocks, the straddling shuffle/play pair, the empty-playlist panel, and the M3u export
// dialog.

/**
 * A playlist has no cover in the data, so the ground is invented: a mosaic of the covers of the
 * songs in it ([PlaylistCollageGround]), a lone cover filling it like an album page
 * ([DetailGround]), or the playlist name as texture ([EmptyNameGround]) when there are no covers.
 * Below four covers, one that fails to load is dropped and the rest fill the space.
 */
@Composable
internal fun PlaylistDetailGround(
    playlistId: Long,
    playlistName: String,
    playlistSongs: List<Song>,
    height: Dp,
    collapseFraction: () -> Float,
    isAtRest: () -> Boolean,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val ranked = remember(playlistSongs) { rankCoversForCollage(playlistSongs) }
    // Only ever grows for one cover list, so the layout can step down but never flip back and
    // forth; a changed list starts empty and tries every cover again.
    var failedCovers by remember(ranked) { mutableStateOf(emptySet<String>()) }
    val covers = usableCovers(ranked, failedCovers)
    if (covers.size == 1) {
        // Not a one-cell mosaic: if this last cover fails too, DetailGround already falls back to
        // the name.
        DetailGround(
            artUri = covers.single(),
            contentDescription = null,
            name = playlistName,
            height = height,
            sharedElementKey = "playlist_collage_$playlistId",
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )
    } else if (covers.isNotEmpty()) {
        PlaylistCollageGround(
            playlistId = playlistId,
            covers = covers,
            onCoverFailed = { failedCovers = failedCovers + it },
            height = height,
            collapseFraction = collapseFraction,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            collageAtRest = isAtRest,
        )
    } else {
        // No usable cover, and `Playlist` has no art field of its own, so the ground is the
        // playlist name as texture, inside the surviving band. See `EmptyNameGround`.
        EmptyNameGround(
            name = playlistName,
            modifier = Modifier.fillMaxWidth().height(height),
            survivingBandFraction = GROUND_SURVIVING_BAND_FRACTION,
        )
    }
}

/** The reorderable song list, with each row's drag handle wired to [reorderableLazyListState]. */
@Composable
internal fun PlaylistDetailSongList(
    playlistSongs: List<Song>,
    occurrenceIds: List<String>,
    currentSongId: Long?,
    lazyListState: LazyListState,
    reorderableLazyListState: ReorderableLazyListState,
    onSongClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
    menu: SongMenu? = null,
    selection: SelectionState<Long>? = null,
) {
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        // currentSongId is null exactly when playerUiState.currentSong is (PlaylistDetailScreen),
        // the same condition NavGraph.kt gates the mini player's presence on.
        contentPadding =
            PaddingValues(
                bottom =
                    rememberMiniPlayerInset(
                        isPlayerVisible = currentSongId != null,
                        isSelecting = selection?.isActive == true,
                    ),
            ),
    ) {
        itemsIndexed(
            items = playlistSongs,
            key = { index, item -> occurrenceIds.getOrNull(index) ?: "${item.id}:$index" },
        ) { index, item ->
            val key = occurrenceIds.getOrNull(index) ?: "${item.id}:$index"
            ReorderableItem(reorderableLazyListState, key = key) { isDragging ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background),
                ) {
                    val selecting = selection?.isActive == true
                    SongItem(
                        song = item,
                        onClick = {
                            if (selecting) {
                                selection.toggle(item.id)
                            } else {
                                onSongClick(index)
                            }
                        },
                        isPlaying = item.id == currentSongId,
                        isDragging = isDragging,
                        variant = SongItemVariant.Reorderable(this@ReorderableItem),
                        menu = menu,
                        selectMode = selecting,
                        checked = selection?.isSelected(item.id) == true,
                        onLongClick = selection?.let { { it.select(item.id) } },
                    )
                }
            }
        }
    }
}

/**
 * Hard-edged corner blocks, Metro-style, anchored to the screen edge. Back sits alone at
 * TopStart; add-songs and the overflow ride flush together at TopEnd -- this screen carries one
 * action more than Album/Artist detail, which is why it keeps its own row instead of taking the
 * shared `DetailCornerBlocks` (DetailBlocks.kt) that Album and Artist detail now share.
 */
@Composable
internal fun PlaylistDetailCornerBlocks(
    playlistName: String,
    onNavigateBack: () -> Unit,
    onAddSongsClick: () -> Unit,
    onExportPlaylist: (() -> Unit)?,
    overflowExpanded: Boolean,
    onOverflowExpandedChange: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(modifier = modifier.fillMaxWidth().statusBarsPadding()) {
        CornerBlock(
            onClick = onNavigateBack,
            icon = Icons.AutoMirrored.Filled.ArrowBack,
            contentDescription = stringResource(R.string.cd_back),
        )
        Box(Modifier.weight(1f))
        CornerBlock(
            onClick = onAddSongsClick,
            icon = Icons.Default.Add,
            contentDescription = stringResource(R.string.cd_add_songs, playlistName),
        )
        if (onExportPlaylist != null) {
            Box {
                CornerBlock(
                    onClick = { onOverflowExpandedChange(true) },
                    icon = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.cd_m3u_overflow),
                )
                DropdownMenu(
                    expanded = overflowExpanded,
                    onDismissRequest = { onOverflowExpandedChange(false) },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.m3u_export)) },
                        onClick = {
                            onOverflowExpandedChange(false)
                            onExportPlaylist()
                        },
                    )
                }
            }
        }
    }
}

/**
 * The empty playlist -- a known defect independent of any restyle: today an empty playlist detail
 * renders nothing at all under the header. One line of prose and one action, sitting in the panel
 * where the list would be. The action is a filled accent [HardBlock], not the artboard's bordered
 * button (borders are out under the standing decision, and this one is only outlining a control),
 * consistent with the straddle pair and the rest of the Metro vocabulary. The shuffle/play pair is
 * simply absent when there is nothing to play -- matching Album and Artist detail.
 *
 * The [rememberMiniPlayerInset] bottom inset matters here: this panel fills the whole region below
 * the seam header, which runs under the floating mini player, so centring without it drops the
 * action behind the mini player -- exactly what it did the first time round. [isPlayerVisible] is
 * the caller's `currentSongId != null` -- a song can still be playing while this playlist itself
 * is empty, so the inset is not simply skipped along with the list.
 */
@Composable
internal fun ColumnScope.PlaylistEmptyPanel(
    onAddSongs: () -> Unit,
    isPlayerVisible: Boolean,
) {
    Column(
        modifier =
            Modifier
                .weight(1f)
                .fillMaxWidth()
                .padding(horizontal = Spacing.lg)
                .padding(bottom = rememberMiniPlayerInset(isPlayerVisible)),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = stringResource(R.string.playlist_empty_message),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Spacer(Modifier.height(Spacing.lg))
        HardBlock(
            onClick = onAddSongs,
            icon = Icons.Default.Add,
            contentDescription = stringResource(R.string.playlist_empty_add_songs),
            container = LocalExtendedColorScheme.current.accentColor.color,
            tint = LocalExtendedColorScheme.current.accentColor.onColor,
            modifier = Modifier.size(BlockWidth),
        )
    }
}

@Composable
internal fun M3uExportResultDialog(
    songCount: Int,
    onDismiss: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.m3u_export_result_title)) },
        text = {
            Column {
                Text(stringResource(R.string.m3u_export_result_message, songCount))
                Spacer(Modifier.height(8.dp))
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.m3u_ok))
            }
        },
    )
}
