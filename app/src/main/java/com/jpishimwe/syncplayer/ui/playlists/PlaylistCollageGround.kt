package com.jpishimwe.syncplayer.ui.playlists

import android.provider.Settings
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import kotlinx.coroutines.delay

/** One flip runs 0 -> 180 in this long, halved and swapped at the 90 crossing. */
private const val FLIP_DURATION_MS = 900

/** How long the loop waits before re-checking when the scheduler has nothing to give. */
private const val FLIP_STALL_MS = 1_000L

/**
 * The mosaic holds its initial assignment this long before the first flip, so arriving on the
 * screen does not immediately trigger one -- the first flip then lands on the same 4-6s cadence
 * as every flip after it, rather than reading as an entry animation.
 */
private const val FLIP_INITIAL_HOLD_MS = 4_000L

/**
 * The album-cover mosaic that is the Living Collage ground.
 *
 * Up to four covers, hard-cut with no gaps, positioned from [collageCells]' fractions against the
 * ground box. The most-played cover takes the most prominent cell ([assignCoversToCells]). The
 * whole ground is cleared from the semantics tree -- decorative, and every cover it shows is
 * already named by a row in the list below.
 *
 * With four cells, two of them flip: one at a time, ~one every 4-6s (after a [FLIP_INITIAL_HOLD_MS]
 * settle on screen entry), driven by the seeded [CollageFlipScheduler] so the sequence is stable
 * per playlist. A flip is a single `Animatable`
 * running 0 -> 180 with [rotationYFor] halving it about the 90 crossing and the cover swapping
 * there -- Compose has no `backface-visibility`, and this is how the same effect is produced
 * without stacking two faces. **Nothing behind the opaque panel animates:** [eligibleCells] gates
 * the flippers on how much of each is still inside the band the seam has not covered, so once
 * pinned only the top tile keeps moving. With two or three covers every cell is anchored and the
 * flip loop never starts.
 *
 * [covers] are the playlist's covers from [usableCovers], best first; the caller only composes this
 * for two or more. [onCoverFailed] reports one that did not load, so the caller can lay the hero
 * out again without it. The mosaic costs no extra IO -- every cover belongs to a song in the list
 * below, so Coil has already cached that bitmap for the row.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
internal fun PlaylistCollageGround(
    playlistId: Long,
    covers: List<String>,
    onCoverFailed: (String) -> Unit,
    height: Dp,
    collapseFraction: () -> Float,
    collageAtRest: () -> Boolean,
    modifier: Modifier = Modifier,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val cells = remember(covers.size) { collageCells(covers.size) }
    val initialCovers = remember(covers) { assignCoversToCells(covers, cells) }

    // Per-cell cover, mutable because the flippers swap theirs. Keyed on initialCovers so a
    // changed playlist reseeds the mosaic, always with one entry per cell.
    val cellCovers =
        remember(initialCovers) { mutableStateListOf<String?>().apply { addAll(initialCovers) } }

    // Keyed like the flip loop below: a changed playlist cancels a flip part-way, and fresh state
    // lands every tile flat instead of leaving one frozen mid-rotation.
    val rotation = remember(playlistId, covers) { Animatable(0f) }
    var flippingCell by remember(playlistId, covers) { mutableIntStateOf(-1) }

    // Android has no prefers-reduced-motion; the platform equivalent is a zero animator duration
    // scale. Compose's own MotionDurationScale would already collapse the flip tween to an instant
    // jump, but it would not stop a delay-driven scheduler from firing, so read the setting
    // directly and never start the loop. The mosaic then renders exactly as the static Wave C2 one.
    val context = LocalContext.current
    val reduceMotion =
        remember {
            Settings.Global.getFloat(
                context.contentResolver,
                Settings.Global.ANIMATOR_DURATION_SCALE,
                1f,
            ) == 0f
        }

    LaunchedEffect(playlistId, covers, reduceMotion) {
        if (reduceMotion || cells.all { it.anchored }) return@LaunchedEffect
        val scheduler = CollageFlipScheduler(playlistId)
        delay(FLIP_INITIAL_HOLD_MS)
        while (true) {
            // Never start a flip while the list is scrolling, a row is being dragged, or the
            // add-songs sheet is open. An in-progress flip finishes; the next one waits for rest.
            if (!collageAtRest()) {
                delay(FLIP_STALL_MS)
                continue
            }
            val onScreen = cellCovers.filterNotNull().toSet()
            val pool = covers.filter { it !in onScreen }
            val plan = scheduler.next(eligibleCells(cells, collapseFraction()), pool)
            if (plan == null) {
                delay(FLIP_STALL_MS)
                continue
            }
            flippingCell = plan.cellIndex
            rotation.snapTo(0f)
            rotation.animateTo(
                targetValue = 180f,
                animationSpec = tween(FLIP_DURATION_MS, easing = MotionTokens.EasingStandard),
            ) {
                // Swap the face at the crossing, once.
                if (value >= 90f && cellCovers[plan.cellIndex] != plan.incomingCover) {
                    cellCovers[plan.cellIndex] = plan.incomingCover
                }
            }
            rotation.snapTo(0f)
            flippingCell = -1
            delay(plan.nextDelayMillis)
        }
    }

    // The whole mosaic is the shared element keyed on the playlist id, mirroring how LibraryTile
    // and AlbumGround key the cover on the album id -- the tile side (PlaylistItem's collage) uses
    // the same "playlist_collage_<id>" key (NAV-02, #66).
    val collageSharedModifier =
        if (sharedTransitionScope != null && animatedVisibilityScope != null) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = "playlist_collage_$playlistId"),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> MotionTokens.SharedElementBoundsSpec },
                )
            }
        } else {
            Modifier
        }

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .then(collageSharedModifier)
                .clearAndSetSemantics {},
    ) {
        BoxWithConstraints {
            val boxWidth = maxWidth
            val boxHeight = maxHeight
            cells.forEachIndexed { index, cell ->
                val isBack = cell.depth == CollageDepth.Back
                Box(
                    modifier =
                        Modifier
                            .offset(x = boxWidth * cell.x, y = boxHeight * cell.y)
                            .size(width = boxWidth * cell.w, height = boxHeight * cell.h)
                            // Back cells carry a small parallax driven by seam travel; Front cells
                            // never move. Read inside the draw lambda so it costs no recomposition.
                            .then(
                                if (isBack) {
                                    Modifier.graphicsLayer {
                                        val p = collageParallax(collapseFraction())
                                        translationY = p.translateYDp.dp.toPx()
                                        scaleX = p.scale
                                        scaleY = p.scale
                                    }
                                } else {
                                    Modifier
                                },
                            ),
                ) {
                    val cover = cellCovers[index]
                    AsyncImage(
                        model = cover,
                        contentDescription = null,
                        // Runs when the request ends in an error; a cancelled one never does.
                        onError = { cover?.let(onCoverFailed) },
                        contentScale = ContentScale.Crop,
                        modifier =
                            if (index == flippingCell) {
                                Modifier.fillMaxSize().graphicsLayer {
                                    rotationY = rotationYFor(rotation.value)
                                    cameraDistance = 8f * density
                                }
                            } else {
                                Modifier.fillMaxSize()
                            },
                    )
                }
            }
        }
    }
}

/**
 * Halves a 0..180 flip about the 90 crossing: 0 -> 90 shows the outgoing face turning away,
 * 90 -> 180 shows the incoming face (swapped at 90) turning back to flat. Never renders the
 * mirrored back of either face, which is what a stacked two-face card would need.
 */
internal fun rotationYFor(progress: Float): Float =
    if (progress <= 90f) progress else progress - 180f
