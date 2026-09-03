package com.jpishimwe.syncplayer.ui.player

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.AnimationVector2D
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.Velocity
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch
import kotlin.math.abs

// The two gestures the expanded player owns, lifted out of the screen unchanged. They are here
// for length, not for reuse -- 2A added a bottom-anchored transport group and a derived skin to a
// file that was already at its limit, and the gesture plumbing is the part with no bearing on how
// the screen looks. Nothing about the behaviour changed in the move.

/**
 * Drag down to dismiss the sheet; fling up at the bottom to open the queue.
 *
 * The content is a `verticalScroll` column, so the sheet only gets the drag when the column is
 * already at its top -- otherwise a downward drag would dismiss the player mid-scroll.
 */
@Composable
fun rememberSheetScrollConnection(
    scrollState: ScrollState,
    onSheetDrag: (deltaY: Float) -> Unit,
    onSheetDragEnd: (velocityY: Float) -> Unit,
    onFlingUp: () -> Unit,
): NestedScrollConnection {
    // Wrapped in rememberUpdatedState (as onFlingUp already was) so the connection object itself
    // can be keyed on `scrollState` alone -- these three all arrive as freshly allocated lambdas
    // from NavGraph on every recomposition (it recomposes on every playback-position tick), and
    // keying `remember` on them defeated the remember entirely, rebuilding the NestedScrollConnection
    // on every tick (#63).
    val sheetDrag = rememberUpdatedState(onSheetDrag)
    val sheetDragEnd = rememberUpdatedState(onSheetDragEnd)
    val flingUp = rememberUpdatedState(onFlingUp)
    return remember(scrollState) {
        object : NestedScrollConnection {
            // Set whenever onPreScroll actually drags the sheet during this gesture, so onPreFling
            // knows to settle it even when the release velocity doesn't clearly say "open" or
            // "close" (GST-01). Cleared once consumed, so an ordinary content scroll -- which never
            // sets it -- still falls through to Velocity.Zero and flings normally.
            var didDragSheet = false

            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset {
                if (available.y > 0f && scrollState.value == 0) {
                    didDragSheet = true
                    sheetDrag.value(available.y)
                    return available.copy(x = 0f)
                }
                return Offset.Zero
            }

            override suspend fun onPreFling(available: Velocity): Velocity {
                if (available.y < 0f && scrollState.value == scrollState.maxValue) {
                    flingUp.value()
                    return available
                }
                // Always settle a gesture that dragged the sheet, regardless of the release
                // velocity's sign: a drag released near zero -- or one that reverses direction
                // right before lift-off -- must still resolve to open or closed rather than
                // stranding the sheet wherever the finger left it. PlayerSheetState.onDragEnd
                // already falls back to the nearer anchor when velocity is below its threshold.
                if (didDragSheet) {
                    didDragSheet = false
                    sheetDragEnd.value(available.y)
                    return available
                }
                return Velocity.Zero
            }
        }
    }
}

/**
 * Drag left or right to skip. [artOffset] is shared with the ground's `graphicsLayer`, which is
 * what makes the cover tilt and recede under the finger rather than the gesture being invisible.
 *
 * Only active when the sheet is fully expanded, so a skip cannot fire while it is still opening.
 */
fun Modifier.swipeToSkip(
    enabled: Boolean,
    artOffset: Animatable<Offset, AnimationVector2D>,
    thresholdPx: Float,
    scope: CoroutineScope,
    onSkipNext: () -> Unit,
    onSkipPrevious: () -> Unit,
): Modifier =
    pointerInput(enabled) {
        if (!enabled) return@pointerInput
        detectHorizontalDragGestures(
            onDragStart = { scope.launch { artOffset.snapTo(Offset.Zero) } },
            onHorizontalDrag = { change, dragAmount ->
                change.consume()
                scope.launch { artOffset.snapTo(artOffset.value + Offset(dragAmount, 0f)) }
            },
            onDragEnd = {
                val dx = artOffset.value.x
                if (abs(dx) > thresholdPx) {
                    if (dx < 0) onSkipNext() else onSkipPrevious()
                    scope.launch {
                        val exit = Offset(x = (dx / abs(dx)) * thresholdPx * 3f, y = 0f)
                        artOffset.animateTo(exit, MotionTokens.SwipeExitFling)
                        artOffset.snapTo(Offset.Zero)
                    }
                } else {
                    scope.launch {
                        artOffset.animateTo(Offset.Zero, MotionTokens.SnapBackSpring)
                    }
                }
            },
            onDragCancel = {
                scope.launch { artOffset.animateTo(Offset.Zero, MotionTokens.SnapBackSpring) }
            },
        )
    }
