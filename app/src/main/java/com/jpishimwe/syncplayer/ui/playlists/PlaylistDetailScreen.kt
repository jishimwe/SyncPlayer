package com.jpishimwe.syncplayer.ui.playlists

import androidx.activity.compose.LocalActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModelStoreOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongItemVariant
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.panelBelowSeam
import com.jpishimwe.syncplayer.ui.shared.rememberDetailSeamState
import com.jpishimwe.syncplayer.ui.shared.seamHeight
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import sh.calvin.reorderable.ReorderableItem
import sh.calvin.reorderable.rememberReorderableLazyListState
import kotlin.math.roundToInt

// -- Proportions -----------------------------------------------------------------
//
// Identical fractions and dp constants to Album and Artist detail's I+H builds -- all three
// artboards come off the same 360x760 canvas, so the same fraction-of-viewport-height technique
// preserves the composition on the 450x965 device. See AlbumDetailScreen.kt for the derivation.

private const val ARRIVAL_SEAM_FRACTION = 0.618f
private const val PINNED_SEAM_FRACTION = 0.221f

/** The action block's top edge is locked this far above the seam at every scroll position. */
private val BlockTopAboveSeam: Dp = 40.dp
private val BlockWidth: Dp = 56.dp
private val BlockHeightArrival: Dp = 56.dp
private val BlockHeightPinned: Dp = 40.dp

private val SeamThickness: Dp = 2.dp
private val CornerBlockWidth: Dp = 52.dp
private val CornerBlockHeight: Dp = 48.dp

/** The scrim the corner blocks are cut from. Hard-edged, never a disc. */
private const val BLOCK_SCRIM_ALPHA = 0.86f

// Formats a total playlist duration (ms) as "Xh Ym" or "Ym" for values under an hour.
// Kept as the `%2$s` argument to the playlist_song_summary plural (see PlaylistSeamHeader); an
// album is minutes and a playlist can be hours, so it does not copy album_track_summary's raw
// `%2$d min` tail. `internal` so the seam header in this package can reach it.
internal fun formatPlaylistTotalDuration(totalMs: Long): String {
    val totalSeconds = totalMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    return if (hours > 0) "${hours}h ${minutes}m" else "${minutes}m"
}

@Composable
fun PlaylistDetailScreen(
    playlistId: Long,
    playlistName: String,
    onNavigateBack: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    viewModel: PlaylistViewModel = hiltViewModel(LocalActivity.current as ViewModelStoreOwner),
    playerViewModel: PlayerViewModel = hiltViewModel(LocalActivity.current as ViewModelStoreOwner),
) {
    val allSongs by viewModel.getAllSongs().collectAsStateWithLifecycle(emptyList())
    val playlistSongs by viewModel
        .getSongsForPlaylist(
            playlistId = playlistId,
        ).collectAsStateWithLifecycle(emptyList())
    val m3uResult by viewModel.m3uResult.collectAsStateWithLifecycle()
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentSongId = playerUiState.currentSong?.id

    val exportLauncher =
        rememberLauncherForActivityResult(
            contract = ActivityResultContracts.CreateDocument("audio/x-mpegurl"),
        ) { uri ->
            uri?.let { viewModel.onEvent(PlaylistEvent.ExportM3u(playlistId, it)) }
        }

    PlaylistDetailScreenContent(
        playlistId = playlistId,
        playlistName = playlistName,
        playlistSongs = playlistSongs,
        allSongs = allSongs,
        currentSongId = currentSongId,
        onSongClick = { index ->
            playerViewModel.onEvent(PlayerEvent.PlaySongs(playlistSongs, index))
            onNavigateToNowPlaying()
        },
        onShuffleClick = {
            if (playlistSongs.isNotEmpty()) {
                playerViewModel.onEvent(PlayerEvent.PlaySongs(playlistSongs.shuffled(), 0))
                onNavigateToNowPlaying()
            }
        },
        onPlayAllClick = {
            if (playlistSongs.isNotEmpty()) {
                playerViewModel.onEvent(PlayerEvent.PlaySongs(playlistSongs, 0))
                onNavigateToNowPlaying()
            }
        },
        onRemoveSong = { songId ->
            viewModel.onEvent(PlaylistEvent.RemoveSongFromPlaylist(playlistId, songId))
        },
        onRemoveSongs = { songIds ->
            viewModel.onEvent(PlaylistEvent.RemoveSongsFromPlaylist(playlistId, songIds))
        },
        onReorderSongs = { orderedSongsIds ->
            viewModel.onEvent(PlaylistEvent.ReorderSongs(playlistId, orderedSongsIds))
        },
        onAddSongs = { songIds ->
            viewModel.onEvent(PlaylistEvent.AddSongsToPlaylist(playlistId, songIds))
        },
        onExportPlaylist = { exportLauncher.launch("$playlistName.m3u8") },
        onNavigateBack = onNavigateBack,
    )

    when (val result = m3uResult) {
        is M3uResult.Exported -> {
            M3uExportResultDialog(
                songCount = result.songCount,
                onDismiss = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
            )
        }
        is M3uResult.Failed -> {
            AlertDialog(
                onDismissRequest = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
                title = { Text(stringResource(R.string.m3u_result_failed_title)) },
                text = { Text(result.message) },
                confirmButton = {
                    TextButton(
                        onClick = { viewModel.onEvent(PlaylistEvent.DismissM3uResult) },
                    ) {
                        Text(stringResource(R.string.m3u_ok))
                    }
                },
            )
        }
        else -> Unit
    }
}

/**
 * Direction I+H -- fixed ground, travelling seam. Same vocabulary as `AlbumDetailScreenContent` and
 * `ArtistDetailScreenContent`, reused rather than re-derived: read Album detail's kdoc for the
 * shared mechanics (the seam, the straddling play block, the corner blocks). What differs here
 * follows from what a playlist is:
 *
 * - **It has no cover in the data.** `Playlist` is `(id, name, createdAt, songCount,
 *   totalDuration)` and `PlaylistEntity` adds only sync fields -- there is no art column anywhere.
 *   So the ground has to be invented; this first wave uses the name-as-ground field that Album and
 *   Artist detail fall back to when they have no cover, and later waves build the collage over it.
 * - **It carries one more action.** Add-songs joins the overflow at `TopEnd`; only the back block
 *   sits at `TopStart`.
 * - **It is the only detail screen you edit.** The list stays a reorderable `SongItem` list with
 *   its drag handle, exactly as before -- the seam rebuild is around it, not through it.
 */
@Composable
fun PlaylistDetailScreenContent(
    playlistId: Long,
    playlistName: String,
    playlistSongs: List<Song>,
    allSongs: List<Song>,
    onSongClick: (index: Int) -> Unit,
    onShuffleClick: () -> Unit,
    onPlayAllClick: () -> Unit,
    onRemoveSong: (songId: Long) -> Unit,
    onRemoveSongs: (songIds: List<Long>) -> Unit,
    onReorderSongs: (orderedSongsIds: List<Long>) -> Unit,
    onAddSongs: (songIds: List<Long>) -> Unit,
    onNavigateBack: () -> Unit,
    currentSongId: Long? = null,
    onExportPlaylist: (() -> Unit)? = null,
) {
    var showSongPicker by remember { mutableStateOf(false) }
    var overflowExpanded by remember { mutableStateOf(false) }

    val extended = LocalExtendedColorScheme.current
    val accent = extended.accentColor.color
    val lazyListState = rememberLazyListState()

    val reorderableLazyListState =
        rememberReorderableLazyListState(lazyListState) { from, to ->
            onReorderSongs(
                playlistSongs
                    .mapIndexed { _, song -> song.id }
                    .toMutableList()
                    .apply { add(to.index, removeAt(from.index)) },
            )
        }

    val totalDuration = remember(playlistSongs) { playlistSongs.sumOf { it.duration } }

    BoxWithConstraints(
        modifier = Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val density = LocalDensity.current
        val arrivalSeam = maxHeight * ARRIVAL_SEAM_FRACTION
        val seam =
            rememberDetailSeamState(
                maxSeamPx = with(density) { arrivalSeam.toPx() },
                minSeamPx = with(density) { (maxHeight * PINNED_SEAM_FRACTION).toPx() },
                canCollapseFurther = { lazyListState.canScrollForward },
            )

        // -- The ground ----------------------------------------------------------
        // A committed flat field for now; the name-as-ground watermark (Wave B) and the album-cover
        // collage (Wave C) are drawn into this box in later waves.
        PlaylistGround(height = arrivalSeam)

        // -- The panel ---------------------------------------------------------
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .panelBelowSeam { seam.seamPx }
                    .background(MaterialTheme.colorScheme.background)
                    .nestedScroll(seam.nestedScrollConnection),
        ) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .height(SeamThickness)
                    .background(accent, RectangleShape),
            )

            PlaylistSeamHeader(
                playlistName = playlistName,
                songCount = playlistSongs.size,
                totalDurationMs = totalDuration,
                collapseFraction = { seam.collapseFraction },
            )

            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = MiniPlayerPeek),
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
                                onDelete = { onRemoveSong(item.id) },
                                isPlaying = item.id == currentSongId,
                                isDragging = isDragging,
                                variant = SongItemVariant.Reorderable,
                                reorderableScope = this@ReorderableItem,
                            )
                        }
                    }
                }
            }
        }

        // -- Corner blocks -----------------------------------------------------
        // Hard-edged and anchored to the screen edge, Metro-style, duplicated verbatim from Album
        // and Artist detail rather than shared. Back sits alone at TopStart; add-songs and the
        // overflow ride flush together at TopEnd -- this screen carries one action more than the
        // other two.
        Row(modifier = Modifier.align(Alignment.TopStart).fillMaxWidth().statusBarsPadding()) {
            CornerBlock(
                onClick = onNavigateBack,
                icon = Icons.Default.ArrowBack,
                contentDescription = stringResource(R.string.cd_back),
            )
            Box(Modifier.weight(1f))
            CornerBlock(
                onClick = { showSongPicker = true },
                icon = Icons.Default.Add,
                contentDescription = stringResource(R.string.cd_add_songs, playlistName),
            )
            if (onExportPlaylist != null) {
                Box {
                    CornerBlock(
                        onClick = { overflowExpanded = true },
                        icon = Icons.Default.MoreVert,
                        contentDescription = stringResource(R.string.cd_m3u_overflow),
                    )
                    DropdownMenu(
                        expanded = overflowExpanded,
                        onDismissRequest = { overflowExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text(stringResource(R.string.m3u_export)) },
                            onClick = {
                                overflowExpanded = false
                                onExportPlaylist()
                            },
                        )
                    }
                }
            }
        }

        // -- The straddling shuffle + play pair -------------------------------
        if (playlistSongs.isNotEmpty()) {
            val blockTopPx = with(density) { BlockTopAboveSeam.toPx() }
            val arrivalHeightPx = with(density) { BlockHeightArrival.toPx() }
            val pinnedHeightPx = with(density) { BlockHeightPinned.toPx() }
            Row(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(end = Spacing.lg)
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
                    tint = extended.accentColor.onColor,
                )
            }
        }
    }

    // Song picker outside the Box -- same position as before.
    if (showSongPicker) {
        SongPickerSheet(
            allSongs = allSongs,
            selectedSongs = playlistSongs,
            onDismiss = { showSongPicker = false },
            onAddSongs = onAddSongs,
            onRemoveSongs = onRemoveSongs,
        )
    }
}

/**
 * The screen's ground. A playlist has no cover anywhere in the data, so this is a committed flat
 * `surfaceVariant` field -- the same one the library's own no-art tiles use. Drawn at the arrival
 * seam's height; the panel always covers everything below that.
 */
@Composable
private fun PlaylistGround(height: Dp) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(height)
                .background(MaterialTheme.colorScheme.surfaceVariant),
    )
}

@Composable
private fun CornerBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
) {
    HardBlock(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        container = MaterialTheme.colorScheme.background.copy(alpha = BLOCK_SCRIM_ALPHA),
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(CornerBlockWidth).height(CornerBlockHeight),
    )
}

/** Height comes from the parent Row, which travels with the seam. */
@Composable
private fun ActionBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    container: Color,
    tint: Color,
) {
    HardBlock(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        container = container,
        tint = tint,
        modifier = Modifier.width(BlockWidth).fillMaxHeight(),
    )
}

@Composable
private fun HardBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    container: Color,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .background(container, RectangleShape)
                .clickable(onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(IconSize.sm),
        )
    }
}

@Composable
private fun M3uExportResultDialog(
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
