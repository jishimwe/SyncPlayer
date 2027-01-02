package com.jpishimwe.syncplayer.ui.navigation

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.core.MutableTransitionState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.currentBackStackEntryAsState
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.PlaylistPickerSheet
import com.jpishimwe.syncplayer.ui.components.rememberMiniPlayerInset
import com.jpishimwe.syncplayer.ui.mergeartist.MergeArtistEvent
import com.jpishimwe.syncplayer.ui.mergeartist.MergeArtistSheet
import com.jpishimwe.syncplayer.ui.mergeartist.MergeArtistViewModel
import com.jpishimwe.syncplayer.ui.mergeartist.MergedSnackbar
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.player.rememberPlayerSheetState
import com.jpishimwe.syncplayer.ui.playlists.PlaylistEvent
import com.jpishimwe.syncplayer.ui.playlists.PlaylistUiState
import com.jpishimwe.syncplayer.ui.playlists.PlaylistViewModel
import com.jpishimwe.syncplayer.ui.rating.RateSongsSheet
import com.jpishimwe.syncplayer.ui.rating.RatedSnackbarEffect
import com.jpishimwe.syncplayer.ui.rating.SelectionRatingEvent
import com.jpishimwe.syncplayer.ui.rating.SelectionRatingViewModel
import com.jpishimwe.syncplayer.ui.selection.LocalSelectionModeHost
import com.jpishimwe.syncplayer.ui.selection.SelectionModeHost
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.songdetails.SongDetailsEvent
import com.jpishimwe.syncplayer.ui.songdetails.SongDetailsSheet
import com.jpishimwe.syncplayer.ui.songdetails.SongDetailsViewModel
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

@Composable
fun NavGraph(
    navController: NavHostController,
    modifier: Modifier = Modifier,
    openNowPlayingSignal: Int = 0,
    playerViewModel: PlayerViewModel = activityViewModel(),
    libraryViewModel: LibraryViewModel = activityViewModel(),
) {
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val currentRoute =
        navController
            .currentBackStackEntryAsState()
            .value
            ?.destination
            ?.route
    val isOnHomeScreen = currentRoute == Screen.Home.route

    val view = LocalView.current

    // One PagerState is the single source of truth for which library tab is showing, and it lives
    // here rather than inside HomeScreenContent for two reasons (#126, #130):
    //
    //  - The tab row is an overlay *outside* the NavHost while the pager is *inside* the Home
    //    destination. Holding one state each, they had to be reconciled by a pair of LaunchedEffects
    //    -- one of them a cancellable one-shot animateScrollToPage. Interrupt that animation (a
    //    filter-field focus change and the arriving IME insets do it) and the label had moved while
    //    the pager had not, with nothing left to restart it. One state cannot disagree with itself.
    //  - Hoisted out of the Home destination, the position is no longer anything the Home
    //    composition owns, so navigating to a detail screen and back cannot disturb it.
    //
    // The initial page is SONGS because that is the documented default; the persisted tab replaces
    // it below as soon as the DataStore read lands.
    val tabPagerState =
        rememberPagerState(
            initialPage = LibraryTab.SONGS.ordinal,
            pageCount = { LibraryTab.entries.size },
        )

    // Restore the persisted tab into the pager, and only *then* start persisting what the pager
    // settles on. The order is the whole point: snapshotFlow emits the moment it is collected, so a
    // collector started before the DataStore read had landed would write the pager's placeholder
    // page straight back over the tab being restored -- and, because SONGS is exactly that
    // placeholder, would land the user on Songs (#126).
    LaunchedEffect(tabPagerState) {
        val restored = libraryViewModel.selectedTab.filterNotNull().first()
        if (tabPagerState.currentPage != restored.ordinal) {
            tabPagerState.scrollToPage(restored.ordinal)
        }
        snapshotFlow { tabPagerState.settledPage }.collect { page ->
            libraryViewModel.selectTab(LibraryTab.entries[page])
        }
    }

    val libraryStatusViewModel: LibraryStatusViewModel = activityViewModel()
    val libraryStatus by libraryStatusViewModel.status.collectAsStateWithLifecycle()

    // --- Playlist picker state (shared across detail screens) ---
    val playlistViewModel: PlaylistViewModel = activityViewModel()
    val playlistUiState by playlistViewModel.uiState.collectAsStateWithLifecycle()
    var pendingSongIds by rememberSaveable { mutableStateOf<List<Long>?>(null) }

    val songDetailsViewModel: SongDetailsViewModel = activityViewModel()
    val selectionRatingViewModel: SelectionRatingViewModel = activityViewModel()
    val mergeArtistViewModel: MergeArtistViewModel = activityViewModel()

    // --- Undo snackbars (IX-04, #68) ---
    // The playlist-detail screen has no window of its own, so its Undo snackbar is hosted here at
    // the NavGraph scaffold level. (The queue sheet is a ModalBottomSheet and hosts its own -- a
    // host here would sit behind its scrim.)
    val context = LocalContext.current
    val playlistSnackbarHostState = remember { SnackbarHostState() }
    val songRemovalSignal by playlistViewModel.songRemovalSignal.collectAsStateWithLifecycle()
    val queueRemovalSignal by playerViewModel.queueRemovalSignal.collectAsStateWithLifecycle()

    LaunchedEffect(songRemovalSignal) {
        val signal = songRemovalSignal ?: return@LaunchedEffect
        val result =
            playlistSnackbarHostState.showSnackbar(
                message = context.getString(R.string.removed_snackbar, signal.title),
                actionLabel = context.getString(R.string.snackbar_undo),
                duration = SnackbarDuration.Short,
            )
        if (result == SnackbarResult.ActionPerformed) {
            playlistViewModel.onEvent(PlaylistEvent.UndoSongRemoval)
        }
        playlistViewModel.consumeSongRemovalSignal()
    }
    RatedSnackbarEffect(playlistSnackbarHostState)

    // --- Queue sheet, opened from the mini player's NEXT band ---
    // NowPlayingScreenContent keeps its own `showQueue` for the expanded player's up-next strip.
    // The two are separate on purpose and cannot both be open: the mini player is left out of the
    // tree entirely once the sheet passes half open, so the collapsed bar and the expanded screen
    // never offer the disclosure at the same time. Hoisting one state through NowPlayingScreen
    // would couple the sheet's lifetime to a screen the bar deliberately lives outside of.
    var showMiniQueue by rememberSaveable { mutableStateOf(false) }

    // Measured at runtime — no hardcoding. `lastOverlayHeightPx` holds the last non-zero
    // measurement so the NavHost's top inset can stay reserved through the overlay's fade-out
    // instead of collapsing to 0 on the frame the route flag flips (NAV-02, #66).
    var overlayHeightPx by remember { mutableIntStateOf(0) }
    var lastOverlayHeightPx by remember { mutableIntStateOf(0) }
    if (overlayHeightPx > 0) lastOverlayHeightPx = overlayHeightPx

    val selectionMode = remember { SelectionModeHost() }

    CompositionLocalProvider(LocalSelectionModeHost provides selectionMode) {
        BoxWithConstraints(
            modifier = modifier.fillMaxSize().background(color = MaterialTheme.colorScheme.surface),
        ) {
            val density = LocalDensity.current
            val screenHeightPx = with(density) { maxHeight.toPx() }
            val navBarBottom =
                WindowInsets.navigationBars
                    .asPaddingValues()
                    .calculateBottomPadding()
            val navBarBottomPx = with(density) { navBarBottom.toPx() }
            val miniPeekPx = with(density) { MiniPlayerPeek.toPx() } + navBarBottomPx
            val sheetState = rememberPlayerSheetState(screenHeightPx, miniPeekPx)
            val scope = rememberCoroutineScope()

            // Every sheet-drag delta and release is funnelled through this channel and drained by the
            // single long-lived collector below, instead of `scope.launch`-ing a fresh coroutine per
            // pointer event. PlayerSheetState.onDragDelta/onDragEnd suspend on the same Animatable;
            // concurrent coroutines calling them race with the internal animateTo and freeze the sheet
            // mid-travel (GST-02, #49). One collector applies events in arrival order, and an incoming
            // delta cancels an in-flight settle so a fresh grab during the snap animation still wins.
            val sheetDragEvents = remember { Channel<SheetDragEvent>(Channel.UNLIMITED) }
            LaunchedEffect(sheetState, sheetDragEvents) {
                var settleJob: Job? = null
                for (event in sheetDragEvents) {
                    when (event) {
                        is SheetDragEvent.Delta -> {
                            settleJob?.cancelAndJoin()
                            settleJob = null
                            sheetState.onDragDelta(event.deltaY)
                        }
                        is SheetDragEvent.End -> {
                            settleJob?.cancel()
                            settleJob = launch { sheetState.onDragEnd(event.velocityY) }
                        }
                    }
                }
            }

            // Overlay (status line + tab row) visibility, tracked through its fade so the NavHost's
            // top inset is held at the measured overlay height until the fade-out completes rather
            // than dropping to 0 the moment the route flag flips (NAV-02, #66).
            // Select mode replaces the overlay with its own header (list-row plan section 7).
            val sheetShown = sheetState.isShown(playerState, selectionMode)
            val overlayVisible = isOnHomeScreen && !sheetShown && !selectionMode.active
            val overlayTransition = remember { MutableTransitionState(overlayVisible) }
            overlayTransition.targetState = overlayVisible
            val reserveOverlaySpace =
                overlayTransition.currentState || overlayTransition.targetState
            val navHostTopPadding =
                with(density) {
                    (if (reserveOverlaySpace) lastOverlayHeightPx else 0).toDp()
                }

            // Flip status bar icon color at the 50% progress crossover.
            // Now Playing has a dark blurred background regardless of theme, so icons must be light.
            // On collapse, restore to the theme default.
            val activity = LocalActivity.current
            val darkTheme = isSystemInDarkTheme()
            LaunchedEffect(sheetState.isExpanded) {
                val window = activity?.window ?: return@LaunchedEffect
                WindowInsetsControllerCompat(window, view).isAppearanceLightStatusBars =
                    !sheetState.isExpanded &&
                    !darkTheme
            }

            // Expand helper used by all screens that have a "go to now playing" action.
            val expandNowPlaying: () -> Unit =
                remember(scope, sheetState) {
                    { scope.launch { sheetState.expand() } }
                }

            NowPlayingIntentEffect(
                signal = openNowPlayingSignal,
                playerState = playerState,
                sheetState = sheetState,
                selectionMode = selectionMode,
                onBeforeExpand = { showMiniQueue = false },
            )

            SharedTransitionLayout {
                NavHost(
                    navController = navController,
                    startDestination = Screen.Home.route,
                    enterTransition = { fadeIn(tween(MotionTokens.DURATION_MEDIUM_2)) },
                    exitTransition = { fadeOut(tween(MotionTokens.DURATION_SHORT_4)) },
                    popEnterTransition = { fadeIn(tween(MotionTokens.DURATION_MEDIUM_2)) },
                    popExitTransition = { fadeOut(tween(MotionTokens.DURATION_SHORT_4)) },
                    // Fix 1: no bottom padding here — each screen applies its own contentPadding
                    // to its lazy list so content can scroll behind the mini player.
                    // The caller's `modifier` is consumed once, on the root BoxWithConstraints; this
                    // NavHost only carries the measured top inset (NAV-02, #66).
                    modifier = Modifier.padding(top = navHostTopPadding),
                ) {
                    appDestinations(
                        navController = navController,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        tabPagerState = tabPagerState,
                        onNavigateToNowPlaying = expandNowPlaying,
                        onAddToPlaylist = { songIds -> pendingSongIds = songIds },
                        onShowDetails = {
                            songDetailsViewModel.onEvent(SongDetailsEvent.Show(it))
                        },
                        onRateSongs = {
                            selectionRatingViewModel.onEvent(SelectionRatingEvent.PickRating(it))
                        },
                        onMergeArtist = {
                            mergeArtistViewModel.onEvent(MergeArtistEvent.Open(it))
                        },
                        playerViewModel = playerViewModel,
                        libraryViewModel = libraryViewModel,
                    )
                }
            }

            // Overlay: title bar + tab row, measures itself and reports height.
            // Fades with the NavHost cross-fade (in = DURATION_MEDIUM_2, out = DURATION_SHORT_4) and
            // is hidden while the sheet is expanded.
            AnimatedVisibility(
                visibleState = overlayTransition,
                modifier = Modifier.align(Alignment.TopStart),
                enter = fadeIn(tween(MotionTokens.DURATION_MEDIUM_2)),
                exit = fadeOut(tween(MotionTokens.DURATION_SHORT_4)),
            ) {
                Column(
                    modifier = Modifier.onGloballyPositioned { overlayHeightPx = it.size.height },
                ) {
                    LibraryStatusLineContent(
                        status = libraryStatus,
                        onSettingsClicked = { navController.navigate(Screen.Settings.route) },
                    )
                    // The row is driven by the pager's continuous position, not a discrete "which tab"
                    // read off it -- currentPage + currentPageOffsetFraction moves smoothly through a
                    // swipe, a tap-triggered animateScrollToPage, or either one interrupted partway,
                    // so the row and the content can never end up stranded on different tabs (#130):
                    // there is no separately-derived target to fall out of sync with the pager it was
                    // read from. Read here, inside the overlay's content lambda, so this (necessarily
                    // per-frame, during a drag) invalidates only this Column and not all of NavGraph.
                    CustomTabRow(
                        tabPosition =
                            tabPagerState.currentPage + tabPagerState.currentPageOffsetFraction,
                        onSelectedTabChanged = {
                            scope.launch { tabPagerState.animateScrollToPage(it.ordinal) }
                        },
                    )
                }
            }

            // System back while sheet is expanded → collapse instead of nav pop
            BackHandler(enabled = sheetShown) {
                scope.launch { sheetState.collapse() }
            }

            // --- Player sheet panel (NowPlayingScreen, MiniPlayer overlay, queue sheet) ---
            PlayerSheetPanel(
                playerState = playerState,
                sheetState = sheetState,
                scope = scope,
                sheetDragEvents = sheetDragEvents,
                navBarBottom = navBarBottom,
                showMiniQueue = showMiniQueue,
                onOpenQueue = { showMiniQueue = true },
                onDismissQueue = { showMiniQueue = false },
                playerViewModel = playerViewModel,
                queueRemovalSignal = queueRemovalSignal,
                onAddToPlaylist = { songIds -> pendingSongIds = songIds },
                // The select-mode action bar takes the mini player's place, so it steps aside.
                hideMiniPlayer = selectionMode.active,
            )

            // --- Playlist picker bottom sheet (shared across detail screens) ---
            val playlists = (playlistUiState as? PlaylistUiState.Loaded)?.playlists ?: emptyList()
            pendingSongIds?.let { songIds ->
                PlaylistPickerSheet(
                    playlists = playlists,
                    onPlaylistSelected = { playlistId ->
                        playlistViewModel.onEvent(
                            PlaylistEvent.AddSongsToPlaylist(playlistId, songIds),
                        )
                        pendingSongIds = null
                    },
                    onCreatePlaylist = { name ->
                        playlistViewModel.onEvent(
                            PlaylistEvent.CreatePlaylistWithSongs(name, songIds),
                        )
                        pendingSongIds = null
                    },
                    onDismiss = { pendingSongIds = null },
                )
            }

            // After the panel above on purpose: opened from the queue sheet, these must be the later
            // window, on top of it, and still be so when both are rebuilt by a rotation.
            SongDetailsSheet()
            RateSongsSheet()
            MergeArtistSheet()

            MergedSnackbar(
                modifier =
                    Modifier
                        .align(Alignment.BottomCenter)
                        .padding(
                            bottom =
                                rememberMiniPlayerInset(
                                    isPlayerVisible = playerState.currentSong != null,
                                    isSelecting = selectionMode.active,
                                ),
                        ),
            )
            SnackbarHost(
                hostState = playlistSnackbarHostState,
                // Clear of a three-button navigation bar, which would otherwise cover Undo.
                modifier = Modifier.align(Alignment.BottomCenter).navigationBarsPadding(),
            )
        }
    }
}
