package com.jpishimwe.syncplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song

/** The corner blocks' scrim over the cover -- rgba(20,19,19,.86) on the artboard. */
private const val CORNER_BLOCK_SCRIM_ALPHA = 0.86f

/** The day-one playhead: a hard 2dp rule on the boundary, not a thumb. */
private val PlayheadWidth: Dp = 2.dp

/** The wash steps once per band, top to bottom. Five, as the 2D artboard stepped it. */
private const val WASH_BANDS = 5

/**
 * How far each played band is lifted toward `onSurface`. Applied to every band equally so progress
 * reads as one uniform brightening down the whole staircase, not a lift that fades out at one end.
 */
private const val PLAYED_LIFT = 0.14f

val NowPlayingCornerBlockSize: Dp = 48.dp

/**
 * The screen's top half: full-bleed, square, hard-edged. No rounded clip, no card.
 *
 * With a cover this is the cover, cropped to the square. Without one -- and unlike the detail
 * screens, which fall back to the name as a watermark -- the field becomes a stepped wash carrying
 * progress. The name is deliberately absent, because the title directly below is already at 36sp
 * hero scale and repeating it would be the only thing on the screen said twice.
 *
 * The risk this spike existed to test has been answered, and the answer was no. The first pass drew
 * the day-one field as two flat tones, which at 0:00 collapses to a single near-black rectangle
 * exactly where a cover would be -- a failed image load, not a design. See [SteppedWashGround] for
 * the staircase that replaced it, and why its structure still reads at zero when there is no
 * played portion to carry it.
 */
@Composable
fun NowPlayingGround(
    song: Song?,
    progressFraction: Float,
    skin: NowPlayingSkin,
    modifier: Modifier = Modifier,
) {
    val fallback: @Composable () -> Unit = {
        SteppedWashGround(progressFraction = progressFraction, playhead = skin.seamProgress)
    }
    SubcomposeAsyncImage(
        model = song?.albumArtUri,
        contentDescription = stringResource(R.string.cd_album_art, song?.album.orEmpty()),
        contentScale = ContentScale.Crop,
        modifier = modifier,
        // Both slots, not just error: a null model resolves instantly, and a loading spinner over
        // a full-bleed square is exactly the "something is broken" read the field is avoiding.
        loading = { fallback() },
        error = { fallback() },
    )
}

/**
 * Day one, at any position including zero: a hard-edged vertical staircase.
 *
 * The ramp is stepped evenly between two theme anchors -- `surfaceContainerLowest` to
 * `surfaceBright` -- rather than picked from the raw container ladder, whose middle rungs
 * (`surfaceContainer` and `surfaceContainerLow`) sit four values apart and read as one flat block.
 * Evenly spaced, each band clears the next by roughly ten values, which is enough for the staircase
 * to read as deliberate structure even at 0:00 when nothing is lifted -- the state the previous
 * two-tone field could not survive. No value comes from the song, so the field is identical for
 * every track and cannot be mistaken for a cover that failed to load.
 *
 * It runs dark at the top and lightens toward the seam. That direction does two things: the bright
 * end is a thin band above the seek bar instead of a large rectangle at the top, which is the shape
 * a failed image takes; and the scrimmed corner blocks now sit on the darkest band, so they no
 * longer cut a lighter header-bar seam across the first step.
 *
 * The played side is every band lifted the same fraction toward `onSurface`, so progress brightens
 * the whole staircase uniformly from the left. The 2dp playhead is drawn only once there is a
 * played portion -- at 0:00 a rule pinned to the far-left edge reads as a stray border, and the
 * seam directly beneath already states the position precisely.
 */
@Composable
private fun SteppedWashGround(
    progressFraction: Float,
    playhead: Color,
) {
    val scheme = MaterialTheme.colorScheme
    val remaining =
        List(WASH_BANDS) { band ->
            lerp(
                scheme.surfaceContainerLowest,
                scheme.surfaceBright,
                band / (WASH_BANDS - 1f),
            )
        }
    val played = remaining.map { lerp(it, scheme.onSurface, PLAYED_LIFT) }
    val fraction = progressFraction.coerceIn(0f, 1f)
    Box(
        modifier =
            Modifier.fillMaxSize().drawBehind {
                val edge = size.width * fraction
                repeat(WASH_BANDS) { band ->
                    // Bands are cut from running boundaries rather than a rounded height, so the
                    // last one lands exactly on the bottom edge and no seam of panel shows through.
                    val top = size.height * band / WASH_BANDS
                    val bottom = size.height * (band + 1) / WASH_BANDS
                    drawRect(
                        remaining[band],
                        topLeft = Offset(0f, top),
                        size = Size(size.width, bottom - top),
                    )
                    if (edge > 0f) {
                        drawRect(
                            played[band],
                            topLeft = Offset(0f, top),
                            size = Size(edge, bottom - top),
                        )
                    }
                }
                if (edge > 0f) {
                    val playheadPx = PlayheadWidth.toPx()
                    drawRect(
                        playhead,
                        topLeft = Offset(edge.coerceAtMost(size.width - playheadPx), 0f),
                        size = Size(playheadPx, size.height),
                    )
                }
            },
    )
}

/** A 48dp square of scrimmed ground with one glyph. Overlays the cover's corners. */
@Composable
fun NowPlayingCornerBlock(
    icon: ImageVector,
    contentDescription: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    Box(
        modifier =
            modifier
                .size(NowPlayingCornerBlockSize)
                .background(
                    MaterialTheme.colorScheme.background.copy(alpha = CORNER_BLOCK_SCRIM_ALPHA),
                ).clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = icon,
            contentDescription = contentDescription,
            modifier = Modifier.size(24.dp),
            tint = MaterialTheme.colorScheme.onSurface,
        )
    }
}
