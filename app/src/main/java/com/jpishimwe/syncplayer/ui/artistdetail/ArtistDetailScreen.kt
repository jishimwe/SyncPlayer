package com.jpishimwe.syncplayer.ui.artistdetail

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
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.albumKey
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
// The seam geometry (fractions, block and corner dimensions, scrim alpha) is shared with Album
// and Playlist detail and lives in `DetailSeam.kt` beside the machinery it drives. The coverless
// ground is `EmptyNameGround`, also in `ui/shared`. The `BoxWithConstraints` -> seam -> panel ->
// seam-line chain itself is `DetailSeamScaffold` (issue #159), also `ui/shared` -- this file only
// supplies the four things that vary: the ground, the header, the list, and the corner blocks.

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistDetailScreen(
    artistName: String,
    onNavigateBack: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onNavigateToAlbumDetail: (AlbumKey) -> Unit,
    modifier: Modifier = Modifier,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onShowDetails: (songId: Long) -> Unit = {},
    onRateSongs: (songIds: List<Long>) -> Unit = {},
    onMergeArtist: (artistName: String) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    viewModel: LibraryViewModel = activityViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
) {
    val songs by viewModel.getSongsByArtist(artistName).collectAsStateWithLifecycle(emptyList())
    val albums by viewModel.getAlbumsByArtist(artistName).collectAsStateWithLifecycle(emptyList())
    val artist by viewModel.getArtistByName(artistName).collectAsStateWithLifecycle(null)
    val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentSongId = playerUiState.currentSong?.id
    val currentAlbumKey = playerUiState.currentSong?.albumKey
    // The lookups follow a merge (#154) and a respelling (#168), so the page does too: once the name
    // it was opened with is merged into another, it is that artist's page, and an undo brings it back.
    val shownName = artist?.name ?: artistName

    ArtistDetailScreenContent(
        artist = artist,
        artistName = shownName,
        songs = songs,
        albums = albums,
        currentSongId = currentSongId,
        currentAlbumKey = currentAlbumKey,
        onSongClick = { songsToPlay, index ->
            // A row tap plays in place and lets the mini player report it — it should not throw
            // Now Playing over the artist the user is browsing (issue #67 part 1). The explicit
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
        onAlbumClick = onNavigateToAlbumDetail,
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
        onNavigateBack = onNavigateBack,
        onMergeArtist = { onMergeArtist(shownName) },
        sharedTransitionScope = sharedTransitionScope,
        animatedVisibilityScope = animatedVisibilityScope,
        modifier = modifier,
    )
}

/**
 * Direction I+H -- fixed ground, travelling seam. Same vocabulary as `AlbumDetailScreenContent`,
 * reused rather than re-derived: read that file's kdoc for the shared mechanics (the seam, the
 * straddling play block, the corner blocks). What differs here follows from what this screen is
 * about -- a body of work, not one release -- rather than from a different composition:
 *
 * - **Albums lead.** The Albums facet opens first; Songs is a facet away. The pre-restyle screen
 *   defaulted to Songs and hid the albums grid behind a tab, which the drawing calls backwards
 *   for a screen whose subject is an artist's whole catalogue.
 * - **The facet switch survives pinning; the meta fact does not.** You can't act on "6 albums ·
 *   40 songs", but you can act on which list you're looking at -- so the switch (in
 *   [ArtistSeamHeader]) is what's still there once the header compacts.
 * - **No track numeral.** It only ever meant "position within this album"; there's no equivalent
 *   ordinal across an artist's catalogue, so the leading slot becomes artwork instead (each row's
 *   own album cover), in [ArtistCatalogRow].
 * - **A missing artist photo is the edge case, not the common one.** `SongDao`'s artist query
 *   coalesces the stored portrait URL to the newest `albumArtUri` among the artist's songs, so an
 *   artist with no fetched portrait still resolves to a cover as long as any of their tracks
 *   carries album art. [EmptyNameGround] is reached only when even that turns up nothing.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistDetailScreenContent(
    artist: Artist?,
    artistName: String,
    songs: List<Song>,
    albums: List<Album>,
    currentSongId: Long?,
    currentAlbumKey: AlbumKey?,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    // The big play control plays from the top and expands Now Playing, unlike a row tap (#67).
    onPlayAll: (songs: List<Song>) -> Unit = { onSongClick(it, 0) },
    onAlbumClick: (AlbumKey) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onShowDetails: (songId: Long) -> Unit = {},
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    // Plays all the artist's songs in order and turns shuffle on, so the player owns the ordering.
    onShuffle: (songs: List<Song>) -> Unit = {},
    // What select mode's bar does with the ticked songs (the Songs facet's rows).
    batchActions: SongBatchActions = SongBatchActions(),
    onMergeArtist: () -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    // Albums leads by default (see the class kdoc). Exposed rather than hard-coded so the Songs
    // facet's row shape -- album-name subtitle in prose weight -- is previewable and testable
    // without a synthetic click-through; real navigation never passes anything but the default.
    initialFacet: ArtistSubTab = ArtistSubTab.Albums,
) {
    var selectedFacet by remember { mutableStateOf(initialFacet) }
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
                ArtistGround(
                    artistArtUri = artist?.artUri,
                    artistName = artistName,
                    height = height,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            },
            header = { collapseFraction ->
                ArtistSeamHeader(
                    artistName = artistName,
                    albumCount = albums.size,
                    songCount = songs.size,
                    selectedFacet = selectedFacet,
                    onFacetChanged = { selectedFacet = it },
                    collapseFraction = collapseFraction,
                )
            },
            cornerBlocks = { blockModifier ->
                DetailCornerBlocks(
                    optionsContentDescription =
                        stringResource(R.string.cd_artist_options, artistName),
                    onNavigateBack = onNavigateBack,
                    menuExpanded = menuExpanded,
                    onMenuExpandedChange = { menuExpanded = it },
                    onAddAllToPlaylist = { onAddToPlaylist(songs.map { it.id }) },
                    modifier = blockModifier,
                    onMergeArtist = onMergeArtist,
                )
            },
            actionBlocks = { seam, accent, onAccentColor, blockModifier ->
                if (songs.isNotEmpty()) {
                    DetailActionBlocks(
                        playContentDescription =
                            stringResource(R.string.cd_play_artist, artistName),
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
            ArtistCatalogList(
                selectedFacet = selectedFacet,
                albums = albums,
                songs = songs,
                currentAlbumKey = currentAlbumKey,
                currentSongId = currentSongId,
                onAlbumClick = onAlbumClick,
                onSongClick = onSongClick,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = onAddToPlaylist,
                onShowDetails = onShowDetails,
                lazyListState = lazyListState,
                isPlayerVisible = currentSongId != null,
                modifier = Modifier.fillMaxSize(),
                selection = selection,
            )
        }
    }
}

// ArtistGround, ArtistCatalogList and ArtistAlbumRowMenu live in ArtistDetailSections.kt
// (issue #37); the corner and action block rows are shared with Album and Playlist detail in
// DetailBlocks.kt.
