package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.ARRIVAL_SEAM_FRACTION
import com.jpishimwe.syncplayer.ui.shared.DetailActionBlocks
import com.jpishimwe.syncplayer.ui.shared.DetailCornerBlocks
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.shared.PINNED_SEAM_FRACTION
import com.jpishimwe.syncplayer.ui.shared.SeamThickness
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.shared.panelBelowSeam
import com.jpishimwe.syncplayer.ui.shared.rememberDetailSeamState
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing

// -- Proportions -------------------------------------------------------------
//
// The seam geometry (fractions, block and corner dimensions, scrim alpha) is shared with Album
// and Playlist detail and lives in `DetailSeam.kt` beside the machinery it drives. The coverless
// ground is `EmptyNameGround`, also in `ui/shared`.

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistDetailScreen(
    artistName: String,
    onNavigateBack: () -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onNavigateToAlbumDetail: (Long, String) -> Unit,
    modifier: Modifier = Modifier,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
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
    val currentAlbumId = playerUiState.currentSong?.albumId

    ArtistDetailScreenContent(
        artist = artist,
        artistName = artistName,
        songs = songs,
        albums = albums,
        currentSongId = currentSongId,
        currentAlbumId = currentAlbumId,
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
        onNavigateBack = onNavigateBack,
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
    currentAlbumId: Long?,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    // The big play control plays from the top and expands Now Playing, unlike a row tap (#67).
    onPlayAll: (songs: List<Song>) -> Unit = { onSongClick(it, 0) },
    onAlbumClick: (Long, String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit = {},
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    // Plays all the artist's songs in order and turns shuffle on, so the player owns the ordering.
    onShuffle: (songs: List<Song>) -> Unit = {},
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    // Albums leads by default (see the class kdoc). Exposed rather than hard-coded so the Songs
    // facet's row shape -- album-name subtitle in prose weight -- is previewable and testable
    // without a synthetic click-through; real navigation never passes anything but the default.
    initialFacet: ArtistSubTab = ArtistSubTab.Albums,
) {
    var selectedFacet by remember { mutableStateOf(initialFacet) }
    val extended = LocalExtendedColorScheme.current
    val accent = extended.accentColor.color
    val lazyListState = rememberLazyListState()
    var menuExpanded by remember { mutableStateOf(false) }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val density = LocalDensity.current
        val arrivalSeam = maxHeight * ARRIVAL_SEAM_FRACTION
        val seam =
            rememberDetailSeamState(
                maxSeamPx = with(density) { arrivalSeam.toPx() },
                minSeamPx = with(density) { (maxHeight * PINNED_SEAM_FRACTION).toPx() },
                canCollapseFurther = { lazyListState.canScrollForward },
            )

        // -- The ground ------------------------------------------------------
        ArtistGround(
            artistArtUri = artist?.artUri,
            artistName = artistName,
            height = arrivalSeam,
            sharedTransitionScope = sharedTransitionScope,
            animatedVisibilityScope = animatedVisibilityScope,
        )

        // -- The panel -------------------------------------------------------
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

            ArtistSeamHeader(
                artistName = artistName,
                albumCount = albums.size,
                songCount = songs.size,
                selectedFacet = selectedFacet,
                onFacetChanged = { selectedFacet = it },
                collapseFraction = { seam.collapseFraction },
            )

            ArtistCatalogList(
                selectedFacet = selectedFacet,
                albums = albums,
                songs = songs,
                currentAlbumId = currentAlbumId,
                currentSongId = currentSongId,
                onAlbumClick = onAlbumClick,
                onSongClick = onSongClick,
                onPlayNext = onPlayNext,
                onAddToQueue = onAddToQueue,
                onAddToPlaylist = onAddToPlaylist,
                lazyListState = lazyListState,
                isPlayerVisible = currentSongId != null,
                modifier = Modifier.fillMaxSize(),
            )
        }

        // -- Corner blocks ---------------------------------------------------
        DetailCornerBlocks(
            optionsContentDescription =
                stringResource(R.string.cd_artist_options, artistName),
            onNavigateBack = onNavigateBack,
            menuExpanded = menuExpanded,
            onMenuExpandedChange = { menuExpanded = it },
            onAddAllToPlaylist = { onAddToPlaylist(songs.map { it.id }) },
            modifier = Modifier.align(Alignment.TopStart),
        )

        // -- The straddling play block ---------------------------------------
        if (songs.isNotEmpty()) {
            DetailActionBlocks(
                playContentDescription =
                    stringResource(R.string.cd_play_artist, artistName),
                accent = accent,
                onAccentColor = extended.accentColor.onColor,
                seam = seam,
                onShuffleClick = { onShuffle(songs) },
                onPlayClick = { onPlayAll(songs) },
                modifier = Modifier.align(Alignment.TopEnd).padding(end = Spacing.lg),
            )
        }
    }
}

// ArtistGround, ArtistCatalogList and ArtistAlbumRowMenu live in ArtistDetailSections.kt
// (issue #37); the corner and action block rows are shared with Album and Playlist detail in
// DetailBlocks.kt.
