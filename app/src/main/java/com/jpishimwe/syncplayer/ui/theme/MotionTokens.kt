package com.jpishimwe.syncplayer.ui.theme

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.Easing
import androidx.compose.animation.core.FastOutLinearInEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color

/**
 * Centralized motion tokens for SyncPlayer, aligned with Material 3 motion guidelines.
 * Use these instead of inline animation specs to keep animations consistent and tunable.
 */
object MotionTokens {
    // ── Duration (milliseconds) ─────────────────────────────────────────
    const val DURATION_SHORT_3 = 150
    const val DURATION_SHORT_4 = 200
    const val DURATION_MEDIUM_1 = 250
    const val DURATION_MEDIUM_2 = 300
    const val DURATION_MEDIUM_3 = 350
    const val DURATION_MEDIUM_4 = 400
    const val DURATION_LONG_4 = 600

    // ── Easing ──────────────────────────────────────────────────────────
    val EasingStandard: Easing = FastOutSlowInEasing
    val EasingStandardDecelerate: Easing = LinearOutSlowInEasing
    val EasingStandardAccelerate: Easing = FastOutLinearInEasing
    val EasingEmphasizedDecelerate: Easing = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1.0f)
    val EasingEmphasizedAccelerate: Easing = CubicBezierEasing(0.3f, 0.0f, 0.8f, 0.15f)

    // ── Reusable AnimationSpec instances ─────────────────────────────────

    /** Shared-element bounds transform (LibraryTile, AlbumDetailScreen). */
    val SharedElementBoundsSpec: FiniteAnimationSpec<Rect> =
        tween(DURATION_MEDIUM_2, easing = EasingStandard)

    /** Album-art background color cross-fade in Now Playing. */
    val BackgroundColorCrossFade: AnimationSpec<Color> =
        tween(DURATION_LONG_4, easing = LinearEasing)

    /** Snap-back spring when drag is cancelled or below threshold. */
    val SnapBackSpring: AnimationSpec<Float> =
        spring(dampingRatio = 0.6f, stiffness = 400f)

    /** Tab opacity transition in CustomTabRow (active/inactive crossfade). */
    val TabSizeTransition: AnimationSpec<Float> =
        tween(DURATION_SHORT_4, easing = EasingStandard)

    /** Tab label color transition — same duration as font-size so they stay in sync. */
    val TabColorTransition: AnimationSpec<Color> =
        tween(DURATION_SHORT_4, easing = EasingStandard)

    /** Standard fade-in for overlays. */
    val FadeInSpec: FiniteAnimationSpec<Float> =
        tween(DURATION_MEDIUM_2)

    /** Standard fade-out for overlays. */
    val FadeOutSpec: FiniteAnimationSpec<Float> =
        tween(DURATION_SHORT_4)

    /** Play/Pause diamond rotation + icon crossfade. */
    val PlayPauseToggle: FiniteAnimationSpec<Float> =
        tween(DURATION_MEDIUM_2, easing = EasingEmphasizedDecelerate)

    // ── Transition combinations ─────────────────────────────────────────

    /** MiniPlayer appear — slides up from 50% below with fade. */
    val MiniPlayerEnter: EnterTransition =
        slideInVertically(
            animationSpec = tween(DURATION_MEDIUM_2, easing = EasingEmphasizedDecelerate),
        ) { it / 2 } + fadeIn(animationSpec = FadeInSpec)

    /** MiniPlayer disappear — slides down and fades. */
    val MiniPlayerExit: ExitTransition =
        slideOutVertically(
            animationSpec = tween(DURATION_SHORT_4, easing = EasingStandardAccelerate),
        ) { it / 3 } + fadeOut(animationSpec = FadeOutSpec)

    // ── Player sheet ────────────────────────────────────────────────────

    /** Sheet expand spring — responsive, overshoot suppressed. */
    val SheetExpandSpring: AnimationSpec<Float> =
        spring(dampingRatio = 0.8f, stiffness = 380f)

    /** Sheet collapse spring — snappy, no bounce going down. */
    val SheetCollapseSpring: AnimationSpec<Float> =
        spring(dampingRatio = Spring.DampingRatioNoBouncy, stiffness = 450f)

    // ── Song change: the deck (#108) ─────────────────────────────────────

    // Direction D replaced the slide these tokens used to serve. `songSlideEnter` /
    // `songSlideExit` are gone with it, and so is `SwipeExitFling`: the swipe no longer flings a
    // shared offset out and snaps it back, it continues straight into the deal or the peel.
    //
    // EasingEmphasized* is deliberately not reused here. #108 is right that it reads heavy under
    // a full-bleed move, and a card carrying the whole cover is heavier again.

    // Duration and easing, rather than a tween(), because the deck drives its own clock. A
    // tween reads the wall clock, so the frames a track change costs the app are frames the
    // card spends off screen -- measured on device, a deal could cover 97% of its travel with
    // nothing drawn and only the last 30px animated (#108). See NowPlayingDeckState.

    /** A card dealt onto the pile: arrives and settles. */
    const val DECK_DEAL_MS = DURATION_MEDIUM_2
    val DeckDealEasing: Easing = EasingStandardDecelerate

    /** A card peeled off the pile: thrown, and gone slightly quicker than one is dealt. */
    const val DECK_PEEL_MS = DURATION_MEDIUM_1
    val DeckPeelEasing: Easing = EasingStandardAccelerate

    /**
     * The most of its own timeline a deck transition may cross in one drawn frame.
     *
     * Two frames at 60Hz. Below it -- which is every frame the app renders on time, at 60Hz or
     * 120 -- the transition is exactly the tween it replaced. Above it the card keeps moving in
     * steps the eye can follow instead of teleporting, and the transition takes longer in wall
     * time rather than skipping the part nobody saw.
     */
    const val DECK_MAX_FRAME_STEP_MS = 33L

    // Generic, because one timing has to serve two types: slideIn/OutHorizontally animate an
    // IntOffset while fadeIn/Out animate a Float, and the shift and the fade have to stay locked
    // together or the title block reads as two separate events.

    /** The title block leaving, ahead of the one arriving. */
    fun <T> deckTextOut(): FiniteAnimationSpec<T> =
        tween(DURATION_SHORT_3, easing = EasingStandardAccelerate)

    /**
     * The title block arriving. The 60ms delay is what keeps this reading as one change rather
     * than two: the outgoing line is most of the way gone before the incoming one starts.
     */
    fun <T> deckTextIn(): FiniteAnimationSpec<T> =
        tween(DURATION_MEDIUM_1, delayMillis = 60, easing = EasingStandardDecelerate)
}
