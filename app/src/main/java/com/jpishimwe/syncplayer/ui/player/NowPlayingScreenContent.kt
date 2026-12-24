package com.jpishimwe.syncplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.QueueMusic
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.ui.components.PlayerControls
import com.jpishimwe.syncplayer.ui.components.QueueSheet
import com.jpishimwe.syncplayer.ui.components.SeekBar
import com.jpishimwe.syncplayer.ui.components.progressFraction
import com.jpishimwe.syncplayer.ui.songdetails.QueueSongActions

// Gaps measured off the 2A artboards, panel-relative: seam block to title 8, title block to
// rating 20, rating to transport 40, transport to state label 8, state label to strip 12.
private val SeamToTitleGap = 8.dp
private val TitleToRatingGap = 20.dp
private val RatingToTransportGap = 40.dp
private val TransportToLabelGap = 8.dp
private val LabelToStripGap = 12.dp

/**
 * A mutable box for a value that needs to persist across recompositions but that nothing should
 * ever recompose in response to -- unlike a `mutableStateOf`, writing [value] does not invalidate
 * any snapshot reader. Used to remember the previous queue slots for the deck's direction.
 */
private class PlainHolder<T>(
    var value: T,
)

/**
 * Direction 2A -- "cover as ground".
 *
 * The screen is two fields meeting at a seam. Above it, the cover full-bleed and square. Below it,
 * ONE flat opaque panel whose colour is sampled and darkened from the cover's own Palette swatch.
 * The blurred screenshot layer and the radial palette gradient that used to stack under everything
 * are both gone: there is nothing translucent left to blur, and a screenshot of the previous screen
 * was never information -- it was texture standing in for a ground the screen did not have.
 *
 * The seek bar is that seam, tinted from the cover, not from the semantic accent. The accent
 * appears nowhere on this screen at all. Repeat and shuffle used to carry it in their ON state and
 * no longer do -- see `PlayerControls`, where ON is a rule under the glyph.
 *
 * **The song change is a deck** (#108). Only the cover and the title block move; the seam, the
 * rating row and the transport group are fixed structure and update in place. Sliding the seam
 * along with the song was most of why the old transition read as the whole screen lurching
 * sideways. Forward deals the next cover in over the held one, back throws the held one off to
 * uncover the previous. See [NowPlayingCardStack] for why that cannot be an `AnimatedContent`, and
 * [DeckMove] for why the two directions are deliberately not mirror images.
 *
 * The sheet gestures are untouched: drag down to dismiss (via the nested-scroll connection) and
 * fling up at the bottom to open the queue.
 */
@Composable
fun NowPlayingScreenContent(
    uiState: PlayerUiState,
    onEvent: (PlayerEvent) -> Unit,
    onNavigateBack: () -> Unit,
    onAddToPlaylist: (songIds: List<Long>) -> Unit,
    formatTime: (Long) -> String,
    rating: Rating,
    modifier: Modifier = Modifier,
    onSheetDrag: (deltaY: Float) -> Unit = {},
    onSheetDragEnd: (velocityY: Float) -> Unit = {},
    isFullyExpanded: Boolean = false,
    queueRemovalSignal: QueueRemovalSignal? = null,
    onUndoQueueRemoval: () -> Unit = {},
    onQueueRemovalSignalConsumed: () -> Unit = {},
    queueSongActions: QueueSongActions = QueueSongActions(),
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }

    // Which way the deck moves, computed here in composition rather than in a LaunchedEffect
    // keyed on the song id: the stage's effect body and the title block's transitionSpec both
    // need this in the same composition pass that introduces the new song, and a LaunchedEffect
    // body only runs after that pass commits -- one frame too late, which is how the transition
    // used to run the previous skip's direction (#47).
    //
    // Three holders rather than one, because the slot a skip lands on is not the current index
    // +/- 1 once shuffle is on. All plain (non-state) holders: a mutableStateOf here would
    // invalidate a snapshot reader and schedule a redundant recomposition on every playback tick,
    // for values nothing needs to observe.
    val prevIndex = remember { PlainHolder(uiState.currentQueueIndex) }
    val prevNext = remember { PlainHolder(uiState.nextQueueIndex) }
    val prevPrevious = remember { PlainHolder(uiState.previousQueueIndex) }
    val move =
        deckMove(
            from = prevIndex.value,
            to = uiState.currentQueueIndex,
            predictedNext = prevNext.value,
            predictedPrevious = prevPrevious.value,
        )
    prevIndex.value = uiState.currentQueueIndex
    prevNext.value = uiState.nextQueueIndex
    prevPrevious.value = uiState.previousQueueIndex

    if (showQueue) {
        QueueSheet(
            queue = uiState.queue,
            currentIndex = uiState.currentQueueIndex,
            currentPosition = uiState.currentPosition,
            duration = uiState.duration,
            albumArtUri = uiState.currentSong?.albumArtUri,
            onDismiss = { showQueue = false },
            onSongClick = { index ->
                if (index == uiState.currentQueueIndex) {
                    showQueue = false
                } else {
                    onEvent(PlayerEvent.SeekToQueueItem(index))
                }
            },
            onRemove = { id -> onEvent(PlayerEvent.RemoveFromQueue(id)) },
            onReorder = { id, position -> onEvent(PlayerEvent.ReorderQueue(id, position)) },
            onClearQueue = { onEvent(PlayerEvent.ClearQueue) },
            onMoveNext = { ids -> onEvent(PlayerEvent.MoveQueueItemsNext(ids)) },
            onRemoveItems = { ids -> onEvent(PlayerEvent.RemoveQueueItems(ids)) },
            onAddToPlaylist = onAddToPlaylist,
            removalSignal = queueRemovalSignal,
            onUndoRemoval = onUndoQueueRemoval,
            onRemovalSignalConsumed = onQueueRemovalSignalConsumed,
            songActions = queueSongActions,
        )
    }

    val skin = rememberNowPlayingSkin(rememberCoverSwatch(uiState.currentSong?.albumArtUri))
    val fraction = progressFraction(uiState.currentPosition, uiState.duration)
    val upNext = uiState.upNextCount
    val nextTitle = nextSongTitle(uiState.queue, uiState.nextQueueIndex)
    val nextSong = uiState.queue.getOrNull(uiState.nextQueueIndex)?.song
    val previousSong = uiState.queue.getOrNull(uiState.previousQueueIndex)?.song

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(skin.panel),
    ) {
        // Hoisted so both the Column's pointerInput and the card stack can read the deck.
        val swipeThresholdPx = with(LocalDensity.current) { 80.dp.toPx() }
        val deck = rememberNowPlayingDeck()
        val scope = rememberCoroutineScope()

        val scrollState = rememberScrollState()
        val sheetScrollConnection =
            rememberSheetScrollConnection(
                scrollState = scrollState,
                onSheetDrag = onSheetDrag,
                onSheetDragEnd = onSheetDragEnd,
                onFlingUp = { showQueue = true },
            )

        // The transport group is NOT bottom-anchored. Anchoring it was the first pass's mistake:
        // the device panel is around 70dp taller than the 360x760 artboard, and every one of those
        // dp pooled into a single void between the rating and the transport -- 107dp of dead panel
        // measured on a 1080x2400 capture where the drawing has 40. In flow, the transport keeps
        // the artboard's rhythm and the leftover height falls below the up-next strip, where
        // breathing room is what a taller screen is supposed to buy.
        Column(
            modifier =
                Modifier
                    .fillMaxSize()
                    .nestedScroll(sheetScrollConnection)
                    .verticalScroll(scrollState)
                    .navigationBarsPadding()
                    .swipeToSkip(
                        enabled = isFullyExpanded,
                        deck = deck,
                        thresholdPx = swipeThresholdPx,
                        scope = scope,
                        onSkipNext = { onEvent(PlayerEvent.SkipToNext) },
                        onSkipPrevious = { onEvent(PlayerEvent.SkipToPrevious) },
                    ),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                NowPlayingCardStack(
                    deck = deck,
                    current = uiState.currentSong,
                    next = nextSong,
                    previous = previousSong,
                    move = move,
                    progressFraction = fraction,
                    skin = skin,
                )

                NowPlayingCornerBlock(
                    icon = Icons.Default.KeyboardArrowDown,
                    contentDescription = stringResource(R.string.cd_back),
                    onClick = onNavigateBack,
                    modifier = Modifier.align(Alignment.TopStart).statusBarsPadding(),
                )
                NowPlayingCornerBlock(
                    icon = Icons.AutoMirrored.Filled.QueueMusic,
                    contentDescription = stringResource(R.string.cd_open_queue),
                    onClick = { showQueue = true },
                    modifier = Modifier.align(Alignment.TopEnd).statusBarsPadding(),
                )
            }

            // The seam, and everything under it, is fixed structure. It updates in place and does
            // not travel with the song -- that is most of what #108 was about.
            SeekBar(
                currentPosition = uiState.currentPosition,
                duration = uiState.duration,
                trackColor = skin.seamTrack,
                progressColor = skin.seamProgress,
                labelColor = skin.muted,
                onSeek = { onEvent(PlayerEvent.SeekTo(it)) },
                formatTime = formatTime,
            )
            Spacer(Modifier.height(SeamToTitleGap))
            NowPlayingDeckTrackInfo(
                song = uiState.currentSong,
                move = move,
                skin = skin,
            )
            Spacer(Modifier.height(TitleToRatingGap))
            // The rating is an input, and an input that slides away while you are aiming at it is
            // a worse control. Keying the transition on the song id is what stops a rating write
            // from being mistaken for a track change in the first place.
            NowPlayingRatingRow(
                rating = rating,
                skin = skin,
                onSetRating = { stars -> onEvent(PlayerEvent.SetRating(stars)) },
            )

            Spacer(Modifier.height(RatingToTransportGap))
            PlayerControls(
                playbackState = uiState.playbackState,
                repeatMode = uiState.repeatMode,
                isShuffleEnabled = uiState.isShuffleEnabled,
                skin = skin,
                onPlayPause = { onEvent(PlayerEvent.PlayPause) },
                onSkipToNext = { onEvent(PlayerEvent.SkipToNext) },
                onSkipToPrevious = { onEvent(PlayerEvent.SkipToPrevious) },
                onToggleRepeat = { onEvent(PlayerEvent.ToggleRepeat) },
                onToggleShuffle = { onEvent(PlayerEvent.ToggleShuffle) },
            )
            Spacer(Modifier.height(TransportToLabelGap))
            NowPlayingStateLabel(
                isPlaying = uiState.playbackState == PlaybackState.PLAYING,
                skin = skin,
                playbackError = uiState.playbackError,
            )
            Spacer(Modifier.height(LabelToStripGap))
            if (nextTitle != null) {
                NowPlayingUpNextStrip(
                    upNextCount = upNext,
                    nextTitle = nextTitle,
                    skin = skin,
                    onClick = { showQueue = true },
                )
            }
        }
    }
}
