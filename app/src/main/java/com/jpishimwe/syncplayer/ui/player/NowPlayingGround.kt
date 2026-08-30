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

val NowPlayingCornerBlockSize: Dp = 48.dp

/**
 * The screen's top half: full-bleed, square, hard-edged. No rounded clip, no card.
 *
 * With a cover this is the cover, cropped to the square. Without one -- and unlike the detail
 * screens, which fall back to the name as a watermark -- the field becomes the PROGRESS itself:
 * played is a lighter tone, remaining is darker, and the playhead is the boundary between them.
 * The name is deliberately absent, because the title directly below is already at 36sp hero scale
 * and repeating it would be the only thing on the screen said twice.
 *
 * The risk this spike exists to test is whether that reads as progress or as a failed image load.
 */
@Composable
fun NowPlayingGround(
    song: Song?,
    progressFraction: Float,
    skin: NowPlayingSkin,
    modifier: Modifier = Modifier,
) {
    val fallback: @Composable () -> Unit = {
        ProgressFieldGround(progressFraction = progressFraction, skin = skin)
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

@Composable
private fun ProgressFieldGround(
    progressFraction: Float,
    skin: NowPlayingSkin,
) {
    val remainder = skin.groundRemainder
    val played = skin.groundPlayed
    val playhead = skin.seamProgress
    val fraction = progressFraction.coerceIn(0f, 1f)
    Box(
        modifier =
            Modifier.fillMaxSize().drawBehind {
                drawRect(remainder)
                val edge = size.width * fraction
                if (edge > 0f) {
                    drawRect(played, size = Size(edge, size.height))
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
