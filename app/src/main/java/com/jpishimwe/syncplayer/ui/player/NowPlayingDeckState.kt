package com.jpishimwe.syncplayer.ui.player

import androidx.compose.animation.core.animate
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameMillis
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
 * Both positions live here rather than split between the gesture and the stage because they hand
 * off to each other: a committed swipe does not start a new animation, it continues the one the
 * finger was already driving. Two owners would mean a frame where each thinks it holds the card,
 * and that frame is the snap #108 exists to remove.
 *
 * They are plain snapshot floats, not `Animatable`s, for two reasons this spike measured:
 *
 * - **A transition has to be able to start during composition.** `Animatable.snapTo` suspends, so
 *   the first pass could only position the card from a `LaunchedEffect` -- whose body runs after
 *   the pass commits. On device that was not one frame late but 90-290ms late, because the effect
 *   is dispatched on the main thread and a track change costs the app most of its frames. For all
 *   of that time the frame buffer held the *new* cover sitting at rest where the old one had been,
 *   and only then did it jump out to the edge and deal in. That is the "it snaps, or it's animated
 *   twice" report, and no amount of tuning the animation could reach it.
 * - **The finger writes on every pointer move.** `snapTo` had to be wrapped in `scope.launch` per
 *   pointer event; a float is written directly.
 */
@Stable
class NowPlayingDeckState internal constructor() {
    /** Live finger travel, in px. Negative drags the next card in; positive peels the held one. */
    internal var drag by mutableFloatStateOf(0f)

    /** The moving card's position, in px. What it measures depends on [phase]. */
    internal var offset by mutableFloatStateOf(0f)

    /** The song being covered (on a deal) or thrown off (on a peel). */
    var outgoing: Song? by mutableStateOf(null)
        internal set

    var phase: DeckMove by mutableStateOf(DeckMove.NONE)
        internal set

    /** The finger travel a transition inherited, so the covered card can unwind its drift. */
    internal var carry by mutableFloatStateOf(0f)

    internal var widthPx by mutableFloatStateOf(0f)

    /** The song currently on the top plane, held across compositions to detect a change. */
    internal var shown: Song? = null
        private set

    /**
     * Bumped by every [beginMove]. The transition's effect is keyed on it and captures it, so a
     * track change arriving mid-transition cannot have the body it cancelled tear down the
     * transition that replaced it -- cancellation is not joined, so the loser's `finally` can run
     * after the winner's body has already started.
     */
    internal var moveToken by mutableIntStateOf(0)
        private set

    /**
     * Stage a transition, synchronously, in the composition pass that introduced [to].
     *
     * Ordering matters and is the whole point: [offset] is set before [phase], so the first frame
     * that can show two planes already has the moving one at the transition's start. There is no
     * pass in which the arriving cover is drawn at rest.
     */
    internal fun beginMove(
        to: Song?,
        move: DeckMove,
    ) {
        val from = shown
        shown = to
        // Read, but deliberately NOT cleared here. A `graphicsLayer` block is re-recorded when the
        // state it reads changes, and that record can still be the *previous* composition's
        // lambda; zeroing the drag mid-pass made the card jump to the screen edge for one frame on
        // every committed swipe, because `widthPx + drag` and the transition's own start are the
        // same number only while the drag still holds its value. [endMove] clears it instead.
        //
        // A transition already running has consumed the finger travel, so a second one chained
        // behind it starts from zero rather than counting the same drag twice.
        val carried = if (phase == DeckMove.NONE) drag else 0f
        moveToken++
        val width = widthPx
        if (from == null || to == null || width <= 0f || move == DeckMove.NONE) {
            endMove()
            return
        }
        carry = carried
        // The moving card picks up exactly where the finger left it. Nothing restarts from zero,
        // which is what makes a swipe one motion rather than a gesture handing off to a slide.
        offset =
            when (move) {
                DeckMove.DEAL -> width + carried
                DeckMove.PEEL -> carried
                DeckMove.NONE -> 0f
            }
        outgoing = from
        phase = move
    }

    /**
     * Back to one plane.
     *
     * [offset] is left exactly where the transition put it. Resetting it to zero here put the card
     * that had just been thrown off the screen back at the origin for the one frame between this
     * and the recomposition that drops it -- a flash of the *outgoing* cover over the whole screen
     * on the last frame of every peel, which is the end of the transition #108 is about.
     */
    internal fun endMove() {
        phase = DeckMove.NONE
        outgoing = null
        carry = 0f
        drag = 0f
    }

    /**
     * Run the staged transition to its end.
     *
     * The clock is stepped by hand rather than handed to `animateTo(tween(...))` because a tween
     * reads the wall clock, and around a track change this app does not get the frames to spend
     * it. Measured on a release build: of a 300ms deal, 130-220ms passed with **no frame drawn**,
     * so the card appeared once at the screen edge and next at 30px from home -- 97% of the travel
     * gone, and the only animation anyone saw was its last two frames. Capping how far the
     * transition's own timeline may advance per drawn frame turns that into a handful of visible
     * steps. Below the cap -- every frame the app renders on time -- this is the tween exactly.
     */
    internal suspend fun runMove() {
        val move = phase
        if (move == DeckMove.NONE) return
        val deal = move == DeckMove.DEAL
        val from = offset
        val target = if (deal) 0f else widthPx
        val duration = if (deal) MotionTokens.DECK_DEAL_MS else MotionTokens.DECK_PEEL_MS
        val easing = if (deal) MotionTokens.DeckDealEasing else MotionTokens.DeckPeelEasing
        var elapsed = 0L
        var lastFrame = 0L
        while (elapsed < duration) {
            withFrameMillis { frame ->
                if (lastFrame != 0L) {
                    elapsed += (frame - lastFrame).coerceAtMost(MotionTokens.DECK_MAX_FRAME_STEP_MS)
                }
                lastFrame = frame
                val fraction = easing.transform((elapsed.toFloat() / duration).coerceIn(0f, 1f))
                offset = from + (target - from) * fraction
            }
        }
        offset = target
    }

    /** Give up on a committed swipe that produced no track change. */
    internal suspend fun settleAfterCommit() {
        delay(COMMIT_GRACE_MS)
        if (phase == DeckMove.NONE) settleDrag()
    }

    /** Spring the finger's travel back to rest, for a drag that never committed. */
    internal suspend fun settleDrag() {
        val from = drag
        animate(from, 0f, animationSpec = MotionTokens.SnapBackSpring) { value, _ -> drag = value }
    }
}

@Composable
fun rememberNowPlayingDeck(): NowPlayingDeckState = remember { NowPlayingDeckState() }
