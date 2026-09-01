package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.LibraryPlaybackState
import com.jpishimwe.syncplayer.ui.components.LibraryTile
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.SongItem
import com.jpishimwe.syncplayer.ui.components.SongMenuAction
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.SeamThickness
import com.jpishimwe.syncplayer.ui.shared.panelBelowSeam
import com.jpishimwe.syncplayer.ui.shared.rememberDetailSeamState
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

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
    isActivePage: Boolean = true,
) {
    // The one place "history" legitimately remains as a title, since there is no active facet to
    // name when all three are empty.
    if (recentSongs.isEmpty() && recentAlbums.isEmpty() && recentArtists.isEmpty()) {
        Box(modifier = modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            Text(
                stringResource(R.string.empty_history),
                color = MaterialTheme.colorScheme.onBackground.copy(alpha = 0.8f),
                style = MaterialTheme.typography.titleLarge,
            )
        }
        return
    }

    var selectedFacet by rememberSaveable { mutableStateOf(HistoryFacet.Songs) }

    // One LazyListState per facet, not one shared across all three (the bug this fixes): sharing
    // a single state preserved the raw scroll OFFSET across a facet switch, so which rows you
    // landed on was an accident of wherever you had scrolled to before switching, on a screen
    // whose three facets can differ wildly in length. Each facet now keeps its own position --
    // arriving at its own top the first time, and its own remembered spot on every switch back --
    // the same thing a LazyColumn per pager page would give you for free. `ArtistDetailScreen`'s
    // two facets share one `LazyListState` with no reset (see its kdoc); that has never needed
    // fixing there because both its facets are short. History's can't assume that.
    val songsListState = rememberLazyListState()
    val albumsListState = rememberLazyListState()
    val artistsListState = rememberLazyListState()
    val lazyListState =
        when (selectedFacet) {
            HistoryFacet.Songs -> songsListState
            HistoryFacet.Albums -> albumsListState
            HistoryFacet.Artists -> artistsListState
        }
    val accent = LocalExtendedColorScheme.current.accentColor.color

    // Hoisted once, not per-row -- same reasoning the pre-synthesis screen already used for these.
    val artistSongs = recentSongs.filter { song -> recentArtists.any { it.name == song.artist } }

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(MaterialTheme.colorScheme.background),
    ) {
        val density = LocalDensity.current
        val arrivalSeam = maxHeight * ARRIVAL_SEAM_FRACTION
        val seam =
            rememberDetailSeamState(
                maxSeamPx = with(density) { arrivalSeam.toPx() },
                minSeamPx = with(density) { (maxHeight * PINNED_SEAM_FRACTION).toPx() },
                // Reads selectedFacet and the three named states directly, NOT the `lazyListState`
                // local above -- `rememberDetailSeamState` memoizes on (maxSeamPx, minSeamPx) only,
                // so this lambda is captured once and never re-supplied. Closing over a `val`
                // re-derived by `when (selectedFacet)` every recomposition would freeze this gate
                // on whichever facet was active the first time the seam state was created; closing
                // over the stable per-facet state objects and re-reading `selectedFacet` (a
                // `rememberSaveable` property, not a fresh local) inside the lambda body instead
                // means each invocation still sees the CURRENT facet, however old the lambda is.
                canCollapseFurther = {
                    when (selectedFacet) {
                        HistoryFacet.Songs -> songsListState.canScrollForward
                        HistoryFacet.Albums -> albumsListState.canScrollForward
                        HistoryFacet.Artists -> artistsListState.canScrollForward
                    }
                },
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

            // Rows are NOT `Modifier.animateItem()`d. The accepted synthesis direction
            // (docs/features/screen-refinement/history-tab-plan.md) asks only for the hero flip and
            // the seam; per-row enter/exit came from the superseded "preview-first" plan and was
            // carried over vestigially in the rebuild. It also made History the only list screen in
            // the app with row animation, and its `fadeInSpec` spring kept the Compose test clock
            // busy forever, hanging every instrumented test (DRIFT-5, issue #33 / `db00c30`).
            LazyColumn(
                state = lazyListState,
                modifier = Modifier.fillMaxSize(),
                contentPadding = PaddingValues(bottom = MiniPlayerPeek),
            ) {
                when (selectedFacet) {
                    HistoryFacet.Songs -> {
                        itemsIndexed(recentSongs, key = { _, song -> "song_" + song.id }) {
                            index,
                            song,
                            ->
                            SongItem(
                                song = song,
                                onClick = { onSongClick(recentSongs, index) },
                                isPlaying = song.id == currentSongId && isPlaying,
                                menuActions =
                                    listOf(
                                        SongMenuAction.PlayNext,
                                        SongMenuAction.AddToQueue,
                                        SongMenuAction.AddToPlaylist,
                                        SongMenuAction.GoToArtist,
                                        SongMenuAction.GoToAlbum,
                                    ),
                                onMenuAction = { action ->
                                    when (action) {
                                        SongMenuAction.PlayNext -> onPlayNext(song)
                                        SongMenuAction.AddToQueue -> onAddToQueue(song)
                                        SongMenuAction.AddToPlaylist ->
                                            onAddToPlaylist(listOf(song.id))
                                        SongMenuAction.GoToArtist -> onArtistClick(song.artist)
                                        SongMenuAction.GoToAlbum ->
                                            onAlbumClick(song.albumId, song.album)
                                        else -> {}
                                    }
                                },
                            )
                        }
                    }

                    HistoryFacet.Albums -> {
                        val albumRows = recentAlbums.chunked(2)
                        items(albumRows.size, key = { "album_row_$it" }) { rowIndex ->
                            val rowAlbums = albumRows[rowIndex]
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                rowAlbums.forEach { album ->
                                    val playbackState =
                                        when {
                                            album.id != currentAlbumId -> LibraryPlaybackState.None
                                            isPlaying -> LibraryPlaybackState.Playing
                                            else -> LibraryPlaybackState.Paused
                                        }

                                    val subtitle =
                                        album.artist + stringResource(R.string.song_separator) +
                                            pluralStringResource(
                                                R.plurals.song_count_label,
                                                album.songCount,
                                                album.songCount,
                                            )

                                    LibraryTile(
                                        name = album.name,
                                        subtitle = subtitle,
                                        coverUri = album.albumArtUri,
                                        playbackState = playbackState,
                                        onPlayPause = { onAlbumPlayPause(album.id) },
                                        onClick = { onAlbumClick(album.id, album.name) },
                                        modifier = Modifier.weight(1f),
                                        menuContent = { onDismiss ->
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.album_menu_add_to_queue,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    onDismiss()
                                                    onAlbumAddToQueue(album.id)
                                                },
                                            )
                                            DropdownMenuItem(
                                                text = {
                                                    Text(
                                                        stringResource(
                                                            R.string.album_menu_add_to_playlist,
                                                        ),
                                                    )
                                                },
                                                onClick = {
                                                    onDismiss()
                                                    onAlbumAddToPlaylist(album.id)
                                                },
                                            )
                                        },
                                    )
                                }
                                if (rowAlbums.size < 2) Spacer(Modifier.weight(1f))
                            }
                        }
                    }

                    HistoryFacet.Artists -> {
                        val artistRows = recentArtists.chunked(2)
                        items(artistRows.size, key = { "artist_row_$it" }) { rowIndex ->
                            val rowArtists = artistRows[rowIndex]
                            Row(
                                modifier =
                                    Modifier
                                        .fillMaxWidth()
                                        .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
                                horizontalArrangement = Arrangement.spacedBy(Spacing.md),
                            ) {
                                rowArtists.forEach { artist ->
                                    val thisArtistSongs =
                                        artistSongs.filter { it.artist == artist.name }
                                    val playbackState =
                                        when {
                                            artist.name != currentArtistName ->
                                                LibraryPlaybackState.None
                                            isPlaying -> LibraryPlaybackState.Playing
                                            else -> LibraryPlaybackState.Paused
                                        }

                                    val subtitle =
                                        pluralStringResource(
                                            R.plurals.song_count_label,
                                            artist.songCount,
                                            artist.songCount,
                                        ) +
                                            stringResource(R.string.song_separator) +
                                            pluralStringResource(
                                                R.plurals.album_count_label,
                                                artist.albumCount,
                                                artist.albumCount,
                                            )

                                    LibraryTile(
                                        name = artist.name,
                                        subtitle = subtitle,
                                        coverUri = artist.artUri,
                                        playbackState = playbackState,
                                        onPlayPause = { onArtistPlayPause(artist.name) },
                                        onClick = { onArtistClick(artist.name) },
                                        modifier = Modifier.weight(1f),
                                        menuContent = { onDismiss ->
                                            listOf(
                                                R.string.artist_menu_play_all to
                                                    { onSongClick(thisArtistSongs, 0) },
                                                R.string.artist_menu_shuffle to
                                                    { onSongClick(thisArtistSongs.shuffled(), 0) },
                                                R.string.artist_menu_add_to_playlist to
                                                    {
                                                        onAddToPlaylist(
                                                            thisArtistSongs.map { it.id },
                                                        )
                                                    },
                                                R.string.artist_menu_go_to_artist to
                                                    { onArtistClick(artist.name) },
                                            ).forEach { (labelRes, action) ->
                                                DropdownMenuItem(
                                                    text = { Text(stringResource(labelRes)) },
                                                    onClick = {
                                                        onDismiss()
                                                        action()
                                                    },
                                                )
                                            }
                                        },
                                    )
                                }
                                if (rowArtists.size < 2) Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun HistoryTabScreenPreview() {
    val songs =
        listOf(
            Song(
                id = 1,
                title = "Bohemian Rhapsody",
                artist = "Queen",
                albumArtist = "Queen",
                album = "A Night at the Opera",
                albumId = 1,
                duration = 355000,
                trackNumber = 1,
                year = 1975,
                dateAdded = 0,
                contentUri = null,
                albumArtUri = null,
            ),
            Song(
                id = 2,
                title = "Enter Sandman",
                artist = "Metallica",
                albumArtist = "Metallica",
                album = "Metallica",
                albumId = 2,
                duration = 331000,
                trackNumber = 1,
                year = 1991,
                dateAdded = 0,
                contentUri = null,
                albumArtUri = null,
            ),
        )
    SyncPlayerTheme(darkTheme = true) {
        HistoryTabScreenContent(
            recentSongs = songs,
            recentAlbums = emptyList(),
            recentArtists = emptyList(),
            currentSongId = 2L,
            currentAlbumId = null,
            currentArtistName = null,
            isPlaying = true,
            onSongClick = { _, _ -> },
            onAlbumClick = { _, _ -> },
            onAlbumPlayPause = {},
            onAlbumAddToQueue = {},
            onAlbumAddToPlaylist = {},
            onArtistClick = {},
            onArtistPlayPause = {},
            onPlayNext = {},
            onAddToQueue = {},
            onAddToPlaylist = {},
        )
    }
}
