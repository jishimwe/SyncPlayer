package com.jpishimwe.syncplayer.ui.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.home.tabs.AlbumsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.ArtistsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.FavoriteTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.HistoryTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.PlaylistsTabScreen
import com.jpishimwe.syncplayer.ui.home.tabs.SongsTabScreen
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.playlists.PlaylistViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryCounts
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.MetadataViewModel
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.util.PermissionHandler
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun HomeScreen(
    selectedTab: LibraryTab,
    onSelectedTabChanged: (LibraryTab) -> Unit,
    onNavigateToNowPlaying: () -> Unit,
    onNavigateToAlbumDetail: (Long, String) -> Unit,
    onNavigateToArtistDetail: (String) -> Unit,
    onNavigateToPlaylistDetail: (Long, String) -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    libraryViewModel: LibraryViewModel = activityViewModel(),
    metadataViewModel: MetadataViewModel = activityViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
    playlistViewModel: PlaylistViewModel = activityViewModel(),
) {
    PermissionHandler {
        val libraryUiState by libraryViewModel.uiState.collectAsStateWithLifecycle()
        val metadataUiState by metadataViewModel.uiState.collectAsStateWithLifecycle()
        val playerUiState by playerViewModel.uiState.collectAsStateWithLifecycle()
        val sortOrder by libraryViewModel.sortOrder.collectAsStateWithLifecycle()
        val albumSortOrder by libraryViewModel.albumSortOrder.collectAsStateWithLifecycle()
        val artistSortOrder by libraryViewModel.artistSortOrder.collectAsStateWithLifecycle()
        val favoriteSortOrder by metadataViewModel.favoriteSortOrder.collectAsStateWithLifecycle()
        val isRefreshing by libraryViewModel.isRefreshing.collectAsStateWithLifecycle()
        val searchQueries by libraryViewModel.searchQueries.collectAsStateWithLifecycle()
        val totalCounts by libraryViewModel.totalCounts.collectAsStateWithLifecycle()

        val scope = rememberCoroutineScope()

        LaunchedEffect(Unit) {
            libraryViewModel.refreshLibrary()
        }

        val lifeCycleOwner = LocalLifecycleOwner.current
        DisposableEffect(lifeCycleOwner) {
            val observer =
                LifecycleEventObserver { _, event ->
                    if (event == Lifecycle.Event.ON_RESUME) {
                        libraryViewModel.onAppResumed()
                    }
                }
            lifeCycleOwner.lifecycle.addObserver(observer)
            onDispose { lifeCycleOwner.lifecycle.removeObserver(observer) }
        }

        Column {
            HomeScreenContent(
                selectedTab = selectedTab,
                onSelectedTabChanged = onSelectedTabChanged,
                libraryUiState = libraryUiState,
                metadataUiState = metadataUiState,
                playerUiState = playerUiState,
                sortOrder = sortOrder,
                onSortOrderChanged = libraryViewModel::onSortOrder,
                albumSortOrder = albumSortOrder,
                onAlbumSortOrderChanged = libraryViewModel::onAlbumSortOrder,
                artistSortOrder = artistSortOrder,
                onArtistSortOrderChanged = libraryViewModel::onArtistSortOrder,
                favoriteSortOrder = favoriteSortOrder,
                onFavoriteSortOrderChanged = metadataViewModel::onFavoriteSortOrder,
                searchQueries = searchQueries,
                onSearchQueryChanged = libraryViewModel::onSearchQueryChanged,
                totalCounts = totalCounts,
                onRetry = libraryViewModel::refreshLibrary,
                onSongClick = { songs, index ->
                    playerViewModel.onEvent(PlayerEvent.PlaySongs(songs, index))
                },
                onShufflePlay = { songs ->
                    playerViewModel.onEvent(PlayerEvent.ShuffleSongs(songs))
                },
                onAlbumClick = { albumId, albumName ->
                    onNavigateToAlbumDetail(albumId, albumName)
                },
                onArtistClick = { artistName ->
                    onNavigateToArtistDetail(artistName)
                },
                onPlaylistClick = { playlistId, playlistName ->
                    onNavigateToPlaylistDetail(playlistId, playlistName)
                },
                onPlayPlaylist = { playlistId, _ ->
                    if (playlistId == playerUiState.currentPlaylistId) {
                        playerViewModel.onEvent(PlayerEvent.PlayPause)
                    } else {
                        scope.launch {
                            val songs = playlistViewModel.getSongsForPlaylist(playlistId).first()
                            if (songs.isNotEmpty()) {
                                playerViewModel.onEvent(PlayerEvent.PlayPlaylist(songs, playlistId))
                            }
                        }
                    }
                },
                onPlayNext = { playerViewModel.onEvent(PlayerEvent.PlayNext(it)) },
                onAddToQueue = { playerViewModel.onEvent(PlayerEvent.AddToQueue(it)) },
                onPlayNow = { playerViewModel.onEvent(PlayerEvent.PlaySongs(listOf(it), 0)) },
                onAddToPlaylist = onAddToPlaylist,
                onArtistPlayPause = { artistName ->
                    if (playerViewModel.uiState.value.currentSong
                            ?.artist == artistName
                    ) {
                        playerViewModel.onEvent(PlayerEvent.PlayPause)
                    } else {
                        val songs =
                            (libraryUiState as? LibraryUiState.Loaded)
                                ?.songs
                                ?.filter { it.artist == artistName }
                                .orEmpty()
                        if (songs.isNotEmpty()) {
                            playerViewModel.onEvent(
                                PlayerEvent.PlaySongs(songs, 0),
                            )
                        }
                    }
                },
                onAlbumPlayPause = { albumId ->
                    if (playerViewModel.uiState.value.currentSong
                            ?.albumId == albumId
                    ) {
                        playerViewModel.onEvent(PlayerEvent.PlayPause)
                    } else {
                        val songs =
                            (libraryUiState as? LibraryUiState.Loaded)
                                ?.songs
                                ?.filter { it.albumId == albumId }
                                ?.sortedBy { it.trackNumber }
                                .orEmpty()
                        if (songs.isNotEmpty()) {
                            playerViewModel.onEvent(
                                PlayerEvent.PlaySongs(songs, 0),
                            )
                        }
                    }
                },
                onAlbumAddToQueue = { albumId ->
                    val songs =
                        (libraryUiState as? LibraryUiState.Loaded)
                            ?.songs
                            ?.filter { it.albumId == albumId }
                            ?.sortedBy { it.trackNumber }
                            .orEmpty()
                    if (songs.isNotEmpty()) {
                        playerViewModel.onEvent(PlayerEvent.AddSongsToQueue(songs))
                    }
                },
                onAlbumAddToPlaylist = { albumId ->
                    val songIds =
                        (libraryUiState as? LibraryUiState.Loaded)
                            ?.songs
                            ?.filter { it.albumId == albumId }
                            ?.map { it.id }
                            .orEmpty()
                    if (songIds.isNotEmpty()) onAddToPlaylist(songIds)
                },
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = modifier,
            )
        }
    }
}

@Composable
fun HomeScreenContent(
    selectedTab: LibraryTab,
    onSelectedTabChanged: (LibraryTab) -> Unit,
    libraryUiState: LibraryUiState,
    metadataUiState: MetadataUiState,
    playerUiState: PlayerUiState,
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
    onRetry: () -> Unit,
    onSongClick: (songs: List<Song>, index: Int) -> Unit,
    onShufflePlay: (songs: List<Song>) -> Unit = {},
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
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
    modifier: Modifier = Modifier,
) {
    val tab = LibraryTab.entries
    val pagerState =
        rememberPagerState(
            tab.indexOf(selectedTab),
            pageCount = { tab.size },
        )

    // Pager swipe → update selected tab in NavGraph
    // Use targetPage, not settledPage or currentPage: targetPage fires when the user intends to
    // navigate (on swipe/tap), while currentPage changes mid-animation and settledPage delays
    // until animation finishes. For tab sync, immediacy matters; for the hero animation below (see
    // line 463), settledPage is correct because the cover flip must not animate behind other tabs.
    LaunchedEffect(pagerState) {
        snapshotFlow { pagerState.targetPage }.collect { page ->
            onSelectedTabChanged(tab[page])
        }
    }

    // Tab tap → scroll pager to match
    LaunchedEffect(selectedTab) {
        val targetPage = tab.indexOf(selectedTab)
        if (pagerState.currentPage != targetPage) {
            pagerState.animateScrollToPage(targetPage)
        }
    }

    Column(
        modifier = modifier.fillMaxSize(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        when {
            libraryUiState is LibraryUiState.Loading -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }

            libraryUiState is LibraryUiState.Error -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(libraryUiState.message)
                        Button(onClick = onRetry) {
                            Text(stringResource(R.string.button_retry))
                        }
                    }
                }
            }

            metadataUiState is MetadataUiState.Error -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        Text(metadataUiState.message)
                        Button(onClick = onRetry) {
                            Text(stringResource(R.string.button_retry))
                        }
                    }
                }
            }

            libraryUiState is LibraryUiState.Loaded &&
                metadataUiState is MetadataUiState.Loaded -> {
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
                                // The hero's cover-flip must never animate while another library
                                // tab is on screen -- settledPage (not currentPage, which passes
                                // through intermediate pages mid-swipe, see this file's own
                                // comment above) is the pager's own "this page is actually the
                                // one showing" signal.
                                isActivePage = pagerState.settledPage == page,
                            )
                        }
                    }
                }
            }

            // Library is Loaded but metadata is still Loading -- the normal first frames after a
            // scan. Without this branch nothing matched and the screen rendered blank (#69).
            else -> {
                Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator()
                }
            }
        }
    }
}
