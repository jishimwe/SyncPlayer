package com.jpishimwe.syncplayer.ui.theme

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class MotionTokensTest {
    @Test
    fun `duration tokens match M3 spec values`() {
        assertEquals(150, MotionTokens.DURATION_SHORT_3)
        assertEquals(200, MotionTokens.DURATION_SHORT_4)
        assertEquals(300, MotionTokens.DURATION_MEDIUM_2)
        assertEquals(350, MotionTokens.DURATION_MEDIUM_3)
        assertEquals(400, MotionTokens.DURATION_MEDIUM_4)
        assertEquals(600, MotionTokens.DURATION_LONG_4)
    }

    @Test
    fun `all duration tokens are positive`() {
        val durations =
            listOf(
                MotionTokens.DURATION_SHORT_3,
                MotionTokens.DURATION_SHORT_4,
                MotionTokens.DURATION_MEDIUM_2,
                MotionTokens.DURATION_MEDIUM_3,
                MotionTokens.DURATION_MEDIUM_4,
                MotionTokens.DURATION_LONG_4,
            )
        durations.forEach { duration ->
            assert(duration > 0) { "Duration must be positive, was $duration" }
        }
    }

    @Test
    fun `easing constants are not null`() {
        // Verify all easing curves are properly initialized
        requireNotNull(MotionTokens.EasingStandard)
        requireNotNull(MotionTokens.EasingStandardDecelerate)
        requireNotNull(MotionTokens.EasingStandardAccelerate)
        requireNotNull(MotionTokens.EasingEmphasizedDecelerate)
        requireNotNull(MotionTokens.EasingEmphasizedAccelerate)
    }

    @Test
    fun `animation spec objects are not null`() {
        // DetailContentFadeIn was removed here -- Artist detail's I+H rebuild was its last
        // consumer once the fixed-ground direction dropped the fade-in it drove, and it had no
        // consumer of its own. OverlaySlide / NowPlayingEnter / NowPlayingExit were removed the
        // same way (ANM, #65): the player sheet drives its own translate/alpha, so nothing
        // consumed them. TabSizeTransition and TabColorTransition followed: the tab row derives
        // colour, alpha and scale from the pager's continuous position now, so the
        // animateColorAsState/animateFloatAsState pair that was their only consumer is gone.
        requireNotNull(MotionTokens.SharedElementBoundsSpec)
        requireNotNull(MotionTokens.BackgroundColorCrossFade)
        requireNotNull(MotionTokens.SnapBackSpring)
        requireNotNull(MotionTokens.FadeInSpec)
        requireNotNull(MotionTokens.FadeOutSpec)
        requireNotNull(MotionTokens.PlayPauseToggle)
    }

    @Test
    fun `transition combinations are not null`() {
        requireNotNull(MotionTokens.MiniPlayerEnter)
        requireNotNull(MotionTokens.MiniPlayerExit)
    }
}
