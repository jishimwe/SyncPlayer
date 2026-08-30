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
 * what replaced it, and why the replacement holds at zero.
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
 * Every value is a shipped surface token and none of them come from the song, so the field is the
 * same for every track and cannot be mistaken for a picture that failed to arrive. The unplayed
 * ramp is the theme's container ladder top to bottom -- surfaceContainerHighest, High, Container,
 * Low, Lowest -- which is the ramp Direction 2D drew, and the played side is that same ladder
 * lifted exactly one rung, so progress reads as the whole staircase brightening from the left
 * rather than as a second colour laid over it. At 0:00 nothing is lifted and what remains is the
 * pure ramp: deliberate, and the one state the previous two-tone field could not survive.
 *
 * The ramp's own rungs are as close as four values apart, so the 2dp playhead is what actually
 * carries the position. That is deliberate -- the wash is the ground, not the readout, and the
 * seam directly beneath it already states progress precisely.
 */
@Composable
private fun SteppedWashGround(
    progressFraction: Float,
    playhead: Color,
) {
    val scheme = MaterialTheme.colorScheme
    val remaining =
        listOf(
            scheme.surfaceContainerHighest,
            scheme.surfaceContainerHigh,
            scheme.surfaceContainer,
            scheme.surfaceContainerLow,
            scheme.surfaceContainerLowest,
        )
    val played =
        listOf(
            scheme.surfaceBright,
            scheme.surfaceContainerHighest,
            scheme.surfaceContainerHigh,
            scheme.surfaceContainer,
            scheme.surfaceContainerLow,
        )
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
                val playheadPx = PlayheadWidth.toPx()
                drawRect(
                    playhead,
                    topLeft = Offset(edge.coerceAtMost(size.width - playheadPx), 0f),
                    size = Size(playheadPx, size.height),
                )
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
