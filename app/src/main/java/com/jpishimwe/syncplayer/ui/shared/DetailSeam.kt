package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.NestedScrollConnection
import androidx.compose.ui.input.nestedscroll.NestedScrollSource
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.IconSize
import kotlin.math.roundToInt

// ── Seam geometry ────────────────────────────────────────────────────────────
//
// The numbers the I+H detail screens (Album, Artist, Playlist) share. They were private copies in
// three files -- `DetailSeam.kt` extracted the seam machinery but left the seam constants behind,
// which is how GRID-1's sibling drift happened for `LetterHeader` (DEBT-2, issue #36). One
// definition now, beside the machinery it drives.
//
// Seam positions are fractions of viewport height, not fixed dp: the artboards are 360x760 (2.11)
// and the device is 450x965 (2.14), close enough that a fraction preserves the composition where
// fixed dp would not. Both come straight off the artboards -- 470/760 and 168/760.
//
// History detail deliberately does NOT use these: it measures against its pager-page viewport, not
// the full screen, so it keeps its own 272f/628f and 120f/628f (see HistoryTabScreen.kt).

internal const val ARRIVAL_SEAM_FRACTION = 0.618f
internal const val PINNED_SEAM_FRACTION = 0.221f

/**
 * The ground is drawn at [ARRIVAL_SEAM_FRACTION] of viewport height, but only its top
 * [PINNED_SEAM_FRACTION] survives once the seam is pinned -- everything below that is where the
 * panel always sits. This is that surviving band, as a fraction of the ground's own height, so
 * anything placed inside it (the coverless watermark) stays visible at every scroll position.
 */
internal const val GROUND_SURVIVING_BAND_FRACTION = PINNED_SEAM_FRACTION / ARRIVAL_SEAM_FRACTION

/** The accent rule drawn where the panel meets the ground. */
internal val SeamThickness: Dp = 2.dp

// The straddling play block's top edge is locked [BlockTopAboveSeam] above the seam at every
// scroll position; only its height changes, from [BlockHeightArrival] to [BlockHeightPinned].
// [BlockTopAboveSeam] == [BlockHeightPinned] by design: it makes the pinned block's bottom edge
// land exactly on the seam (zero overhang), which is what stops it covering the first track row
// once collapsed. Both are 48dp, not 40 -- the pinned block is a real touch target and 40dp was
// under the Material / accessibility-scanner minimum. DRIFT-4.
internal val BlockTopAboveSeam: Dp = 48.dp
internal val BlockWidth: Dp = 56.dp
internal val BlockHeightArrival: Dp = 56.dp
internal val BlockHeightPinned: Dp = 48.dp

internal val CornerBlockWidth: Dp = 52.dp
internal val CornerBlockHeight: Dp = 48.dp

/** The scrim the corner blocks are cut from. Hard-edged, never a disc. */
internal const val BLOCK_SCRIM_ALPHA = 0.86f

// ── Seam header layout ───────────────────────────────────────────────────────
//
// The padding and pinned-title scale every seam header (Album, Artist, History, Playlist) shared
// as a private copy. One definition now.

/** Both artboards trade the pivot's 36sp display size for a 17sp pinned line. */
internal const val PINNED_TITLE_SCALE = 17f / 36f
internal val HeaderTopPadding: Dp = 18.dp
internal val HeaderBottomPadding: Dp = 12.dp

/** Gap below the title in the seam headers whose meta line is a single row (Album, Artist, Playlist). */
internal val TitleToMetaGap: Dp = 10.dp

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
): DetailSeamState {
    val gate by rememberUpdatedState(canCollapseFurther)
    return remember(maxSeamPx, minSeamPx) { DetailSeamState(maxSeamPx, minSeamPx) { gate() } }
}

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

// ── Seam blocks ──────────────────────────────────────────────────────────────
//
// The hard-edged control blocks the I+H detail screens cut from the seam: the corner scrim
// buttons and the straddling play/action block. They were private copies, byte-identical, in
// Album, Artist and Playlist detail (VIS-33, #36's sibling drift again). One definition now,
// beside the geometry it reads.

/** A fixed-size corner button, cut from the [BLOCK_SCRIM_ALPHA] scrim. */
@Composable
internal fun CornerBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
) {
    HardBlock(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        container = MaterialTheme.colorScheme.background.copy(alpha = BLOCK_SCRIM_ALPHA),
        tint = MaterialTheme.colorScheme.onSurface,
        modifier = Modifier.width(CornerBlockWidth).height(CornerBlockHeight),
    )
}

/** Height comes from the parent Row, which travels with the seam. */
@Composable
internal fun ActionBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    container: Color,
    tint: Color,
) {
    HardBlock(
        onClick = onClick,
        icon = icon,
        contentDescription = contentDescription,
        container = container,
        tint = tint,
        modifier = Modifier.width(BlockWidth).fillMaxHeight(),
    )
}

@Composable
internal fun HardBlock(
    onClick: () -> Unit,
    icon: ImageVector,
    contentDescription: String,
    container: Color,
    tint: Color,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .background(container, RectangleShape)
                .clickable(onClick = onClick, role = Role.Button),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            tint = tint,
            modifier = Modifier.size(IconSize.sm),
        )
    }
}
