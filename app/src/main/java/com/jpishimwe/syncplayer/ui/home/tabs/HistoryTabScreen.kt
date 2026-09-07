package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryEmptyState
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.SeamThickness
import com.jpishimwe.syncplayer.ui.shared.panelBelowSeam
import com.jpishimwe.syncplayer.ui.shared.rememberDetailSeamState
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme

// -- Proportions ---------------------------------------------------------------
//
// Album/Artist/Playlist detail derive their seam fractions against the FULL screen height (their
// BoxWithConstraints spans edge to edge, status bar to mini player). History's BoxWithConstraints
// does not: it is one page of HomeScreenContent's HorizontalPager, which already sits below the
// pivot header and above the mini player, so applying their 0.618/0.221 fractions here would
// measure against a viewport that is already smaller -- the canvas review found this compresses
// the hero to leave only ~1.6 rows below the seam on arrival (finding (A), n-p7). The plan doc
// re-derives the targets directly instead: 272dp arrival, 120dp pinned, against the 628dp tab body
// the artboards were drawn at. Expressed as fractions of THIS composable's own maxHeight so the
// same "fraction of viewport height" technique the other three detail screens use still applies,
// just calibrated to the smaller viewport History actually gets. These two stay local for that
// reason -- do not replace them with `DetailSeam.kt`'s shared fractions. Everything else about the
// seam (the machinery, `SeamThickness`) is shared from there.
private const val ARRIVAL_SEAM_FRACTION = 272f / 628f
private const val PINNED_SEAM_FRACTION = 120f / 628f

/** Thin `MetadataUiState.Loaded` forwarder onto [HistoryTabScreenContent], like `SongsTabScreen`. */
@Composable
fun HistoryTabScreen(
    metadataUiState: MetadataUiState.Loaded,
    currentSongId: Long?,
    currentAlbumId: Long?,
    currentArtistName: String?,
    isPlaying: Boolean,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    onAlbumClick: (albumId: Long, albumName: String) -> Unit,
    onAlbumPlayPause: (albumId: Long) -> Unit,
    onAlbumAddToQueue: (albumId: Long) -> Unit,
    onAlbumAddToPlaylist: (albumId: Long) -> Unit,
    onArtistClick: (artistName: String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    isActivePage: Boolean = true,
) {
    HistoryTabScreenContent(
        recentSongs = metadataUiState.recentlyPlayed,
        recentAlbums = metadataUiState.recentlyPlayedAlbums,
        recentArtists = metadataUiState.recentlyPlayedArtists,
        currentSongId = currentSongId,
        currentAlbumId = currentAlbumId,
        currentArtistName = currentArtistName,
        isPlaying = isPlaying,
        onSongClick = onSongClick,
        onShufflePlay = onShufflePlay,
        onAlbumClick = onAlbumClick,
        onAlbumPlayPause = onAlbumPlayPause,
        onAlbumAddToQueue = onAlbumAddToQueue,
        onAlbumAddToPlaylist = onAlbumAddToPlaylist,
        onArtistClick = onArtistClick,
        onArtistPlayPause = onArtistPlayPause,
        onPlayNext = onPlayNext,
        onAddToQueue = onAddToQueue,
        onAddToPlaylist = onAddToPlaylist,
        modifier = modifier,
        isActivePage = isActivePage,
    )
}

/**
 * Direction I+H -- fixed hero, travelling seam, ONE facet's list visible below it at a time.
 * Replaces the previous three-shelf layout (three always-visible, independently-expandable
 * collapsible sections) with the same structure Album/Artist/Playlist detail use:
 * see `ArtistDetailScreenContent`'s kdoc for the shared seam mechanics, and
 * `docs/features/screen-refinement/history-tab-plan.md` for what is specific to this screen --
 * the event-driven hero flip ([HistoryHeroGround]) and the counted facet switch
 * ([HistorySeamHeader]).
 *
 * Unlike the three detail screens, this is a library TAB, not a push destination: there is no
 * back button, no overflow menu, and -- a deliberate departure from the old screen's per-section
 * shuffle/play-all buttons -- no straddling play block either. None of the four narrowed
 * directions (H2, H6, H9, H10) drew one for History; only a fifth, dropped variant did, for
 * unrelated reasons. Tapping a row still plays it; aggregate actions on "recently played" as a
 * whole are not carried forward. Flagged in the spike report as a real behaviour change worth a
 * second look, not silently dropped.
 *
 * [isActivePage] is the pager's own settled-page signal (`HomeScreenContent`'s
 * `pagerState.settledPage == page`), threaded down so [HistoryHeroGround] never animates a flip
 * while another library tab is on screen.
 */
@Composable
fun HistoryTabScreenContent(
    recentSongs: List<Song>,
    recentAlbums: List<Album>,
    recentArtists: List<Artist>,
    currentSongId: Long?,
    currentAlbumId: Long?,
    currentArtistName: String?,
    isPlaying: Boolean,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onAlbumClick: (albumId: Long, albumName: String) -> Unit,
    onAlbumPlayPause: (albumId: Long) -> Unit,
    onAlbumAddToQueue: (albumId: Long) -> Unit,
    onAlbumAddToPlaylist: (albumId: Long) -> Unit,
    onArtistClick: (artistName: String) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    onShufflePlay: (songs: List<Song>) -> Unit = {},
    isActivePage: Boolean = true,
) {
    // The one place "history" legitimately remains as a title, since there is no active facet to
    // name when all three are empty.
    if (recentSongs.isEmpty() && recentAlbums.isEmpty() && recentArtists.isEmpty()) {
        Column(modifier = modifier.fillMaxSize()) {
            LibraryEmptyState(stringResource(R.string.empty_history))
        }
        return
    }

    var selectedFacet by rememberSaveable { mutableStateOf(HistoryFacet.Songs) }

    // One scroll state per facet, not one shared across all three (the bug this fixes): sharing
    // a single state preserved the raw scroll OFFSET across a facet switch, so which rows you
    // landed on was an accident of wherever you had scrolled to before switching, on a screen
    // whose three facets can differ wildly in length. Each facet now keeps its own position --
    // arriving at its own top the first time, and its own remembered spot on every switch back --
    // the same thing a LazyColumn per pager page would give you for free. `ArtistDetailScreen`'s
    // two facets share one `LazyListState` with no reset (see its kdoc); that has never needed
    // fixing there because both its facets are short. History's can't assume that. Songs is a
    // plain list; Albums/Artists are `LibraryGrid`s (#72), hence the split state types.
    val songsListState = rememberLazyListState()
    val albumsGridState = rememberLazyGridState()
    val artistsGridState = rememberLazyGridState()
    val canScrollForward: () -> Boolean = {
        when (selectedFacet) {
            HistoryFacet.Songs -> songsListState.canScrollForward
            HistoryFacet.Albums -> albumsGridState.canScrollForward
            HistoryFacet.Artists -> artistsGridState.canScrollForward
        }
    }
    val accent = LocalExtendedColorScheme.current.accentColor.color

    // Hoisted once, not per-row -- same reasoning the pre-synthesis screen already used. Keyed on
    // the source lists so the O(n*m) membership scan doesn't re-run on every 500ms playback-
    // position tick that recomposes this screen (#63). A name Set turns the inner any {} into a
    // hash lookup; order is preserved.
    val artistSongs =
        remember(recentSongs, recentArtists) {
            val artistNames = recentArtists.mapTo(HashSet()) { it.name }
            recentSongs.filter { it.artist in artistNames }
        }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val density = LocalDensity.current
        val arrivalSeam = maxHeight * ARRIVAL_SEAM_FRACTION
        val seam =
            rememberDetailSeamState(
                maxSeamPx = with(density) { arrivalSeam.toPx() },
                minSeamPx = with(density) { (maxHeight * PINNED_SEAM_FRACTION).toPx() },
                canCollapseFurther = canScrollForward,
            )

        HistoryHeroGround(
            recentSongs = recentSongs,
            height = arrivalSeam,
            isActivePage = isActivePage,
        )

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

            HistorySeamHeader(
                activeFacet = selectedFacet,
                songCount = recentSongs.size,
                albumCount = recentAlbums.size,
                artistCount = recentArtists.size,
                onFacetChanged = { selectedFacet = it },
                collapseFraction = { seam.collapseFraction },
            )

            // currentSongId is null exactly when playerUiState.currentSong is (HomeScreen.kt),
            // which is the same condition NavGraph.kt gates the mini player's presence on.
            val isPlayerVisible = currentSongId != null

            when (selectedFacet) {
                // Songs rows are NOT `Modifier.animateItem()`d. The accepted synthesis direction
                // (docs/features/screen-refinement/history-tab-plan.md) asks only for the hero flip
                // and the seam; per-row enter/exit came from the superseded "preview-first" plan and
                // was carried over vestigially in the rebuild. It also made History the only list
                // screen in the app with row animation, and its `fadeInSpec` spring kept the Compose
                // test clock busy forever, hanging every instrumented test (DRIFT-5, #33 / `db00c30`).
                HistoryFacet.Songs ->
                    LazyColumn(
                        state = songsListState,
                        modifier = Modifier.fillMaxSize(),
                        contentPadding =
                            PaddingValues(
                                bottom = rememberMiniPlayerInset(isPlayerVisible = isPlayerVisible),
                            ),
                    ) {
                        historySongsItems(
                            recentSongs = recentSongs,
                            currentSongId = currentSongId,
                            isPlaying = isPlaying,
                            onSongClick = onSongClick,
                            onPlayNext = onPlayNext,
                            onAddToQueue = onAddToQueue,
                            onAddToPlaylist = onAddToPlaylist,
                            onArtistClick = onArtistClick,
                            onAlbumClick = onAlbumClick,
                        )
                    }

                HistoryFacet.Albums ->
                    HistoryAlbumsGrid(
                        recentAlbums = recentAlbums,
                        state = albumsGridState,
                        currentAlbumId = currentAlbumId,
                        isPlaying = isPlaying,
                        isPlayerVisible = isPlayerVisible,
                        onAlbumClick = onAlbumClick,
                        onAlbumPlayPause = onAlbumPlayPause,
                        onAlbumAddToQueue = onAlbumAddToQueue,
                        onAlbumAddToPlaylist = onAlbumAddToPlaylist,
                        modifier = Modifier.fillMaxSize(),
                    )

                HistoryFacet.Artists ->
                    HistoryArtistsGrid(
                        recentArtists = recentArtists,
                        artistSongs = artistSongs,
                        state = artistsGridState,
                        currentArtistName = currentArtistName,
                        isPlaying = isPlaying,
                        isPlayerVisible = isPlayerVisible,
                        onArtistClick = onArtistClick,
                        onArtistPlayPause = onArtistPlayPause,
                        onSongClick = onSongClick,
                        onShufflePlay = onShufflePlay,
                        onAddToPlaylist = onAddToPlaylist,
                        modifier = Modifier.fillMaxSize(),
                    )
            }
        }
    }
}

// HistoryTabScreenPreview lives in HistoryTabScreenPreviews.kt (issue #37).
