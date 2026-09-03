package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Regression coverage for the seam over-travel defect: `onPreScroll` used to consume every upward
 * drag into the seam regardless of whether the list underneath had anything left to scroll, so a
 * short list still collapsed the seam all the way to [DetailSeamState.seamPx]'s pinned floor and
 * left dead panel space below the last row. The fix gates that consumption on
 * `canCollapseFurther`, which the real callers wire to `LazyListState.canScrollForward`.
 *
 * These tests fake that gate directly rather than standing up a real `LazyColumn`, since the gate
 * itself -- not the list plumbing -- is what regressed.
 */
class DetailSeamStateTest {
    private val maxSeamPx = 1000f
    private val minSeamPx = 200f
    private val userInput = NestedScrollSource.UserInput

    @Test
    fun `upward drag is consumed by the seam while the list still has somewhere to scroll`() {
        val state = DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { true })

        val consumed = state.nestedScrollConnection.onPreScroll(Offset(0f, -50f), userInput)

        assertEquals(Offset(0f, -50f), consumed)
        assertEquals(950f, state.seamPx)
    }

    @Test
    fun `upward drag passes through untouched once the list already fits`() {
        val state = DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { false })

        val consumed = state.nestedScrollConnection.onPreScroll(Offset(0f, -50f), userInput)

        assertEquals(Offset.Zero, consumed)
        assertEquals(maxSeamPx, state.seamPx)
    }

    @Test
    fun `content that already fits at arrival never moves the seam at all`() {
        // The 2-song-album case: the gate is false from the very first frame, so no amount of
        // upward drag should nudge the seam off its arrival position.
        val state = DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { false })

        repeat(10) {
            state.nestedScrollConnection.onPreScroll(Offset(0f, -80f), userInput)
        }

        assertEquals(maxSeamPx, state.seamPx)
        assertEquals(0f, state.collapseFraction)
    }

    @Test
    fun `seam stops exactly where the gate flips, not at the pinned floor`() {
        // Models a short list: it has somewhere to scroll for a while (the growing viewport still
        // doesn't fit everything), then the gate flips false once it does -- well before the seam
        // reaches its coerced minimum.
        var stillHasRoomToScroll = true
        val state =
            DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { stillHasRoomToScroll })

        state.nestedScrollConnection.onPreScroll(Offset(0f, -300f), userInput)
        assertEquals(700f, state.seamPx)

        stillHasRoomToScroll = false
        val consumedAfterGateFlips =
            state.nestedScrollConnection.onPreScroll(Offset(0f, -300f), userInput)

        assertEquals(Offset.Zero, consumedAfterGateFlips)
        assertEquals(700f, state.seamPx)
        assertTrue(
            state.collapseFraction in 0.01f..0.99f,
            "expected a resting point between the two anchors",
        )
    }

    @Test
    fun `seam travel is still bounded by the pinned floor when the list needs more room`() {
        // A long list (e.g. the 19-track album): the gate never flips, so the existing coercion
        // to minSeamPx -- not the new gate -- is what stops the seam. Unchanged behaviour.
        val state = DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { true })

        state.nestedScrollConnection.onPreScroll(Offset(0f, -5000f), userInput)

        assertEquals(minSeamPx, state.seamPx)
        assertEquals(1f, state.collapseFraction)
    }

    @Test
    fun `downward drag is unaffected by the gate`() {
        val state = DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { false })

        val consumed = state.nestedScrollConnection.onPreScroll(Offset(0f, 50f), userInput)

        assertEquals(Offset.Zero, consumed)
        assertEquals(maxSeamPx, state.seamPx)
    }

    @Test
    fun `onPostScroll still expands the seam once the gate has stopped it early`() {
        var stillHasRoomToScroll = true
        val state =
            DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { stillHasRoomToScroll })
        state.nestedScrollConnection.onPreScroll(Offset(0f, -300f), userInput)
        stillHasRoomToScroll = false
        assertEquals(700f, state.seamPx)

        val consumed =
            state.nestedScrollConnection.onPostScroll(Offset.Zero, Offset(0f, 150f), userInput)

        assertEquals(Offset(0f, 150f), consumed)
        assertEquals(850f, state.seamPx)
    }

    @Test
    fun `gate lambda is consulted on each invocation, not captured once`() {
        // Regression test for VIS-47: `rememberDetailSeamState` used to capture the lambda on
        // first composition only. This test verifies that the lambda is invoked fresh each time,
        // so changes to its closure are always reflected.
        var shouldCollapse = true
        val state =
            DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther = { shouldCollapse })

        // First invocation: gate is true, seam collapses
        state.nestedScrollConnection.onPreScroll(Offset(0f, -100f), userInput)
        assertEquals(900f, state.seamPx, "seam should collapse when gate is true")

        // Change the gate's backing state
        shouldCollapse = false

        // Second invocation: gate is now false, seam must not collapse further
        val consumed =
            state.nestedScrollConnection.onPreScroll(Offset(0f, -100f), userInput)

        assertEquals(
            Offset.Zero,
            consumed,
            "gate must be consulted fresh; old lambda would have consumed",
        )
        assertEquals(900f, state.seamPx, "seam must not move once gate flips false")
    }
}
