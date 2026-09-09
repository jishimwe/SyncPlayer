package com.jpishimwe.syncplayer.ui.player

import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/**
 * Which way the deck moves when the current track changes.
 *
 * Forward and back are deliberately different motions, not mirror images: going forward deals the
 * next cover onto the pile, going back peels the top one off to reveal what was already under it.
 * Exactly one plane moves either way, and it is always fully opaque -- which is what removes the
 * two-covers-crossfading-through-each-other defects (#108, mechanisms 3 and 4) rather than tuning
 * them.
 */
enum class DeckMove {
    /** The arriving cover slides in over the held one, which does not move. */
    DEAL,

    /** The held cover slides off, uncovering the arriving one, which does not move. */
    PEEL,

    NONE,
}

/**
 * Which way to move, given where the queue index was and where it landed.
 *
 * Index arithmetic alone is not enough, and the previous implementation's
 * `if (currentQueueIndex >= prevQueueIndex) 1 else -1` was wrong in two ways that only became
 * visible once the two directions stopped looking alike:
 *
 * - **Shuffle.** The queue is built in timeline order while Media3 shuffle reorders only
 *   auto-advance, so the next track is not [from] + 1. [predictedNext] and [predictedPrevious]
 *   come from `PlayerUiState.nextQueueIndex` / `previousQueueIndex`, captured *before* the
 *   change, which Media3 derives from the shuffle order itself.
 * - **The repeat-all wrap.** Last to first is a step forward, but its indices go down, so a pure
 *   sign comparison peeled where it should have dealt.
 *
 * The sign comparison survives as the fallback, for the one case the predictions cannot cover: a
 * jump straight to an arbitrary slot from the queue sheet.
 *
 * Where a two-track queue on repeat-all makes next and previous the same slot, the move is
 * genuinely ambiguous and this resolves it as [DeckMove.DEAL].
 */
internal fun deckMove(
    from: Int,
    to: Int,
    predictedNext: Int,
    predictedPrevious: Int,
): DeckMove =
    when {
        from == to -> DeckMove.NONE
        to == predictedNext -> DeckMove.DEAL
        to == predictedPrevious -> DeckMove.PEEL
        to > from -> DeckMove.DEAL
        else -> DeckMove.PEEL
    }

// ── The deck's geometry ─────────────────────────────────────────────────────

/**
 * The moving card's leading edge: 3dp of the panel's own colour.
 *
 * Without it, two covers sliding over one another read as a cut rather than a plane passing over,
 * and the failing case is not exotic -- consecutive tracks from one album *share a cover*, so a
 * skip inside an album would look like nothing moved at all. The colour is `skin.panel`, the same
 * ground that sits below the seam, because the standing rule is that separation is carried by
 * ground colour and space rather than by borders. A rule in the corner-block scrim would be a
 * border drawn on the cover; a shadow would be the only elevation left on the screen.
 */
val DeckEdgeWidth: Dp = 3.dp

/**
 * How far the held card drifts under a leftward drag, as a fraction of the finger's travel.
 *
 * The incoming card tracks the finger 1:1 and is what the eye follows; this is only enough for
 * the card being covered to feel touched rather than frozen. Judged on device -- it is the one
 * part of the gesture mapping that was flagged as a risk when the direction was chosen.
 */
const val DECK_RESIST = 0.06f

/** How far the card underneath sits back while it is covered, so the z-order reads. */
const val DECK_DEPTH = 0.03f

/** The title block's directional shift. It moves with the card; it is not a card itself. */
val DeckTextShift: Dp = 24.dp
