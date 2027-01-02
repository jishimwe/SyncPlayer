package com.jpishimwe.syncplayer.ui.home

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.albumKey
import com.jpishimwe.syncplayer.ui.components.SelectionHeader
import com.jpishimwe.syncplayer.ui.components.SongBatchActions
import com.jpishimwe.syncplayer.ui.components.SongSelectionBar
import com.jpishimwe.syncplayer.ui.home.tabs.AlbumsTabScreenContent
import com.jpishimwe.syncplayer.ui.home.tabs.ArtistsTabScreenContent
import com.jpishimwe.syncplayer.ui.home.tabs.FavoriteTabScreenContent
import com.jpishimwe.syncplayer.ui.home.tabs.HistoryTabScreenContent
import com.jpishimwe.syncplayer.ui.home.tabs.PlaylistsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.SongsTabScreenContent
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.selection.ReportSelecting
import com.jpishimwe.syncplayer.ui.selection.rememberSelectionState
import com.jpishimwe.syncplayer.ui.shared.LibraryCounts
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.util.matchesFilter

/**
 * The pager and its per-tab dispatch, split out of HomeScreenContent (issue #37) -- it was the
 * single largest piece of that composable. Takes the already-smart-cast `LibraryUiState.Loaded`
 * / `MetadataUiState.Loaded` (HomeScreenContent's own `when` branch guarantees both), unwraps
 * each tab's domain lists out of them, and adapts the one [HomeEvent] handler to the focused
 * callback shapes the pure `*TabScreenContent` composables expect (issue #77). Only
 * `PlaylistsTabScreen` keeps a `*TabScreen` wrapper -- it owns a `PlaylistViewModel`.
 */
@Composable
internal fun HomeScreenPager(
    tab: List<LibraryTab>,
    pagerState: PagerState,
    libraryUiState: LibraryUiState.Loaded,
    metadataUiState: MetadataUiState.Loaded,
    playerUiState: PlayerUiState,
    sortOrders: HomeSortOrders,
    searchQueries: Map<LibraryTab, String>,
    totalCounts: LibraryCounts,
    onEvent: (HomeEvent) -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    val currentSongId = playerUiState.currentSong?.id
    val currentAlbumKey = playerUiState.currentSong?.albumKey
    val currentArtists =
        remember(playerUiState.currentSong?.artist, playerUiState.currentSong?.albumArtist) {
            playerUiState.currentSong.artistTiles()
        }
    val isCurrentlyPlaying = playerUiState.playbackState == PlaybackState.PLAYING

    // One [onEvent] handler, adapted once to the focused callback shapes every tab expects.
    val onSongs: (List<Song>, Int) -> Unit = { s, i -> onEvent(HomeEvent.PlaySongs(s, i)) }
    val onShuffle: (List<Song>) -> Unit = { onEvent(HomeEvent.ShufflePlay(it)) }
    val onArtist: (String) -> Unit = { onEvent(HomeEvent.OpenArtist(it)) }
    val onAlbum: (AlbumKey) -> Unit = { onEvent(HomeEvent.OpenAlbum(it)) }
    val onPlayNext: (Song) -> Unit = { onEvent(HomeEvent.PlayNext(it)) }
    val onAddToQueue: (Song) -> Unit = { onEvent(HomeEvent.AddToQueue(it)) }
    val onAddToPlaylist: (List<Long>) -> Unit = { onEvent(HomeEvent.AddToPlaylist(it)) }
    val onShowDetails: (Long) -> Unit = { onEvent(HomeEvent.ShowDetails(it)) }
    val onAlbumPlayPause: (AlbumKey) -> Unit = { onEvent(HomeEvent.AlbumPlayPause(it)) }
    val onAlbumAddToQueue: (AlbumKey) -> Unit = { onEvent(HomeEvent.AlbumAddToQueue(it)) }
    val onAlbumAddToPlaylist: (AlbumKey) -> Unit = { onEvent(HomeEvent.AlbumAddToPlaylist(it)) }
    val onArtistPlayPause: (String) -> Unit = { onEvent(HomeEvent.ArtistPlayPause(it)) }

    fun sortChanged(forTab: LibraryTab): (SortOrder) -> Unit =
        { onEvent(HomeEvent.SortOrderChanged(forTab, it)) }

    fun queryChanged(forTab: LibraryTab): (String) -> Unit =
        { onEvent(HomeEvent.SearchQueryChanged(forTab, it)) }

    fun queryFor(forTab: LibraryTab) = searchQueries[forTab].orEmpty()

    // One selection for the three song lists: the pager is locked while selecting, so only one tab
    // can hold ticks (plan: implementation sketch).
    val selection = rememberSelectionState<Long>()
    val selecting = selection.isActive
    ReportSelecting(selecting, onExit = selection::clear)
    BackHandler(enabled = selecting) { selection.clear() }

    val activeTab = tab[pagerState.currentPage]
    val favoritesQuery = queryFor(LibraryTab.FAVORITES)
    val visibleSongs =
        remember(activeTab, libraryUiState.songs, metadataUiState, favoritesQuery) {
            when (activeTab) {
                LibraryTab.SONGS -> libraryUiState.songs
                LibraryTab.FAVORITES ->
                    metadataUiState.favorites.filter { it.matchesFilter(favoritesQuery) }
                LibraryTab.HISTORY -> metadataUiState.recentlyPlayed
                else -> emptyList()
            }
        }

    // The list's order, not the order rows were ticked in (plan section 7).
    fun selectedSongs(): List<Song> = visibleSongs.filter { selection.isSelected(it.id) }

    Column(modifier = Modifier.fillMaxSize()) {
        if (selecting) {
            SelectionHeader(
                count = selection.count,
                onClose = selection::clear,
                onSelectAll = { selection.selectAll(visibleSongs.map { it.id }) },
            )
        }
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !selecting,
            modifier = Modifier.fillMaxWidth().weight(1f),
        ) { page ->
            when (tab[page]) {
                LibraryTab.SONGS -> {
                    SongsTabScreenContent(
                        songs = libraryUiState.songs,
                        currentSongId = currentSongId,
                        sortOrder = sortOrders.songs,
                        onSortOrderChanged = sortChanged(LibraryTab.SONGS),
                        query = queryFor(LibraryTab.SONGS),
                        onQueryChange = queryChanged(LibraryTab.SONGS),
                        onShufflePlay = onShuffle,
                        totalCount = totalCounts.songCount,
                        onSongClick = onSongs,
                        onNavigateToArtist = onArtist,
                        onNavigateToAlbum = onAlbum,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onAddToPlaylist = onAddToPlaylist,
                        onShowDetails = onShowDetails,
                        selection = selection,
                    )
                }

                LibraryTab.ALBUMS -> {
                    AlbumsTabScreenContent(
                        albums = libraryUiState.albums,
                        allSongs = libraryUiState.allSongs,
                        currentAlbumKey = currentAlbumKey,
                        isCurrentlyPlaying = isCurrentlyPlaying,
                        sortOrder = sortOrders.albums,
                        onSortOrderChanged = sortChanged(LibraryTab.ALBUMS),
                        query = queryFor(LibraryTab.ALBUMS),
                        onQueryChange = queryChanged(LibraryTab.ALBUMS),
                        onShufflePlay = onShuffle,
                        totalCount = totalCounts.albumCount,
                        onAlbumClick = onAlbum,
                        onAlbumPlayPause = onAlbumPlayPause,
                        onAlbumAddToQueue = onAlbumAddToQueue,
                        onAlbumAddToPlaylist = onAlbumAddToPlaylist,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }

                LibraryTab.ARTISTS -> {
                    ArtistsTabScreenContent(
                        artists = libraryUiState.artists,
                        allSongs = libraryUiState.allSongs,
                        songsByArtist = libraryUiState.songsByArtist,
                        currentArtists = currentArtists,
                        isCurrentlyPlaying = isCurrentlyPlaying,
                        sortOrder = sortOrders.artists,
                        onSortOrderChanged = sortChanged(LibraryTab.ARTISTS),
                        query = queryFor(LibraryTab.ARTISTS),
                        onQueryChange = queryChanged(LibraryTab.ARTISTS),
                        onShufflePlay = onShuffle,
                        totalCount = totalCounts.artistCount,
                        onArtistClick = onArtist,
                        onArtistPlayPause = onArtistPlayPause,
                        onSongClick = onSongs,
                        onAddToPlaylist = onAddToPlaylist,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }

                LibraryTab.FAVORITES -> {
                    FavoriteTabScreenContent(
                        favorites = metadataUiState.favorites,
                        currentSongId = currentSongId,
                        sortOrder = sortOrders.favorites,
                        onSortOrderChanged = sortChanged(LibraryTab.FAVORITES),
                        query = queryFor(LibraryTab.FAVORITES),
                        onQueryChange = queryChanged(LibraryTab.FAVORITES),
                        onShufflePlay = onShuffle,
                        onSongClick = onSongs,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onAddToPlaylist = onAddToPlaylist,
                        onShowDetails = onShowDetails,
                        onNavigateToArtist = onArtist,
                        onNavigateToAlbum = onAlbum,
                        selection = selection,
                    )
                }

                LibraryTab.PLAYLISTS -> {
                    PlaylistsTabScreen(
                        onPlaylistClick = { id, name -> onEvent(HomeEvent.OpenPlaylist(id, name)) },
                        onPlayPlaylist = { id, _ -> onEvent(HomeEvent.PlayPlaylist(id)) },
                        currentPlaylistId = playerUiState.currentPlaylistId,
                        isPlaying = isCurrentlyPlaying,
                        sharedTransitionScope = sharedTransitionScope,
                        animatedVisibilityScope = animatedVisibilityScope,
                    )
                }

                LibraryTab.HISTORY -> {
                    HistoryTabScreenContent(
                        recentSongs = metadataUiState.recentlyPlayed,
                        recentAlbums = metadataUiState.recentlyPlayedAlbums,
                        recentArtists = metadataUiState.recentlyPlayedArtists,
                        currentSongId = currentSongId,
                        currentAlbumKey = currentAlbumKey,
                        currentArtists = currentArtists,
                        isPlaying = isCurrentlyPlaying,
                        onSongClick = onSongs,
                        onShufflePlay = onShuffle,
                        onAlbumClick = onAlbum,
                        onAlbumPlayPause = onAlbumPlayPause,
                        onAlbumAddToQueue = onAlbumAddToQueue,
                        onAlbumAddToPlaylist = onAlbumAddToPlaylist,
                        onArtistClick = onArtist,
                        onArtistPlayPause = onArtistPlayPause,
                        onPlayNext = onPlayNext,
                        onAddToQueue = onAddToQueue,
                        onAddToPlaylist = onAddToPlaylist,
                        onShowDetails = onShowDetails,
                        // The hero's cover-flip must never animate while another library tab is on
                        // screen -- settledPage (not currentPage, which passes through intermediate
                        // pages mid-swipe, see HomeScreenContent's own comment) is the pager's own
                        // "this page is actually the one showing" signal.
                        isActivePage = pagerState.settledPage == page,
                        selection = selection,
                    )
                }
            }
        }
        if (selecting) {
            SongSelectionBar(
                actions =
                    SongBatchActions(
                        onPlay = { onSongs(it, 0) },
                        onPlayNext = { onEvent(HomeEvent.PlayNextSongs(it)) },
                        onAddToQueue = { onEvent(HomeEvent.AddSongsToQueue(it)) },
                        onAddToPlaylist = onAddToPlaylist,
                        onRate = { onEvent(HomeEvent.RateSongs(it)) },
                    ),
                selected = ::selectedSongs,
                onDone = selection::clear,
            )
        }
    }
}
