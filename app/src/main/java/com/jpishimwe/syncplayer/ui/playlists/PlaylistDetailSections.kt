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
import androidx.compose.foundation.layout.offset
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
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongItemVariant
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.shared.ActionBlock
import com.jpishimwe.syncplayer.ui.shared.BlockHeightArrival
import com.jpishimwe.syncplayer.ui.shared.BlockHeightPinned
import com.jpishimwe.syncplayer.ui.shared.BlockTopAboveSeam
import com.jpishimwe.syncplayer.ui.shared.BlockWidth
import com.jpishimwe.syncplayer.ui.shared.CornerBlock
import com.jpishimwe.syncplayer.ui.shared.DetailSeamState
import com.jpishimwe.syncplayer.ui.shared.EmptyNameGround
import com.jpishimwe.syncplayer.ui.shared.GROUND_SURVIVING_BAND_FRACTION
import com.jpishimwe.syncplayer.ui.shared.HardBlock
import com.jpishimwe.syncplayer.ui.shared.seamHeight
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.ReorderableLazyListState
import kotlin.math.roundToInt

// Sub-composables for PlaylistDetailScreen.kt (issue #37 split): the ground, the song list, the
// corner blocks, the straddling shuffle/play pair, the empty-playlist panel, and the M3u export
// dialog.

/**
 * A playlist has no cover in the data, so the ground is invented: a mosaic of the covers of the
 * songs in it when there are four or more distinct ones ([PlaylistCollageGround]), and the
 * playlist name as texture ([EmptyNameGround]) when there are not.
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
    val showCollage = remember(playlistSongs) { hasEnoughCoversForCollage(playlistSongs) }
    if (showCollage) {
        PlaylistCollageGround(
            playlistId = playlistId,
            songs = playlistSongs,
            height = height,
            collapseFraction = collapseFraction,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
            collageAtRest = isAtRest,
        )
    } else {
        // Fewer than four distinct covers: `Playlist` has no art field at all, so the ground
        // is the playlist name as texture, inside the surviving band. See `EmptyNameGround`.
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
    currentSongId: Long?,
    lazyListState: LazyListState,
    reorderableLazyListState: ReorderableLazyListState,
    onSongClick: (index: Int) -> Unit,
    modifier: Modifier = Modifier,
) {
    LazyColumn(
        state = lazyListState,
        modifier = modifier,
        // currentSongId is null exactly when playerUiState.currentSong is (PlaylistDetailScreen),
        // the same condition NavGraph.kt gates the mini player's presence on.
        contentPadding =
            PaddingValues(
                bottom = rememberMiniPlayerInset(isPlayerVisible = currentSongId != null),
            ),
    ) {
        itemsIndexed(
            items = playlistSongs,
            key = { _, item -> item.id },
        ) { index, item ->
            ReorderableItem(reorderableLazyListState, key = item.id) { isDragging ->
                Box(
                    modifier =
                        Modifier
                            .fillMaxWidth()
                            .background(MaterialTheme.colorScheme.background),
                ) {
                    SongItem(
                        song = item,
                        onClick = { onSongClick(index) },
                        isPlaying = item.id == currentSongId,
                        isDragging = isDragging,
                        variant = SongItemVariant.Reorderable(this@ReorderableItem),
                    )
                }
            }
        }
    }
}

/**
 * Hard-edged corner blocks, Metro-style, anchored to the screen edge. Back sits alone at
 * TopStart; add-songs and the overflow ride flush together at TopEnd -- this screen carries one
 * action more than Album/Artist detail. Duplicated verbatim from those screens rather than
 * shared, same as the original inline block was.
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

/** The straddling shuffle + play pair, positioned relative to the travelling seam. */
@Composable
internal fun PlaylistDetailActionBlocks(
    playlistName: String,
    accent: Color,
    onAccentColor: Color,
    seam: DetailSeamState,
    onShuffleClick: () -> Unit,
    onPlayAllClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current
    val blockTopPx = with(density) { BlockTopAboveSeam.toPx() }
    val arrivalHeightPx = with(density) { BlockHeightArrival.toPx() }
    val pinnedHeightPx = with(density) { BlockHeightPinned.toPx() }
    Row(
        modifier =
            modifier
                .offset { IntOffset(0, (seam.seamPx - blockTopPx).roundToInt()) }
                .seamHeight {
                    arrivalHeightPx +
                        (pinnedHeightPx - arrivalHeightPx) * seam.collapseFraction
                },
    ) {
        ActionBlock(
            onClick = onShuffleClick,
            icon = Icons.Default.Shuffle,
            contentDescription = stringResource(R.string.cd_library_shuffle),
            container = MaterialTheme.colorScheme.surfaceContainerHigh,
            tint = MaterialTheme.colorScheme.onSurface,
        )
        ActionBlock(
            onClick = onPlayAllClick,
            icon = Icons.Default.PlayArrow,
            contentDescription = stringResource(R.string.cd_play_playlist, playlistName),
            container = accent,
            tint = onAccentColor,
        )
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
