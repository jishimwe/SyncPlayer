package com.jpishimwe.syncplayer.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import kotlinx.coroutines.delay

/**
 * How long a committed swipe holds the card where the finger left it before giving up.
 *
 * A skip normally lands within a frame or two and the transition takes the card over, so this is
 * never seen. It exists for the swipes that legitimately change nothing -- forward on the last
 * track with repeat off, or a back swipe that seekToPrevious resolves as a restart -- where
 * without it the cover would sit stranded half off the screen.
 */
private const val COMMIT_GRACE_MS = 180L

/**
 * The deck's moving parts, in one owner.
 *
 * Both values live here rather than split between the gesture and the stage because they hand off
 * to each other: a committed swipe does not start a new animation, it continues the one the finger
 * was already driving. Two owners would mean a frame where each thinks it holds the card, and that
 * frame is the snap #108 exists to remove.
 */
@Stable
class NowPlayingDeckState internal constructor() {
    /** Live finger travel, in px. Negative drags the next card in; positive peels the held one. */
    internal val drag = Animatable(0f)

    /** The moving card's position during a transition. What it measures depends on [phase]. */
    internal val offset = Animatable(0f)

    /** The song being covered (on a deal) or thrown off (on a peel). */
    var outgoing: Song? by mutableStateOf(null)
        internal set

    var phase: DeckMove by mutableStateOf(DeckMove.NONE)
        internal set

    /** The finger travel a transition inherited, so the covered card can unwind its drift. */
    internal var carry by mutableFloatStateOf(0f)

    internal var widthPx by mutableFloatStateOf(0f)

    /** The song currently on the top plane, held across recompositions to detect a change. */
    internal var shown: Song? = null

    /** Give up on a committed swipe that produced no track change. */
    internal suspend fun settleAfterCommit() {
        delay(COMMIT_GRACE_MS)
        if (phase == DeckMove.NONE) {
            drag.animateTo(0f, MotionTokens.SnapBackSpring)
        }
    }
}

@Composable
fun rememberNowPlayingDeck(): NowPlayingDeckState = remember { NowPlayingDeckState() }

/**
 * The cover, as the top of a deck.
 *
 * Forward deals [current] in over the outgoing cover, which does not move and does not fade. Back
 * throws the outgoing cover off to uncover [current], which does not move and does not fade. So
 * there is no crossfade in either direction, and no element is ever driven by two animations at
 * once -- the two mechanisms that made the old slide read as janky (#108, 3 and 4).
 *
 * AnimatedContent cannot express this, and not because of the z-order, which targetContentZIndex
 * would give: during a drag the arriving card has to be on screen and tracking the finger *before*
 * the state changes, and the next song does not exist in PlayerUiState until the skip has fired.
 *
 * [next] and [previous] are the real play-order neighbours, from PlayerUiState.nextQueueIndex and
 * previousQueueIndex. Index arithmetic would stage the wrong cover under the finger whenever
 * shuffle is on, and a different one would then arrive.
 */
@Composable
fun NowPlayingCardStack(
    deck: NowPlayingDeckState,
    current: Song?,
    next: Song?,
    previous: Song?,
    move: DeckMove,
    progressFraction: Float,
    skin: NowPlayingSkin,
    modifier: Modifier = Modifier,
) {
    LaunchedEffect(current?.id) {
        val from = deck.shown
        deck.shown = current
        val width = deck.widthPx
        if (from == null || current == null || width <= 0f || move == DeckMove.NONE) {
            deck.drag.snapTo(0f)
            return@LaunchedEffect
        }
        deck.carry = deck.drag.value
        // Position the moving card BEFORE the phase makes it visible. `phase` is snapshot state
        // and `snapTo` suspends, so a frame can render in between -- and on a deal that frame
        // draws the arriving cover already landed at zero, which reads as a flash of the new
        // cover followed by a jump back out to the edge.
        when (move) {
            DeckMove.DEAL -> deck.offset.snapTo(width + deck.carry)
            DeckMove.PEEL -> deck.offset.snapTo(deck.carry)
            DeckMove.NONE -> Unit
        }
        deck.outgoing = from
        deck.phase = move
        deck.drag.snapTo(0f)
        // The moving card picks up exactly where the finger left it. Nothing restarts from zero,
        // which is what makes a swipe one motion rather than a gesture handing off to a slide.
        //
        // The cleanup is in a finally because a track change arriving mid-transition cancels this
        // effect and relaunches it. Without it the deck would be left holding a phase and a stale
        // offset, and the next frame would put a card off screen with nothing underneath it.
        try {
            when (move) {
                DeckMove.DEAL -> deck.offset.animateTo(0f, MotionTokens.DeckDeal)
                DeckMove.PEEL -> deck.offset.animateTo(width, MotionTokens.DeckPeel)
                DeckMove.NONE -> Unit
            }
        } finally {
            deck.phase = DeckMove.NONE
            deck.outgoing = null
            deck.carry = 0f
        }
    }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .onSizeChanged { deck.widthPx = it.width.toFloat() },
    ) {
        // Only the SIGN of the drag is a composition-level decision -- it picks which neighbour is
        // staged. Reading `drag.value` here directly would invalidate this whole composable on
        // every animation frame, and each DeckCard holds a SubcomposeAsyncImage: subcomposing two
        // coil images at display rate is its own source of jank. derivedStateOf narrows that to
        // the frames where the sign actually flips.
        val dragSign by remember {
            derivedStateOf {
                val value = deck.drag.value
                when {
                    value < 0f -> -1
                    value > 0f -> 1
                    else -> 0
                }
            }
        }

        // The geometry is handed over as lambdas, NOT values. They are invoked inside
        // `graphicsLayer`, so the snapshot reads land in the layer phase and a moving card
        // re-draws without anything recomposing.
        //
        // `depth` runs 0 (flush) to 1 (fully back): on a deal it grows as the card is covered, on
        // a peel it unwinds as the card is uncovered, and one expression serves both.
        val bottomSong: Song?
        val topSong: Song?
        val topX: () -> Float
        val bottomX: () -> Float
        val depth: () -> Float
        val ratio = { (deck.offset.value / deck.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f) }
        when {
            deck.phase == DeckMove.DEAL -> {
                bottomSong = deck.outgoing
                topSong = current
                topX = { deck.offset.value }
                bottomX = { deck.carry * DECK_RESIST * ratio() }
                depth = { 1f - ratio() }
            }

            deck.phase == DeckMove.PEEL -> {
                bottomSong = current
                topSong = deck.outgoing
                topX = { deck.offset.value }
                bottomX = { 0f }
                depth = { 1f - ratio() }
            }

            dragSign < 0 -> {
                bottomSong = current
                topSong = next
                topX = { deck.widthPx + deck.drag.value }
                bottomX = { deck.drag.value * DECK_RESIST }
                depth = { (-deck.drag.value / deck.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f) }
            }

            dragSign > 0 -> {
                bottomSong = previous
                topSong = current
                topX = { deck.drag.value }
                bottomX = { 0f }
                depth = {
                    1f - (deck.drag.value / deck.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f)
                }
            }

            else -> {
                bottomSong = null
                topSong = current
                topX = { 0f }
                bottomX = { 0f }
                depth = { 0f }
            }
        }

        // Keyed on the song, so a card keeps its node when the stack goes from two planes back to
        // one. Compose identifies siblings positionally: without this, the arriving card (slot 1)
        // is discarded at the end of a transition and the outgoing card's node (slot 0) is
        // repurposed to load it, which re-requests the cover at the exact moment it lands.
        bottomSong?.let { song ->
            key(song.id) {
                DeckCard(
                    song = song,
                    progressFraction = if (song.id == current?.id) progressFraction else 0f,
                    skin = skin,
                    translation = bottomX,
                    depth = depth,
                    showEdge = false,
                )
            }
        }
        key(topSong?.id) {
            DeckCard(
                song = topSong,
                progressFraction = if (topSong?.id == current?.id) progressFraction else 0f,
                skin = skin,
                translation = topX,
                depth = { 0f },
                // Only while there is something underneath for it to be an edge against. At rest
                // a rule down the cover's left edge would just be a border, which is the thing
                // this screen does not have.
                showEdge = bottomSong != null,
            )
        }
    }
}

/**
 * One plane of the deck.
 *
 * The leading edge is [DeckEdgeWidth] of skin.panel -- the screen's own ground, not a rule and not
 * a shadow. Two covers sliding over each other with no edge read as a cut, and consecutive tracks
 * from one album share a cover, so without it a skip inside an album would look like nothing moved.
 */
@Composable
private fun DeckCard(
    song: Song?,
    progressFraction: Float,
    skin: NowPlayingSkin,
    translation: () -> Float,
    depth: () -> Float,
    showEdge: Boolean,
) {
    Box(
        modifier =
            Modifier.fillMaxSize().graphicsLayer {
                translationX = translation()
                val shrunk = 1f - DECK_DEPTH * depth()
                scaleX = shrunk
                scaleY = shrunk
            },
    ) {
        NowPlayingGround(
            song = song,
            progressFraction = progressFraction,
            skin = skin,
            modifier = Modifier.fillMaxSize(),
        )
        if (showEdge) {
            Box(
                modifier =
                    Modifier
                        .align(Alignment.CenterStart)
                        .fillMaxHeight()
                        .width(DeckEdgeWidth)
                        .background(skin.panel),
            )
        }
    }
}
