package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongBatchActions
import com.jpishimwe.syncplayer.ui.components.SongSelectionScaffold
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.selection.rememberSelectionState
import com.jpishimwe.syncplayer.ui.shared.DetailActionBlocks
import com.jpishimwe.syncplayer.ui.shared.DetailCornerBlocks
import com.jpishimwe.syncplayer.ui.shared.DetailSeamScaffold
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel

// -- Proportions -------------------------------------------------------------
//
// The seam geometry (fractions, block and corner dimensions, scrim alpha) is shared with Artist
// and Playlist detail and lives in `DetailSeam.kt` beside the machinery it drives -- see its
// header for the fraction derivation. The coverless ground is `EmptyNameGround`, also in
// `ui/shared`. The `BoxWithConstraints` -> seam -> panel -> seam-line chain itself is
// `DetailSeamScaffold` (issue #159), also `ui/shared` -- this file only supplies the four things
// that vary: the ground, the header, the list, and the corner blocks.

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AlbumDetailScreen(
    albumKey: AlbumKey,
    onNavigateBack: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    modifier: Modifier = Modifier,
    onNavigateToArtistDetail: (String) -> Unit = {},
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onShowDetails: (songId: Long) -> Unit = {},
    onRateSongs: (songIds: List<Long>) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: LibraryViewModel = activityViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
) {
    val songs by viewModel.getSongsByAlbum(albumKey).collectAsStateWithLifecycle(emptyList())
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentSongId = playerUiState.currentSong?.id

    AlbumDetailScreenContent(
        albumKey = albumKey,
        albumName = albumKey.album,
        songs = songs,
        currentSongId = currentSongId,
        onSongClick = { songsToPlay, index ->
            // A row tap plays in place and lets the mini player report it — it should not throw
            // Now Playing over the album the user is browsing (issue #67 part 1). The explicit
            // play-all / shuffle controls still expand (onPlayAll / onShuffle below).
            playerViewModel.onEvent(PlayerEvent.PlaySongs(songsToPlay, index))
        },
        onPlayAll = { songsToPlay ->
            playerViewModel.onEvent(PlayerEvent.PlaySongs(songsToPlay, 0))
            onNavigateToNowPlaying()
        },
        onShuffle = { songsToPlay ->
            playerViewModel.onEvent(PlayerEvent.ShuffleSongs(songsToPlay))
            onNavigateToNowPlaying()
        },
        onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNext(it)) },
        onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddToQueue(it)) },
        onAddToPlaylist = onAddToPlaylist,
        onShowDetails = onShowDetails,
        batchActions =
            SongBatchActions(
                onPlay = { playerViewModel.onEvent(PlayerEvent.PlaySongs(it, 0)) },
                onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNextSongs(it)) },
                onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddSongsToQueue(it)) },
                onAddToPlaylist = onAddToPlaylist,
                onRate = onRateSongs,
            ),
        onNavigateToArtist = onNavigateToArtistDetail,
        onNavigateBack = onNavigateBack,
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = modifier,
    )
}

/**
 * Direction I+H -- fixed ground, travelling seam.
 *
 * The cover is the GROUND of the screen: it does not scroll, and a band of it survives every
 * scroll position. What moves is the opaque square panel over it, and the 2dp accent seam where
 * they meet is the line the whole page hangs off. The play control straddles that seam -- half on
 * artwork, half on panel -- which is the one deliberate overlap holding the two grounds together.
 * Without it the composition collapses back into plain H.
 *
 * Type is at album scale: the name lowercase at the pivot's own size, trading down to a compact
 * line as the seam travels, and the track numeral promoted to each row's graphic element.
 *
 * Deletes, on top of what the C spike already removed: the scrim discs (square corner blocks now)
 * and the full-width cover-then-title stack that made C read as generic.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AlbumDetailScreenContent(
    albumName: String,
    songs: List<Song>,
    currentSongId: Long?,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    // The big play control plays from the top and expands Now Playing, unlike a row tap (#67).
    onPlayAll: (songs: List<Song>) -> Unit = { onSongClick(it, 0) },
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onShowDetails: (songId: Long) -> Unit = {},
    onNavigateToArtist: (String) -> Unit,
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    // Plays the album in order and turns shuffle on, so the player owns the ordering (issue #67).
    onShuffle: (songs: List<Song>) -> Unit = {},
    // What select mode's bar does with the ticked tracks.
    batchActions: SongBatchActions = SongBatchActions(),
    // Null opts the cover out of the shared-element transition (previews, tests).
    albumKey: AlbumKey? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val albumArtUri = songs.firstOrNull { it.albumArtUri != null }?.albumArtUri
    val artist = songs.firstOrNull()?.artist.orEmpty()
    val year = songs.firstOrNull()?.year ?: 0
    val showTrackNumbers = songs.any { it.trackNumber > 0 }
    // Beside the track-number decision because it is the same kind of decision: both are settled
    // once for the whole album, from the album's own data (issue #123). Empty for a single disc.
    val discRuns = remember(songs) { songs.discRuns() }
    val lazyListState = rememberLazyListState()
    var menuExpanded by remember { mutableStateOf(false) }
    val selection = rememberSelectionState<Long>()

    SongSelectionScaffold(
        songs = songs,
        selection = selection,
        actions = batchActions,
        modifier = modifier,
    ) {
        DetailSeamScaffold(
            lazyListState = lazyListState,
            modifier = Modifier.fillMaxSize(),
            ground = { height, _ ->
                // Exactly the arrival seam's height, not the full viewport: cropping real square
                // artwork to a 2.14 viewport would show only 47% of a cover's width. Below this line
                // the panel always covers, so nothing is lost and the crop falls to ~25%.
                AlbumGround(
                    albumArtUri = albumArtUri,
                    albumName = albumName,
                    albumKey = albumKey,
                    height = height,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            },
            header = { collapseFraction ->
                AlbumSeamHeader(
                    albumName = albumName,
                    artist = artist,
                    year = year,
                    trackCount = songs.size,
                    totalDurationMs = songs.sumOf { it.duration },
                    collapseFraction = collapseFraction,
                )
            },
            cornerBlocks = { blockModifier ->
                DetailCornerBlocks(
                    optionsContentDescription =
                        stringResource(R.string.cd_album_options, albumName),
                    onNavigateBack = onNavigateBack,
                    menuExpanded = menuExpanded,
                    onMenuExpandedChange = { menuExpanded = it },
                    onAddAllToPlaylist = { onAddToPlaylist(songs.map { it.id }) },
                    modifier = blockModifier,
                )
            },
            actionBlocks = { seam, accent, onAccentColor, blockModifier ->
                if (songs.isNotEmpty()) {
                    DetailActionBlocks(
                        playContentDescription =
                            stringResource(R.string.cd_play_album, albumName),
                        accent = accent,
                        onAccentColor = onAccentColor,
                        seam = seam,
                        onShuffleClick = { onShuffle(songs) },
                        onPlayClick = { onPlayAll(songs) },
                        modifier = blockModifier,
                    )
                }
            },
        ) {
            AlbumTrackList(
                songs = songs,
                discRuns = discRuns,
                currentSongId = currentSongId,
                showTrackNumbers = showTrackNumbers,
                onSongClick = onSongClick,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = onAddToPlaylist,
                onShowDetails = onShowDetails,
                onNavigateToArtist = onNavigateToArtist,
                lazyListState = lazyListState,
                isPlayerVisible = currentSongId != null,
                modifier = Modifier.fillMaxSize(),
                selection = selection,
            )
        }
    }
}

// AlbumGround and AlbumTrackList live in AlbumDetailSections.kt (issue #37); the corner and
// action block rows are shared with Artist and Playlist detail in DetailBlocks.kt.
