package com.jpishimwe.syncplayer.ui.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.jpishimwe.syncplayer.ui.home.tabs.AlbumsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.ArtistsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.FavoriteTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.HistoryTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.PlaylistsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.SongsTabScreen
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryCounts
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState

/**
 * The pager and its per-tab dispatch, split out of HomeScreenContent (issue #37) -- it was the
 * single largest piece of that composable. Takes the already-smart-cast `LibraryUiState.Loaded`
 * / `MetadataUiState.Loaded` (HomeScreenContent's own `when` branch guarantees both) rather than
 * re-checking them here, and translates the one [HomeEvent] handler into each tab's own focused
 * callbacks (issue #77).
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
    val currentAlbumId = playerUiState.currentSong?.albumId
    val currentArtistName = playerUiState.currentSong?.artist
    val isCurrentlyPlaying = playerUiState.playbackState == PlaybackState.PLAYING

    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        when (tab[page]) {
            LibraryTab.SONGS -> {
                SongsTabScreen(
                    libraryUiState = libraryUiState,
                    currentSongId = currentSongId,
                    sortOrder = sortOrders.songs,
                    onSortOrderChanged = {
                        onEvent(
                            HomeEvent.SortOrderChanged(LibraryTab.SONGS, it),
                        )
                    },
                    query = searchQueries[LibraryTab.SONGS].orEmpty(),
                    onQueryChange = { onEvent(HomeEvent.SearchQueryChanged(LibraryTab.SONGS, it)) },
                    onShufflePlay = { onEvent(HomeEvent.ShufflePlay(it)) },
                    totalCount = totalCounts.songCount,
                    onSongClick = { songs, index -> onEvent(HomeEvent.PlaySongs(songs, index)) },
                    onNavigateToArtist = { onEvent(HomeEvent.OpenArtist(it)) },
                    onNavigateToAlbum = { id, name -> onEvent(HomeEvent.OpenAlbum(id, name)) },
                    onPlayNext = { onEvent(HomeEvent.PlayNext(it)) },
                    onAddToQueue = { onEvent(HomeEvent.AddToQueue(it)) },
                    onPlayNow = { onEvent(HomeEvent.PlayNow(it)) },
                    onAddToPlaylist = { onEvent(HomeEvent.AddToPlaylist(it)) },
                )
            }

            LibraryTab.ALBUMS -> {
                AlbumsTabScreen(
                    libraryUiState = libraryUiState,
                    currentAlbumId = currentAlbumId,
                    isCurrentlyPlaying = isCurrentlyPlaying,
                    sortOrder = sortOrders.albums,
                    onSortOrderChanged = {
                        onEvent(
                            HomeEvent.SortOrderChanged(LibraryTab.ALBUMS, it),
                        )
                    },
                    query = searchQueries[LibraryTab.ALBUMS].orEmpty(),
                    onQueryChange = {
                        onEvent(
                            HomeEvent.SearchQueryChanged(LibraryTab.ALBUMS, it),
                        )
                    },
                    onShufflePlay = { onEvent(HomeEvent.ShufflePlay(it)) },
                    totalCount = totalCounts.albumCount,
                    onAlbumClick = { id, name -> onEvent(HomeEvent.OpenAlbum(id, name)) },
                    onPlaySongs = { songs, index -> onEvent(HomeEvent.PlaySongs(songs, index)) },
                    onAlbumPlayPause = { onEvent(HomeEvent.AlbumPlayPause(it)) },
                    onAlbumAddToQueue = { onEvent(HomeEvent.AlbumAddToQueue(it)) },
                    onAlbumAddToPlaylist = { onEvent(HomeEvent.AlbumAddToPlaylist(it)) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }

            LibraryTab.ARTISTS -> {
                ArtistsTabScreen(
                    libraryUiState = libraryUiState,
                    currentArtistName = currentArtistName,
                    isCurrentlyPlaying = isCurrentlyPlaying,
                    sortOrder = sortOrders.artists,
                    onSortOrderChanged = {
                        onEvent(
                            HomeEvent.SortOrderChanged(LibraryTab.ARTISTS, it),
                        )
                    },
                    query = searchQueries[LibraryTab.ARTISTS].orEmpty(),
                    onQueryChange = {
                        onEvent(
                            HomeEvent.SearchQueryChanged(LibraryTab.ARTISTS, it),
                        )
                    },
                    onShufflePlay = { onEvent(HomeEvent.ShufflePlay(it)) },
                    totalCount = totalCounts.artistCount,
                    onArtistClick = { onEvent(HomeEvent.OpenArtist(it)) },
                    onArtistPlayPause = { onEvent(HomeEvent.ArtistPlayPause(it)) },
                    onSongClick = { songs, index -> onEvent(HomeEvent.PlaySongs(songs, index)) },
                    onAddToPlaylist = { onEvent(HomeEvent.AddToPlaylist(it)) },
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }

            LibraryTab.FAVORITES -> {
                FavoriteTabScreen(
                    metadataUiState = metadataUiState,
                    currentSongId = currentSongId,
                    sortOrder = sortOrders.favorites,
                    onSortOrderChanged = {
                        onEvent(
                            HomeEvent.SortOrderChanged(LibraryTab.FAVORITES, it),
                        )
                    },
                    query = searchQueries[LibraryTab.FAVORITES].orEmpty(),
                    onQueryChange = {
                        onEvent(
                            HomeEvent.SearchQueryChanged(LibraryTab.FAVORITES, it),
                        )
                    },
                    onShufflePlay = { onEvent(HomeEvent.ShufflePlay(it)) },
                    onSongClick = { songs, index -> onEvent(HomeEvent.PlaySongs(songs, index)) },
                    onPlayNext = { onEvent(HomeEvent.PlayNext(it)) },
                    onAddToQueue = { onEvent(HomeEvent.AddToQueue(it)) },
                    onAddToPlaylist = { onEvent(HomeEvent.AddToPlaylist(it)) },
                    onNavigateToArtist = { onEvent(HomeEvent.OpenArtist(it)) },
                    onNavigateToAlbum = { id, name -> onEvent(HomeEvent.OpenAlbum(id, name)) },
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
                HistoryTabScreen(
                    metadataUiState = metadataUiState,
                    currentSongId = currentSongId,
                    currentAlbumId = currentAlbumId,
                    currentArtistName = currentArtistName,
                    isPlaying = isCurrentlyPlaying,
                    onSongClick = { songs, index -> onEvent(HomeEvent.PlaySongs(songs, index)) },
                    onShufflePlay = { onEvent(HomeEvent.ShufflePlay(it)) },
                    onAlbumClick = { id, name -> onEvent(HomeEvent.OpenAlbum(id, name)) },
                    onAlbumPlayPause = { onEvent(HomeEvent.AlbumPlayPause(it)) },
                    onAlbumAddToQueue = { onEvent(HomeEvent.AlbumAddToQueue(it)) },
                    onAlbumAddToPlaylist = { onEvent(HomeEvent.AlbumAddToPlaylist(it)) },
                    onArtistClick = { onEvent(HomeEvent.OpenArtist(it)) },
                    onArtistPlayPause = { onEvent(HomeEvent.ArtistPlayPause(it)) },
                    onPlayNext = { onEvent(HomeEvent.PlayNext(it)) },
                    onAddToQueue = { onEvent(HomeEvent.AddToQueue(it)) },
                    onAddToPlaylist = { onEvent(HomeEvent.AddToPlaylist(it)) },
                    // The hero's cover-flip must never animate while another library tab is on
                    // screen -- settledPage (not currentPage, which passes through intermediate
                    // pages mid-swipe, see HomeScreenContent's own comment) is the pager's own
                    // "this page is actually the one showing" signal.
                    isActivePage = pagerState.settledPage == page,
                )
            }
        }
    }
}
