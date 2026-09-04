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
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.navArgument
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.albumdetail.AlbumDetailScreen
import com.jpishimwe.syncplayer.ui.artistdetail.ArtistDetailScreen
import com.jpishimwe.syncplayer.ui.components.MiniPlayer
import com.jpishimwe.syncplayer.ui.components.MiniPlayerPeek
import com.jpishimwe.syncplayer.ui.components.PlaylistPickerSheet
import com.jpishimwe.syncplayer.ui.components.QueueSheet
import com.jpishimwe.syncplayer.ui.home.HomeScreen
import com.jpishimwe.syncplayer.ui.player.NowPlayingScreen
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.player.rememberPlayerSheetState
import com.jpishimwe.syncplayer.ui.playlists.PlaylistDetailScreen
import com.jpishimwe.syncplayer.ui.playlists.PlaylistEvent
import com.jpishimwe.syncplayer.ui.playlists.PlaylistUiState
import com.jpishimwe.syncplayer.ui.playlists.PlaylistViewModel
import com.jpishimwe.syncplayer.ui.settings.SettingsScreen
import com.jpishimwe.syncplayer.ui.shared.LibraryViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import kotlinx.coroutines.Job
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.math.abs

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

    val selectedTab by libraryViewModel.selectedTab.collectAsStateWithLifecycle()

    val libraryStatusViewModel: LibraryStatusViewModel = activityViewModel()
    val libraryStatus by libraryStatusViewModel.status.collectAsStateWithLifecycle()

    // --- Playlist picker state (shared across detail screens) ---
    val playlistViewModel: PlaylistViewModel = activityViewModel()
    val playlistUiState by playlistViewModel.uiState.collectAsStateWithLifecycle()
    var pendingSongIds by rememberSaveable { mutableStateOf<List<Long>?>(null) }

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

    BoxWithConstraints(
        modifier = modifier.fillMaxSize().background(color = MaterialTheme.colorScheme.surface),
    ) {
        val density = LocalDensity.current
        val screenHeightPx = with(density) { maxHeight.toPx() }
        val navBarBottom = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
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
        val overlayVisible = isOnHomeScreen && !sheetState.isExpanded
        val overlayTransition = remember { MutableTransitionState(overlayVisible) }
        overlayTransition.targetState = overlayVisible
        val reserveOverlaySpace = overlayTransition.currentState || overlayTransition.targetState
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
                if (sheetState.isExpanded) false else !darkTheme
        }

        // Expand helper used by all screens that have a "go to now playing" action.
        val expandNowPlaying: () -> Unit =
            remember(scope, sheetState) {
                { scope.launch { sheetState.expand() } }
            }

        // Intent-driven entry: the widget body and the media notification tap send an
        // EXTRA_OPEN_NOW_PLAYING intent, which MainActivity turns into a bumped signal.
        LaunchedEffect(openNowPlayingSignal) {
            if (openNowPlayingSignal > 0) sheetState.expand()
        }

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
                composable(Screen.Home.route) {
                    HomeScreen(
                        selectedTab = selectedTab,
                        onSelectedTabChanged = { libraryViewModel.selectTab(it) },
                        onNavigateToNowPlaying = expandNowPlaying,
                        onNavigateToAlbumDetail = { id, name ->
                            navController.navigate(Screen.AlbumDetail.createRoute(id, name))
                        },
                        onNavigateToArtistDetail = { name ->
                            navController.navigate(Screen.ArtistDetail.createRoute(name))
                        },
                        onNavigateToPlaylistDetail = { id, name ->
                            navController.navigate(Screen.PlaylistDetail.createRoute(id, name))
                        },
                        onAddToPlaylist = { songIds -> pendingSongIds = songIds },
                        playerViewModel = playerViewModel,
                        libraryViewModel = libraryViewModel,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                    )
                }

                composable(
                    Screen.AlbumDetail.route,
                    arguments =
                        listOf(
                            navArgument("albumId") { type = NavType.LongType },
                            navArgument("albumName") { type = NavType.StringType },
                        ),
                ) { backStackEntry ->
                    val args = backStackEntry.arguments!!
                    AlbumDetailScreen(
                        albumId = args.getLong("albumId"),
                        albumName = args.getString("albumName")!!,
                        onNavigateBack = { navController.navigateUp() },
                        onNavigateToNowPlaying = expandNowPlaying,
                        onNavigateToArtistDetail = { name ->
                            navController.navigate(Screen.ArtistDetail.createRoute(name))
                        },
                        onAddToPlaylist = { songIds -> pendingSongIds = songIds },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                    )
                }

                composable(
                    Screen.ArtistDetail.route,
                    arguments =
                        listOf(
                            navArgument("artistName") { type = NavType.StringType },
                        ),
                ) { backStackEntry ->
                    ArtistDetailScreen(
                        artistName = backStackEntry.arguments!!.getString("artistName")!!,
                        onNavigateBack = { navController.navigateUp() },
                        onNavigateToNowPlaying = expandNowPlaying,
                        onNavigateToAlbumDetail = { id, name ->
                            navController.navigate(Screen.AlbumDetail.createRoute(id, name))
                        },
                        onAddToPlaylist = { songIds -> pendingSongIds = songIds },
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                    )
                }

                composable(
                    Screen.PlaylistDetail.route,
                    arguments =
                        listOf(
                            navArgument("playlistId") { type = NavType.LongType },
                            navArgument("playlistName") { type = NavType.StringType },
                        ),
                ) { backStackEntry ->
                    val args = backStackEntry.arguments!!
                    PlaylistDetailScreen(
                        playlistId = args.getLong("playlistId"),
                        playlistName = args.getString("playlistName")!!,
                        onNavigateBack = { navController.navigateUp() },
                        onNavigateToNowPlaying = expandNowPlaying,
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@composable,
                    )
                }

                composable(Screen.Settings.route) {
                    SettingsScreen(onNavigateBack = { navController.navigateUp() })
                }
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
                CustomTabRow(
                    selectedTab = selectedTab,
                    onSelectedTabChanged = { libraryViewModel.selectTab(it) },
                )
            }
        }

        // System back while sheet is expanded → collapse instead of nav pop
        BackHandler(enabled = sheetState.isExpanded) {
            scope.launch { sheetState.collapse() }
        }

        // --- Player sheet panel (NowPlayingScreen only) ---
        // graphicsLayer translationY is render-only — layout bounds stay at (0,0,w,h),
        // which is fine because the MiniPlayer lives outside this panel as a sibling.
        //
        // The whole playback branch is gated by AnimatedVisibility so the collapsed bar slides in
        // on first playback and slides out when the queue empties, instead of snapping. The inner
        // `!sheetState.isExpanded` gate below stays a hard cut on purpose (see its comment).
        AnimatedVisibility(
            visible = playerState.currentSong != null,
            enter = MotionTokens.MiniPlayerEnter,
            exit = MotionTokens.MiniPlayerExit,
        ) {
            // Wrapper restores BoxScope inside the AnimatedVisibility content lambda so the
            // MiniPlayer overlay below can still align itself to BottomCenter.
            Box(Modifier.fillMaxSize()) {
                Box(
                    modifier =
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer {
                                translationY = sheetState.translateY
                                shape = RoundedCornerShape(sheetState.cornerRadius)
                                clip = true
                            },
                ) {
                    Box(
                        Modifier
                            .fillMaxSize()
                            .graphicsLayer { alpha = sheetState.playerAlpha },
                    ) {
                        NowPlayingScreen(
                            onNavigateBack = { scope.launch { sheetState.collapse() } },
                            onSheetDrag = { deltaY ->
                                sheetDragEvents.trySend(SheetDragEvent.Delta(deltaY))
                            },
                            onSheetDragEnd = { velocityY ->
                                sheetDragEvents.trySend(SheetDragEvent.End(velocityY))
                            },
                            isFullyExpanded = sheetState.isExpanded,
                        )
                    }
                }

                // --- MiniPlayer overlay ---
                // Lives at its actual screen position (BottomCenter), not inside the translated
                // panel. This means its touch target is always where it appears visually, with
                // no coordinate-system feedback from the panel's graphicsLayer translation.
                //
                // Left out of the tree entirely once the sheet is more than half open. Alpha alone
                // is not enough: this Box stayed hit-testable at miniAlpha == 0, so both its drag
                // gesture (awaitFirstDown(requireUnconsumed = false)) and MiniPlayer's own
                // clickable swallowed every touch in the bottom 80dp of the EXPANDED player. That
                // cost nothing while nothing tappable lived down there -- it was invisible until
                // Now Playing's up-next strip landed on the screen's bottom edge and drew
                // correctly while never receiving a click. miniAlpha already reaches 0 at
                // progress 0.33, well before isExpanded flips at 0.5, so nothing visibly pops.
                if (!sheetState.isExpanded) {
                    Box(
                        modifier =
                            Modifier
                                .align(Alignment.BottomCenter)
                                .fillMaxWidth()
                                .graphicsLayer { alpha = sheetState.miniAlpha }
                                .pointerInput(Unit) {
                                    val velocityTracker = VelocityTracker()
                                    awaitEachGesture {
                                        val down = awaitFirstDown(requireUnconsumed = false)
                                        velocityTracker.resetTracking()
                                        velocityTracker.addPosition(
                                            down.uptimeMillis,
                                            down.position,
                                        )
                                        var dragStarted = false
                                        var prevY = down.position.y
                                        do {
                                            val event = awaitPointerEvent()
                                            val change =
                                                event.changes.firstOrNull { it.id == down.id }
                                                    ?: break
                                            if (!change.pressed) break
                                            velocityTracker.addPosition(
                                                change.uptimeMillis,
                                                change.position,
                                            )
                                            val dy = change.position.y - prevY
                                            prevY = change.position.y
                                            if (!dragStarted &&
                                                abs(change.position.y - down.position.y) >
                                                viewConfiguration.touchSlop
                                            ) {
                                                dragStarted = true
                                            }
                                            if (dragStarted) {
                                                change.consume()
                                                sheetDragEvents.trySend(SheetDragEvent.Delta(dy))
                                            }
                                        } while (true)
                                        val vel = velocityTracker.calculateVelocity()
                                        // Always settle on drag; also settle on fling (fast swipe)
                                        if (dragStarted || abs(vel.y) > 300f) {
                                            sheetDragEvents.trySend(SheetDragEvent.End(vel.y))
                                        }
                                    }
                                },
                    ) {
                        MiniPlayer(
                            uiState = playerState,
                            onEvent = playerViewModel::onEvent,
                            onClick = { scope.launch { sheetState.expand() } },
                            navigationBarInset = navBarBottom,
                            onOpenQueue = { showMiniQueue = true },
                        )
                    }
                }

                if (showMiniQueue) {
                    QueueSheet(
                        queue = playerState.queue,
                        currentIndex = playerState.currentQueueIndex,
                        currentPosition = playerState.currentPosition,
                        duration = playerState.duration,
                        albumArtUri = playerState.currentSong?.albumArtUri,
                        onDismiss = { showMiniQueue = false },
                        onSongClick = { index ->
                            if (index == playerState.currentQueueIndex) {
                                showMiniQueue = false
                            } else {
                                playerViewModel.onEvent(PlayerEvent.SeekToQueueItem(index))
                            }
                        },
                        onRemove = { id ->
                            playerViewModel.onEvent(PlayerEvent.RemoveFromQueue(id))
                        },
                        onReorder = { id, position ->
                            playerViewModel.onEvent(PlayerEvent.ReorderQueue(id, position))
                        },
                        onClearQueue = { playerViewModel.onEvent(PlayerEvent.ClearQueue) },
                        removalSignal = queueRemovalSignal,
                        onUndoRemoval = {
                            playerViewModel.onEvent(PlayerEvent.UndoQueueRemoval)
                        },
                        onRemovalSignalConsumed = {
                            playerViewModel.consumeQueueRemovalSignal()
                        },
                    )
                }
            }
        }

        // --- Playlist picker bottom sheet (shared across detail screens) ---
        val playlists = (playlistUiState as? PlaylistUiState.Loaded)?.playlists ?: emptyList()
        pendingSongIds?.let { songIds ->
            PlaylistPickerSheet(
                playlists = playlists,
                onPlaylistSelected = { playlistId ->
                    playlistViewModel.onEvent(PlaylistEvent.AddSongsToPlaylist(playlistId, songIds))
                    pendingSongIds = null
                },
                onCreatePlaylist = { name ->
                    playlistViewModel.onEvent(PlaylistEvent.CreatePlaylistWithSongs(name, songIds))
                    pendingSongIds = null
                },
                onDismiss = { pendingSongIds = null },
            )
        }

        SnackbarHost(
            hostState = playlistSnackbarHostState,
            modifier = Modifier.align(Alignment.BottomCenter),
        )
    }
}

/**
 * A single sheet-drag interaction, carried from the pointer loops to the lone collector in
 * [NavGraph] that drives [com.jpishimwe.syncplayer.ui.player.PlayerSheetState] (GST-02, #49).
 */
private sealed interface SheetDragEvent {
    /** One drag delta; [deltaY] is positive downward (collapsing direction). */
    data class Delta(
        val deltaY: Float,
    ) : SheetDragEvent

    /** Release; [velocityY] is in px/s, positive downward. */
    data class End(
        val velocityY: Float,
    ) : SheetDragEvent
}
