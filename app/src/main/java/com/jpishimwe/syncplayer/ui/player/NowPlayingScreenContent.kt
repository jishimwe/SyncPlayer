package com.jpishimwe.syncplayer.ui.player

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.VectorConverter
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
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
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.graphicsLayer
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
import com.jpishimwe.syncplayer.ui.components.upNextCount
import com.jpishimwe.syncplayer.ui.theme.MotionTokens

// Gaps measured off the 2A artboards, panel-relative: seam block to title 8, title block to
// rating 20, rating to transport 40, transport to state label 8, state label to strip 12.
private val SeamToTitleGap = 8.dp
private val TitleToRatingGap = 20.dp
private val RatingToTransportGap = 40.dp
private val TransportToLabelGap = 8.dp
private val LabelToStripGap = 12.dp

/** Art tilt limits for the swipe-to-skip gesture. Unchanged from the pre-2A screen. */
private const val MAX_TILT_DEG = 12f
private const val MAX_TRANSLATION_FRACTION = 0.15f
private const val DRAG_SCALE_FALLOFF = 0.08f
private const val DRAG_ALPHA_FALLOFF = 0.4f

/**
 * A mutable box for a value that needs to persist across recompositions but that nothing should
 * ever recompose in response to -- unlike a `mutableStateOf`, writing [value] does not invalidate
 * any snapshot reader. Used to remember the previous queue index for the song-slide direction.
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
 * The gestures are untouched: drag down to dismiss the sheet (via the nested-scroll connection),
 * fling up at the bottom to open the queue, drag left or right to skip with the cover tilting in
 * 3D, and `AnimatedContent` sliding the whole song block on every transition.
 */
@Composable
fun NowPlayingScreenContent(
    uiState: PlayerUiState,
    onEvent: (PlayerEvent) -> Unit,
    onNavigateBack: () -> Unit,
    formatTime: (Long) -> String,
    rating: Rating,
    modifier: Modifier = Modifier,
    onSheetDrag: (deltaY: Float) -> Unit = {},
    onSheetDragEnd: (velocityY: Float) -> Unit = {},
    isFullyExpanded: Boolean = false,
    queueRemovalSignal: QueueRemovalSignal? = null,
    onUndoQueueRemoval: () -> Unit = {},
    onQueueRemovalSignalConsumed: () -> Unit = {},
) {
    var showQueue by rememberSaveable { mutableStateOf(false) }

    // Track which direction the last skip went so AnimatedContent can slide accordingly.
    // +1 = forward (new enters from right), -1 = backward (new enters from left).
    //
    // Computed here, in composition, rather than in a LaunchedEffect keyed on the song id:
    // `AnimatedContent`'s transitionSpec below is evaluated in the same composition pass that
    // introduces the new target state, but a LaunchedEffect's body only runs *after* that
    // composition commits -- one frame too late, so the transition always used the previous
    // skip's direction (#47). `prevQueueIndex` is a plain (non-state) holder: writing a
    // mutableStateOf here would invalidate a snapshot reader and schedule a redundant
    // recomposition on every frame this runs, for a value nothing else needs to observe.
    val prevQueueIndex = remember { PlainHolder(uiState.currentQueueIndex) }
    val slideDirection = if (uiState.currentQueueIndex >= prevQueueIndex.value) 1 else -1
    prevQueueIndex.value = uiState.currentQueueIndex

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
            removalSignal = queueRemovalSignal,
            onUndoRemoval = onUndoQueueRemoval,
            onRemovalSignalConsumed = onQueueRemovalSignalConsumed,
        )
    }

    val skin = rememberNowPlayingSkin(rememberCoverSwatch(uiState.currentSong?.albumArtUri))
    val fraction = progressFraction(uiState.currentPosition, uiState.duration)
    val upNext = upNextCount(uiState.queue.size, uiState.currentQueueIndex)
    val nextTitle = nextSongTitle(uiState.queue, uiState.currentQueueIndex)

    Box(
        modifier =
            modifier
                .fillMaxSize()
                .background(skin.panel),
    ) {
        // Hoisted so both the Column's pointerInput and the ground's graphicsLayer can read them.
        val swipeThresholdPx = with(LocalDensity.current) { 80.dp.toPx() }
        val artOffset = remember { Animatable(Offset.Zero, Offset.VectorConverter) }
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
                        artOffset = artOffset,
                        thresholdPx = swipeThresholdPx,
                        scope = scope,
                        onSkipNext = { onEvent(PlayerEvent.SkipToNext) },
                        onSkipPrevious = { onEvent(PlayerEvent.SkipToPrevious) },
                    ),
        ) {
            Box(modifier = Modifier.fillMaxWidth()) {
                AnimatedContent(
                    targetState = uiState.currentSong,
                    transitionSpec = {
                        MotionTokens.songSlideEnter(slideDirection) togetherWith
                            MotionTokens.songSlideExit(slideDirection)
                    },
                    label = "songTransition",
                    modifier = Modifier.fillMaxWidth(),
                ) { song ->
                    Column(modifier = Modifier.fillMaxWidth()) {
                        Box(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
                            val dx = artOffset.value.x
                            val dy = artOffset.value.y
                            val dragProgress =
                                (artOffset.value.getDistance() / (swipeThresholdPx * 2f))
                                    .coerceIn(0f, 1f)
                            NowPlayingGround(
                                song = song,
                                progressFraction = fraction,
                                skin = skin,
                                modifier =
                                    Modifier.fillMaxSize().graphicsLayer {
                                        translationX = dx * MAX_TRANSLATION_FRACTION
                                        translationY = dy * MAX_TRANSLATION_FRACTION
                                        rotationY =
                                            (dx / swipeThresholdPx).coerceIn(-1f, 1f) * MAX_TILT_DEG
                                        rotationX =
                                            -(dy / swipeThresholdPx).coerceIn(-1f, 1f) *
                                            MAX_TILT_DEG
                                        scaleX = 1f - dragProgress * DRAG_SCALE_FALLOFF
                                        scaleY = 1f - dragProgress * DRAG_SCALE_FALLOFF
                                        alpha = 1f - dragProgress * DRAG_ALPHA_FALLOFF
                                        cameraDistance = 12f * density
                                    },
                            )
                        }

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
                        NowPlayingTrackInfo(song = song, skin = skin)
                        Spacer(Modifier.height(TitleToRatingGap))
                        NowPlayingRatingRow(
                            rating = rating,
                            skin = skin,
                            onSetRating = { stars -> onEvent(PlayerEvent.SetRating(stars)) },
                        )
                    }
                }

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
