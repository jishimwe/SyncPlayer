package com.jpishimwe.syncplayer.ui.home

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.pager.PagerState
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.playlists.PlaylistViewModel
import com.jpishimwe.syncplayer.ui.shared.LibraryUiState
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.shared.MetadataUiState
import com.jpishimwe.syncplayer.ui.shared.MetadataViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.util.PermissionHandler

@Composable
fun HomeScreen(
    tabPagerState: PagerState,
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

        val uiState =
            HomeUiState(
                libraryUiState = libraryUiState,
                metadataUiState = metadataUiState,
                playerUiState = playerUiState,
                sortOrders =
                    HomeSortOrders(
                        songs = sortOrder,
                        albums = albumSortOrder,
                        artists = artistSortOrder,
                        favorites = favoriteSortOrder,
                    ),
                searchQueries = searchQueries,
                totalCounts = totalCounts,
            )

        Column {
            HomeScreenContent(
                pagerState = tabPagerState,
                uiState = uiState,
                onEvent = { event ->
                    handleHomeEvent(
                        event = event,
                        scope = scope,
                        libraryUiState = libraryUiState,
                        playerUiState = playerUiState,
                        libraryViewModel = libraryViewModel,
                        metadataViewModel = metadataViewModel,
                        playerViewModel = playerViewModel,
                        playlistViewModel = playlistViewModel,
                        onNavigateToAlbumDetail = onNavigateToAlbumDetail,
                        onNavigateToArtistDetail = onNavigateToArtistDetail,
                        onNavigateToPlaylistDetail = onNavigateToPlaylistDetail,
                        onAddToPlaylist = onAddToPlaylist,
                    )
                },
                sharedTransitionScope = sharedTransitionScope,
                animatedVisibilityScope = animatedVisibilityScope,
                modifier = modifier,
            )
        }
    }
}

/**
 * [pagerState] is hoisted all the way to [com.jpishimwe.syncplayer.ui.navigation.NavGraph], which
 * owns it because the tab row that labels it is an overlay outside the NavHost. There is nothing to
 * reconcile here any more: the pager *is* which tab is showing, and both halves read it (#126,
 * #130). The default exists so a test can render one tab's content without standing up a NavGraph.
 */
@Composable
fun HomeScreenContent(
    uiState: HomeUiState,
    onEvent: (HomeEvent) -> Unit,
    modifier: Modifier = Modifier,
    pagerState: PagerState =
        rememberPagerState(
            initialPage = LibraryTab.SONGS.ordinal,
            pageCount = { LibraryTab.entries.size },
        ),
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val tab = LibraryTab.entries

    val libraryUiState = uiState.libraryUiState
    val metadataUiState = uiState.metadataUiState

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
                LoadErrorState(libraryUiState.message, onEvent)
            }

            metadataUiState is MetadataUiState.Error -> {
                LoadErrorState(metadataUiState.message, onEvent)
            }

            libraryUiState is LibraryUiState.Loaded &&
                metadataUiState is MetadataUiState.Loaded -> {
                HomeScreenPager(
                    tab = tab,
                    pagerState = pagerState,
                    libraryUiState = libraryUiState,
                    metadataUiState = metadataUiState,
                    playerUiState = uiState.playerUiState,
                    sortOrders = uiState.sortOrders,
                    searchQueries = uiState.searchQueries,
                    totalCounts = uiState.totalCounts,
                    onEvent = onEvent,
                    sharedTransitionScope = sharedTransitionScope,
                    animatedVisibilityScope = animatedVisibilityScope,
                )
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

@Composable
private fun LoadErrorState(
    message: String,
    onEvent: (HomeEvent) -> Unit,
) {
    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center,
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Text(message)
            Button(onClick = { onEvent(HomeEvent.Retry) }) {
                Text(stringResource(R.string.button_retry))
            }
        }
    }
}
