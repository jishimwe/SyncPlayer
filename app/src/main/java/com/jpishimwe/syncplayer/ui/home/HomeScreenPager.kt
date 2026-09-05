package com.jpishimwe.syncplayer.ui.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.PagerState
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.home.tabs.AlbumsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.ArtistsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.FavoriteTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.HistoryTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.PlaylistsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.SongsTabScreen
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryCounts
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.SortOrder

/**
 * The pager and its per-tab dispatch, split out of HomeScreenContent (issue #37) -- it was the
 * single largest piece of that composable. Takes the already-smart-cast `LibraryUiState.Loaded`
 * / `MetadataUiState.Loaded` (HomeScreenContent's own `when` branch guarantees both) rather than
 * re-checking them here.
 */
@Composable
internal fun HomeScreenPager(
    tab: List<LibraryTab>,
    pagerState: PagerState,
    libraryUiState: LibraryUiState.Loaded,
    metadataUiState: MetadataUiState.Loaded,
    playerUiState: PlayerUiState,
    currentSongId: Long?,
    currentAlbumId: Long?,
    currentArtistName: String?,
    isCurrentlyPlaying: Boolean,
    sortOrder: SortOrder,
    onSortOrderChanged: (SortOrder) -> Unit,
    albumSortOrder: SortOrder,
    onAlbumSortOrderChanged: (SortOrder) -> Unit,
    artistSortOrder: SortOrder,
    onArtistSortOrderChanged: (SortOrder) -> Unit,
    favoriteSortOrder: SortOrder,
    onFavoriteSortOrderChanged: (SortOrder) -> Unit,
    searchQueries: Map<LibraryTab, String>,
    onSearchQueryChanged: (tab: LibraryTab, query: String) -> Unit,
    totalCounts: LibraryCounts,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit,
    onAlbumClick: (Long, String) -> Unit,
    onArtistClick: (String) -> Unit,
    onPlaylistClick: (Long, String) -> Unit,
    onPlayPlaylist: (Long, String) -> Unit,
    onPlayNext: (Song) -> Unit,
    onAddToQueue: (Song) -> Unit,
    onPlayNow: (Song) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    onArtistPlayPause: (artistName: String) -> Unit,
    onAlbumPlayPause: (albumId: Long) -> Unit,
    onAlbumAddToQueue: (albumId: Long) -> Unit,
    onAlbumAddToPlaylist: (albumId: Long) -> Unit,
    sharedTransitionScope: SharedTransitionScope?,
    animatedVisibilityScope: AnimatedVisibilityScope?,
) {
    HorizontalPager(
        state = pagerState,
        modifier = Modifier.fillMaxSize(),
    ) { page ->
        when (tab[page]) {
            LibraryTab.SONGS -> {
                SongsTabScreen(
                    libraryUiState = libraryUiState,
                    currentSongId = currentSongId,
                    sortOrder = sortOrder,
                    onSortOrderChanged = onSortOrderChanged,
                    query = searchQueries[LibraryTab.SONGS].orEmpty(),
                    onQueryChange = { onSearchQueryChanged(LibraryTab.SONGS, it) },
                    onShufflePlay = onShufflePlay,
                    totalCount = totalCounts.songCount,
                    onSongClick = onSongClick,
                    onNavigateToArtist = onArtistClick,
                    onNavigateToAlbum = onAlbumClick,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onPlayNow = onPlayNow,
                    onAddToPlaylist = onAddToPlaylist,
                )
            }

            LibraryTab.ALBUMS -> {
                AlbumsTabScreen(
                    libraryUiState = libraryUiState,
                    currentAlbumId = currentAlbumId,
                    isCurrentlyPlaying = isCurrentlyPlaying,
                    sortOrder = albumSortOrder,
                    onSortOrderChanged = onAlbumSortOrderChanged,
                    query = searchQueries[LibraryTab.ALBUMS].orEmpty(),
                    onQueryChange = { onSearchQueryChanged(LibraryTab.ALBUMS, it) },
                    onShufflePlay = onShufflePlay,
                    totalCount = totalCounts.albumCount,
                    onAlbumClick = onAlbumClick,
                    onPlaySongs = onSongClick,
                    onAlbumPlayPause = onAlbumPlayPause,
                    onAlbumAddToQueue = onAlbumAddToQueue,
                    onAlbumAddToPlaylist = onAlbumAddToPlaylist,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }

            LibraryTab.ARTISTS -> {
                ArtistsTabScreen(
                    libraryUiState = libraryUiState,
                    currentArtistName = currentArtistName,
                    isCurrentlyPlaying = isCurrentlyPlaying,
                    sortOrder = artistSortOrder,
                    onSortOrderChanged = onArtistSortOrderChanged,
                    query = searchQueries[LibraryTab.ARTISTS].orEmpty(),
                    onQueryChange = { onSearchQueryChanged(LibraryTab.ARTISTS, it) },
                    onShufflePlay = onShufflePlay,
                    totalCount = totalCounts.artistCount,
                    onArtistClick = onArtistClick,
                    onArtistPlayPause = onArtistPlayPause,
                    onSongClick = onSongClick,
                    onAddToPlaylist = onAddToPlaylist,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
            }

            LibraryTab.FAVORITES -> {
                FavoriteTabScreen(
                    metadataUiState = metadataUiState,
                    currentSongId = currentSongId,
                    sortOrder = favoriteSortOrder,
                    onSortOrderChanged = onFavoriteSortOrderChanged,
                    query = searchQueries[LibraryTab.FAVORITES].orEmpty(),
                    onQueryChange = { onSearchQueryChanged(LibraryTab.FAVORITES, it) },
                    onShufflePlay = onShufflePlay,
                    onSongClick = onSongClick,
                    onPlayNext = onPlayNext,
                    onAddToQueue = onAddToQueue,
                    onAddToPlaylist = onAddToPlaylist,
                    onNavigateToArtist = onArtistClick,
                    onNavigateToAlbum = onAlbumClick,
                )
            }

            LibraryTab.PLAYLISTS -> {
                PlaylistsTabScreen(
                    onPlaylistClick = onPlaylistClick,
                    onPlayPlaylist = onPlayPlaylist,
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
