package com.jpishimwe.syncplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import com.jpishimwe.syncplayer.model.Song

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
    // Staged here, in the pass that introduces the new song, and NOT from a LaunchedEffect. An
    // effect body runs after the pass commits, and on device that was measured at 90-290ms after
    // it, not one frame -- long enough for the new cover to be drawn at rest before the deck threw
    // it back out to the edge to deal it in. See NowPlayingDeckState for the full measurement.
    if (current?.id != deck.shown?.id) {
        deck.beginMove(to = current, move = move)
    }

    val token = deck.moveToken
    LaunchedEffect(token) {
        try {
            deck.runMove()
        } finally {
            // Only if this is still the transition on screen: a track change arriving mid-deal
            // bumps the token and relaunches, and cancellation is not joined, so this body's
            // cleanup can run after its successor has already staged the next move.
            if (deck.moveToken == token) deck.endMove()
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
        // staged. Reading `deck.drag` here directly would invalidate this whole composable on
        // every animation frame, and each DeckCard holds a SubcomposeAsyncImage: subcomposing two
        // coil images at display rate is its own source of jank. derivedStateOf narrows that to
        // the frames where the sign actually flips.
        val dragSign by remember {
            derivedStateOf {
                val value = deck.drag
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
        // `lowerDepth` runs 0 (flush) to 1 (fully back): on a deal it grows as the card is
        // covered, on a peel it unwinds as the card is uncovered, and one expression serves both.
        val lower: Song?
        val upper: Song?
        val upperX: () -> Float
        val lowerX: () -> Float
        val lowerDepth: () -> Float
        val ratio = { (deck.offset / deck.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f) }
        when {
            deck.phase == DeckMove.DEAL -> {
                lower = deck.outgoing
                upper = current
                upperX = { deck.offset }
                lowerX = { deck.carry * DECK_RESIST * ratio() }
                lowerDepth = { 1f - ratio() }
            }

            deck.phase == DeckMove.PEEL -> {
                lower = current
                upper = deck.outgoing
                upperX = { deck.offset }
                lowerX = Flush
                lowerDepth = { 1f - ratio() }
            }

            dragSign < 0 -> {
                lower = current
                upper = next
                upperX = { deck.widthPx + deck.drag }
                lowerX = { deck.drag * DECK_RESIST }
                lowerDepth = { (-deck.drag / deck.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f) }
            }

            dragSign > 0 -> {
                lower = previous
                upper = current
                upperX = { deck.drag }
                lowerX = Flush
                lowerDepth = { 1f - (deck.drag / deck.widthPx.coerceAtLeast(1f)).coerceIn(0f, 1f) }
            }

            else -> {
                lower = current
                upper = null
                upperX = Flush
                lowerX = Flush
                lowerDepth = Flush
            }
        }

        DeckPlanes(
            lower = lower,
            upper = upper,
            currentId = current?.id,
            progressFraction = progressFraction,
            skin = skin,
            lowerX = lowerX,
            upperX = upperX,
            lowerDepth = lowerDepth,
        )
    }
}

/** A card that is neither moving nor covered. Hoisted so it is not re-allocated per pass. */
private val Flush: () -> Float = { 0f }

/**
 * The two planes, as one keyed loop rather than two call sites.
 *
 * Every transition makes a card change plane: the held cover goes from being the only card to
 * being the lower one, and the uncovered cover comes back the other way. Compose identifies
 * siblings positionally, so with a call site per plane that was a dispose and a rebuild -- and a
 * DeckCard is a SubcomposeAsyncImage, so rebuilding it re-requests the cover. Measured on device,
 * that landed on the *last* frame of every peel, which is where #108's "the end feels weird" was
 * reported. `key` inside a loop compiles to a movable group: the runtime relocates the group and
 * its node instead, so a card keeps its painter, and composition order still gives the z-order.
 */
@Composable
private fun DeckPlanes(
    lower: Song?,
    upper: Song?,
    currentId: Long?,
    progressFraction: Float,
    skin: NowPlayingSkin,
    lowerX: () -> Float,
    upperX: () -> Float,
    lowerDepth: () -> Float,
) {
    if (lower == null) {
        // No song at all: one empty plane, so the day-one ground still fills the square.
        DeckCard(null, 0f, skin, Flush, Flush, showEdge = false)
        return
    }
    val stack = remember(lower.id, upper?.id) { listOfNotNull(lower, upper) }
    stack.forEachIndexed { index, song ->
        val isUpper = index > 0
        // A queue can hold the same track twice, which would give both planes the same key. The
        // upper one falls back to its position, which costs node stability in that one case --
        // where both planes are the same cover anyway -- and keeps the runtime out of trouble.
        val duplicate = isUpper && song.id == stack[0].id
        key(if (duplicate) index else song.id) {
            DeckCard(
                song = song,
                progressFraction = if (song.id == currentId) progressFraction else 0f,
                skin = skin,
                translation = if (isUpper) upperX else lowerX,
                depth = if (isUpper) Flush else lowerDepth,
                // Only while there is something underneath for it to be an edge against. At rest
                // a rule down the cover's left edge would just be a border, which is the thing
                // this screen does not have.
                showEdge = isUpper,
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
