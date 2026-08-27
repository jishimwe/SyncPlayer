package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import kotlin.math.roundToInt

/**
 * Drives the seam: the line where an opaque panel meets a fixed ground beneath it.
 *
 * Extracted from Album detail's `AlbumSeamState` (the I+H spike) once Artist detail needed the
 * identical mechanism. It knows nothing about albums, artists or playlists -- it takes two pixel
 * values and returns layout helpers, which is what makes the move mechanical: no album- or
 * artist-specific behaviour ever lived here, only the two constructor parameters did.
 *
 * [seamPx] is the panel's top edge, measured from the top of the screen. Scroll first travels the
 * seam from [maxSeamPx] up to [minSeamPx] and only then reaches the scrolling content below, so
 * the ground is never fully covered -- a band of it survives every scroll position. That is the
 * whole idea of the I+H direction.
 *
 * [canCollapseFurther] gates that travel: a `LazyColumn` dispatches pre-scroll whether or not it
 * has anything left to scroll, so without this the seam would consume its full range regardless of
 * how little content there is. Wiring in `lazyListState.canScrollForward` means the seam only
 * rises while the list genuinely has more to reveal -- as it rises the panel grows, the list's
 * viewport grows with it, and once everything fits the flag flips and the seam simply stops. A
 * list that already fits at arrival never moves it at all.
 *
 * Nothing here talks to `PlayerSheetState`. The player sheet's drag is confined to the MiniPlayer
 * strip's own `pointerInput` bounds (`NavGraph.kt`), and the only other `NestedScrollConnection`
 * in the app lives inside the expanded player's content (`NowPlayingScreenContent.kt`), so this
 * connection has no way to compete with it.
 */
@Stable
class DetailSeamState(
    private val maxSeamPx: Float,
    private val minSeamPx: Float,
    private val canCollapseFurther: () -> Boolean,
) {
    var seamPx: Float by mutableFloatStateOf(maxSeamPx)
        private set

    /** 0f on arrival (panel low, ground showing); 1f once the seam is pinned. */
    val collapseFraction: Float
        get() {
            val travel = maxSeamPx - minSeamPx
            return if (travel <= 0f) 1f else ((maxSeamPx - seamPx) / travel).coerceIn(0f, 1f)
        }

    val nestedScrollConnection: NestedScrollConnection =
        object : NestedScrollConnection {
            // Scrolling up: the seam rises first, and only what it cannot absorb reaches the list
            // -- but only while the list still has somewhere to scroll. Once its content already
            // fits the (growing) viewport, further upward drag passes straight through: the list
            // has nothing to consume either, so nothing moves.
            override fun onPreScroll(
                available: Offset,
                source: NestedScrollSource,
            ): Offset =
                if (available.y >= 0f || !canCollapseFurther()) {
                    Offset.Zero
                } else {
                    Offset(0f, travel(available.y))
                }

            // Scrolling down: the list unwinds first, then the seam falls back to arrival.
            override fun onPostScroll(
                consumed: Offset,
                available: Offset,
                source: NestedScrollSource,
            ): Offset = if (available.y <= 0f) Offset.Zero else Offset(0f, travel(available.y))
        }

    private fun travel(delta: Float): Float {
        val before = seamPx
        seamPx = (before + delta).coerceIn(minSeamPx, maxSeamPx)
        return seamPx - before
    }
}

@Composable
fun rememberDetailSeamState(
    maxSeamPx: Float,
    minSeamPx: Float,
    canCollapseFurther: () -> Boolean,
): DetailSeamState =
    remember(maxSeamPx, minSeamPx) { DetailSeamState(maxSeamPx, minSeamPx, canCollapseFurther) }

// ── Modifiers ────────────────────────────────────────────────────────────────
//
// All three read the seam inside a measure or draw lambda rather than in composition. That keeps
// seam travel to the layout and draw phases -- no recomposition per frame -- which matters here
// because smoothness is one of the things being judged.

/** Places the panel with its top edge on the seam, shrinking it to fit below. */
fun Modifier.panelBelowSeam(seamPx: () -> Float): Modifier =
    layout { measurable, constraints ->
        val top = seamPx().roundToInt().coerceIn(0, constraints.maxHeight)
        val height = constraints.maxHeight - top
        val placeable =
            measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(constraints.maxWidth, constraints.maxHeight) { placeable.place(0, top) }
    }

/** Fixes a node's height in pixels, for values that travel with the seam. */
fun Modifier.seamHeight(heightPx: () -> Float): Modifier =
    layout { measurable, constraints ->
        val height = heightPx().roundToInt().coerceAtLeast(0)
        val placeable =
            measurable.measure(constraints.copy(minHeight = height, maxHeight = height))
        layout(placeable.width, height) { placeable.place(0, 0) }
    }

/**
 * Scales a node about its top-left corner and reports the scaled height to its parent.
 *
 * This is how a seam header's title trades between its two sizes. Scaling rather than
 * re-laying-out the text means the trade costs a transform per frame instead of a text measure
 * per frame, and because the reported height shrinks with it, whatever sits underneath follows
 * the title up.
 */
fun Modifier.scaledFromTopStart(scale: () -> Float): Modifier =
    graphicsLayer {
        val s = scale()
        scaleX = s
        scaleY = s
        transformOrigin = TransformOrigin(0f, 0f)
    }.layout { measurable, constraints ->
        val placeable = measurable.measure(constraints)
        layout(placeable.width, (placeable.height * scale()).roundToInt().coerceAtLeast(0)) {
            placeable.place(0, 0)
        }
    }
