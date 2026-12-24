package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.AwaitPointerEventScope
import androidx.compose.ui.input.pointer.PointerInputChange
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.unit.Dp
import com.jpishimwe.syncplayer.ui.components.MiniPlayer
import com.jpishimwe.syncplayer.ui.components.QueueSheet
import com.jpishimwe.syncplayer.ui.player.NowPlayingScreen
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerSheetState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.player.QueueRemovalSignal
import com.jpishimwe.syncplayer.ui.songdetails.rememberQueueSongActions
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlin.math.abs

/**
 * The player sheet panel: [NowPlayingScreen] sliding over the [MiniPlayer], the MiniPlayer's own
 * collapsed overlay and drag gesture, and the queue sheet either can open. Split out of
 * NavGraph.kt (issue #37) -- a self-contained visual unit around the same hoisted [sheetState].
 *
 * The three children below are separate functions rather than nested lambdas: inlined, the drag
 * gesture's loop sat six lambdas deep and the panel scored a cognitive complexity of 41.
 *
 * graphicsLayer translationY is render-only -- layout bounds stay at (0,0,w,h), which is fine
 * because the MiniPlayer lives outside this panel as a sibling.
 *
 * The whole panel is gated by AnimatedVisibility so the collapsed bar slides in on first playback
 * and slides out when the queue empties, instead of snapping. The inner `!sheetState.isExpanded`
 * gate below stays a hard cut on purpose (see its comment).
 */
@Composable
internal fun PlayerSheetPanel(
    playerState: PlayerUiState,
    sheetState: PlayerSheetState,
    scope: CoroutineScope,
    sheetDragEvents: Channel<SheetDragEvent>,
    navBarBottom: Dp,
    showMiniQueue: Boolean,
    onOpenQueue: () -> Unit,
    onDismissQueue: () -> Unit,
    playerViewModel: PlayerViewModel,
    queueRemovalSignal: QueueRemovalSignal?,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    hideMiniPlayer: Boolean = false,
) {
    AnimatedVisibility(
        visible = playerState.currentSong != null,
        // Already open when the panel first appears means an intent opened it on a cold start: the
        // app launch is the transition (#165).
        enter = if (sheetState.isExpanded) EnterTransition.None else MotionTokens.MiniPlayerEnter,
        exit = MotionTokens.MiniPlayerExit,
    ) {
        // Wrapper restores BoxScope inside the AnimatedVisibility content lambda so the
        // MiniPlayer overlay below can still align itself to BottomCenter.
        Box(Modifier.fillMaxSize()) {
            // Not composed while select mode owns the bottom edge: collapsed, this surface's top
            // edge peeks up into the mini player's footprint and would swallow every tap on the
            // selection action bar standing in its place. Select mode only ever starts collapsed.
            if (!hideMiniPlayer) {
                NowPlayingSurface(
                    sheetState = sheetState,
                    scope = scope,
                    sheetDragEvents = sheetDragEvents,
                    onAddToPlaylist = onAddToPlaylist,
                )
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
            if (!sheetState.isExpanded && !hideMiniPlayer) {
                MiniPlayerOverlay(
                    playerState = playerState,
                    sheetState = sheetState,
                    scope = scope,
                    sheetDragEvents = sheetDragEvents,
                    navBarBottom = navBarBottom,
                    onOpenQueue = onOpenQueue,
                    playerViewModel = playerViewModel,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }

            if (showMiniQueue) {
                PlayerQueueSheet(
                    playerState = playerState,
                    onDismissQueue = onDismissQueue,
                    playerViewModel = playerViewModel,
                    queueRemovalSignal = queueRemovalSignal,
                    onAddToPlaylist = onAddToPlaylist,
                )
            }
        }
    }
}

/**
 * Now Playing, translated down by the sheet's progress and clipped to its animating corner
 * radius. The alpha layer is nested inside the clip so the cross-fade with the collapsed bar
 * keeps the rounded corners.
 */
@Composable
private fun NowPlayingSurface(
    sheetState: PlayerSheetState,
    scope: CoroutineScope,
    sheetDragEvents: Channel<SheetDragEvent>,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
) {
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
                onAddToPlaylist = onAddToPlaylist,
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
}

/** The collapsed bar: faded by sheet progress, draggable, and tappable to expand the sheet. */
@Composable
private fun MiniPlayerOverlay(
    playerState: PlayerUiState,
    sheetState: PlayerSheetState,
    scope: CoroutineScope,
    sheetDragEvents: Channel<SheetDragEvent>,
    navBarBottom: Dp,
    onOpenQueue: () -> Unit,
    playerViewModel: PlayerViewModel,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .graphicsLayer { alpha = sheetState.miniAlpha }
                .sheetDragGesture(sheetDragEvents),
    ) {
        MiniPlayer(
            uiState = playerState,
            onEvent = playerViewModel::onEvent,
            onClick = { scope.launch { sheetState.expand() } },
            navigationBarInset = navBarBottom,
            onOpenQueue = onOpenQueue,
        )
    }
}

/** Fling speed (px/s) that settles the sheet even when the gesture never passed touch slop. */
private const val FLING_SETTLE_VELOCITY = 300f

/**
 * Vertical drags on the collapsed bar, forwarded to [sheetDragEvents] as [SheetDragEvent.Delta]s
 * and closed out with one [SheetDragEvent.End] carrying the release velocity.
 */
private fun Modifier.sheetDragGesture(sheetDragEvents: Channel<SheetDragEvent>): Modifier =
    pointerInput(Unit) {
        val velocityTracker = VelocityTracker()
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            velocityTracker.resetTracking()
            velocityTracker.addPosition(down.uptimeMillis, down.position)
            val dragged = trackSheetDrag(down, velocityTracker, sheetDragEvents)
            val vel = velocityTracker.calculateVelocity()
            // Always settle on drag; also settle on fling (fast swipe)
            if (dragged || abs(vel.y) > FLING_SETTLE_VELOCITY) {
                sheetDragEvents.trySend(SheetDragEvent.End(vel.y))
            }
        }
    }

/**
 * Follows [down]'s pointer until it lifts or is lost, feeding each frame's dy to
 * [sheetDragEvents] once the gesture has passed touch slop. Returns whether it ever did -- that
 * is, whether this was a drag rather than a tap, which the caller must not settle.
 */
private suspend fun AwaitPointerEventScope.trackSheetDrag(
    down: PointerInputChange,
    velocityTracker: VelocityTracker,
    sheetDragEvents: Channel<SheetDragEvent>,
): Boolean {
    var dragStarted = false
    var prevY = down.position.y
    while (true) {
        val event = awaitPointerEvent()
        val change = event.changes.firstOrNull { it.id == down.id } ?: break
        if (!change.pressed) break
        velocityTracker.addPosition(change.uptimeMillis, change.position)
        val dy = change.position.y - prevY
        prevY = change.position.y
        if (!dragStarted &&
            abs(change.position.y - down.position.y) > viewConfiguration.touchSlop
        ) {
            dragStarted = true
        }
        if (dragStarted) {
            change.consume()
            sheetDragEvents.trySend(SheetDragEvent.Delta(dy))
        }
    }
    return dragStarted
}

/** The queue sheet either the collapsed bar or Now Playing can open, over the whole panel. */
@Composable
private fun PlayerQueueSheet(
    playerState: PlayerUiState,
    onDismissQueue: () -> Unit,
    playerViewModel: PlayerViewModel,
    queueRemovalSignal: QueueRemovalSignal?,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
) {
    QueueSheet(
        queue = playerState.queue,
        currentIndex = playerState.currentQueueIndex,
        currentPosition = playerState.currentPosition,
        duration = playerState.duration,
        albumArtUri = playerState.currentSong?.albumArtUri,
        onDismiss = onDismissQueue,
        onSongClick = { index ->
            if (index == playerState.currentQueueIndex) {
                onDismissQueue()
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
        onMoveNext = { playerViewModel.onEvent(PlayerEvent.MoveQueueItemsNext(it)) },
        onRemoveItems = { playerViewModel.onEvent(PlayerEvent.RemoveQueueItems(it)) },
        onAddToPlaylist = onAddToPlaylist,
        songActions = rememberQueueSongActions(),
    )
}
