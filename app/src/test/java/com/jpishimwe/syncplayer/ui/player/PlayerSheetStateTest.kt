package com.jpishimwe.syncplayer.ui.player

import androidx.compose.runtime.MonotonicFrameClock
import androidx.compose.runtime.saveable.SaverScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.withContext
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerSheetStateTest {
    private val screenHeightPx = 1920f
    private val miniPeekPx = 240f // representative peek height in px

    private lateinit var state: PlayerSheetState

    @BeforeEach
    fun setUp() {
        state =
            PlayerSheetState(
                screenHeightPx = screenHeightPx,
                miniPeekPx = miniPeekPx,
            )
    }

    // ── translateY ─────────────────────────────────────────────────────────────

    @Test
    fun `translateY is 0 when fully expanded`() =
        runTest {
            state.progress.snapTo(1f)
            assertEquals(0f, state.translateY, 0.001f)
        }

    @Test
    fun `translateY equals screenHeight minus peek when fully collapsed`() =
        runTest {
            state.progress.snapTo(0f)
            assertEquals(screenHeightPx - miniPeekPx, state.translateY, 0.001f)
        }

    @Test
    fun `translateY interpolates linearly between anchors`() =
        runTest {
            state.progress.snapTo(0.5f)
            val expected = (screenHeightPx - miniPeekPx) * 0.5f
            assertEquals(expected, state.translateY, 0.001f)
        }

    // ── cornerRadius ───────────────────────────────────────────────────────────

    @Test
    fun `cornerRadius is 16dp when collapsed`() =
        runTest {
            state.progress.snapTo(0f)
            assertEquals(16f, state.cornerRadius.value, 0.001f)
        }

    @Test
    fun `cornerRadius is 0dp when expanded`() =
        runTest {
            state.progress.snapTo(1f)
            assertEquals(0f, state.cornerRadius.value, 0.001f)
        }

    // ── alphas ─────────────────────────────────────────────────────────────────

    @Test
    fun `miniAlpha is 1 when collapsed`() =
        runTest {
            state.progress.snapTo(0f)
            assertEquals(1f, state.miniAlpha, 0.001f)
        }

    @Test
    fun `miniAlpha is 0 when expanded`() =
        runTest {
            state.progress.snapTo(1f)
            assertEquals(0f, state.miniAlpha, 0.001f)
        }

    @Test
    fun `playerAlpha is 0 when collapsed`() =
        runTest {
            state.progress.snapTo(0f)
            assertEquals(0f, state.playerAlpha, 0.001f)
        }

    @Test
    fun `playerAlpha is 1 when expanded`() =
        runTest {
            state.progress.snapTo(1f)
            assertEquals(1f, state.playerAlpha, 0.001f)
        }

    // ── isExpanded ──────────────────────────────────────────────────────────────

    @Test
    fun `isExpanded is true when progress exceeds 0_5`() =
        runTest {
            state.progress.snapTo(0.51f)
            assertTrue(state.isExpanded)
        }

    @Test
    fun `isExpanded is false when progress is below 0_5`() =
        runTest {
            state.progress.snapTo(0.49f)
            assertFalse(state.isExpanded)
        }

    @Test
    fun `isExpanded is false at exactly 0_5`() =
        runTest {
            state.progress.snapTo(0.5f)
            assertFalse(state.isExpanded)
        }

    // ── onDragDelta ─────────────────────────────────────────────────────────────

    @Test
    fun `onDragDelta upward drag increases progress`() =
        runTest {
            state.progress.snapTo(0.5f)
            state.onDragDelta(-200f) // negative = upward = expanding
            assertTrue(state.progress.value > 0.5f)
        }

    @Test
    fun `onDragDelta downward drag decreases progress`() =
        runTest {
            state.progress.snapTo(0.5f)
            state.onDragDelta(200f) // positive = downward = collapsing
            assertTrue(state.progress.value < 0.5f)
        }

    @Test
    fun `onDragDelta clamps progress to 0 when dragging far downward`() =
        runTest {
            state.progress.snapTo(0.5f)
            state.onDragDelta(100_000f) // far beyond screen height
            assertEquals(0f, state.progress.value, 0.001f)
        }

    @Test
    fun `onDragDelta clamps progress to 1 when dragging far upward`() =
        runTest {
            state.progress.snapTo(0.5f)
            state.onDragDelta(-100_000f) // far beyond screen height
            assertEquals(1f, state.progress.value, 0.001f)
        }

    @Test
    fun `onDragDelta has no effect when already at 0 and dragging down`() =
        runTest {
            state.progress.snapTo(0f)
            state.onDragDelta(500f)
            assertEquals(0f, state.progress.value, 0.001f)
        }

    @Test
    fun `onDragDelta has no effect when already at 1 and dragging up`() =
        runTest {
            state.progress.snapTo(1f)
            state.onDragDelta(-500f)
            assertEquals(1f, state.progress.value, 0.001f)
        }

    // ── Dimension updates and rotation/resize ──────────────────────────────

    @Test
    fun `updateDimensions preserves progress value across rotation`() =
        runTest {
            state.progress.snapTo(0.75f)
            val initialProgress = state.progress.value
            state.updateDimensions(screenHeightPx = 1080f, miniPeekPx = 200f)
            assertEquals(initialProgress, state.progress.value, 0.001f)
        }

    @Test
    fun `translateY recalculates correctly after updateDimensions`() =
        runTest {
            state.progress.snapTo(0.5f)
            val newScreenHeight = 1080f
            val newPeekHeight = 200f
            state.updateDimensions(screenHeightPx = newScreenHeight, miniPeekPx = newPeekHeight)
            val expected = (newScreenHeight - newPeekHeight) * (1f - 0.5f)
            assertEquals(expected, state.translateY, 0.001f)
        }

    @Test
    fun `onDragDelta works correctly with updated dimensions`() =
        runTest {
            val newScreenHeight = 1080f
            val newPeekHeight = 200f
            state.updateDimensions(screenHeightPx = newScreenHeight, miniPeekPx = newPeekHeight)
            state.progress.snapTo(0.5f)
            state.onDragDelta(-200f)
            val expected =
                0.5f + (200f / (newScreenHeight - newPeekHeight))
            assertEquals(expected, state.progress.value, 0.001f)
        }

    @Test
    fun `cornerRadius updates after dimension change`() =
        runTest {
            state.progress.snapTo(0.5f)
            state.updateDimensions(screenHeightPx = 1080f, miniPeekPx = 200f)
            val expected = (16f * (1f - 0.5f)).coerceAtLeast(0f)
            assertEquals(expected, state.cornerRadius.value, 0.001f)
        }

    // ── onDragEnd: a fling wins over position ───────────────────────────────

    @Test
    fun `a fast fling up opens the sheet from below halfway`() =
        assertSettles(from = 0.1f, velocityY = -801f, to = 1f)

    @Test
    fun `a fast fling down closes the sheet from above halfway`() =
        assertSettles(from = 0.9f, velocityY = 801f, to = 0f)

    @Test
    fun `a slow release goes to the nearer end, whichever way it moves`() {
        assertSettles(from = 0.49f, velocityY = -800f, to = 0f)
        assertSettles(from = 0.51f, velocityY = 800f, to = 1f)
    }

    @Test
    fun `a release at exactly halfway opens the sheet`() =
        assertSettles(from = 0.5f, velocityY = 0f, to = 1f)

    /** Runs the real settle animation to its end, on a clock that ticks as fast as it is asked. */
    private fun assertSettles(
        from: Float,
        velocityY: Float,
        to: Float,
    ) = runTest {
        state.progress.snapTo(from)
        withContext(InstantFrameClock()) { state.onDragEnd(velocityY) }
        assertEquals(to, state.progress.value, 0.001f)
    }

    private class InstantFrameClock : MonotonicFrameClock {
        private var nanos = 0L

        override suspend fun <R> withFrameNanos(onFrame: (frameTimeNanos: Long) -> R): R {
            nanos += 16_000_000L
            return onFrame(nanos)
        }
    }

    // ── Saver: rotation and process death ───────────────────────────────────

    @Test
    fun `a collapsed sheet comes back collapsed, before updateDimensions`() =
        runTest {
            state.progress.snapTo(0f)
            assertEquals(screenHeightPx - miniPeekPx, saveAndRestore().translateY, 0.001f)
        }

    @Test
    fun `an expanded sheet comes back expanded, before updateDimensions`() =
        runTest {
            state.progress.snapTo(1f)
            assertEquals(0f, saveAndRestore().translateY, 0.001f)
        }

    private fun saveAndRestore(): PlayerSheetState {
        val saver = playerSheetStateSaver(screenHeightPx, miniPeekPx)
        val saved = with(saver) { SaverScope { true }.save(state) }
        return saver.restore(saved!!)!!
    }
}
