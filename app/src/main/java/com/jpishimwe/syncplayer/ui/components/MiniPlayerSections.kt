package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.KeyboardArrowUp
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.theme.AppShapes
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.MetaLabelSmall
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.TouchTarget

// Sub-composables for MiniPlayer.kt (issue #37 split): the cover, the two bands, and the seek
// seam. Split out along the seam the queue rebuild used: composable / sections / helpers.

/** The unfilled seek track's height. Only [MiniPlayerSeam] itself needs it. */
private val SeamHeight: Dp = 3.dp

/** The disc that stands in for missing art, sized against the 80dp square, not IconSize. */
private val CoverFallbackGlyphSize: Dp = 30.dp

/**
 * Transport controls. [ControlSize] is 2A's `FlatControl` drawn geometry -- an exact 40dp square,
 * no IconButton inflation. [ControlTouchSize] is the invisible hit target wrapped around it: 48dp,
 * the Material / accessibility-scanner minimum. The glyph and the play block stay 40dp; only the
 * tappable area grows. DRIFT-4.
 */
private val ControlSize: Dp = IconSize.xl
private val ControlTouchSize: Dp = TouchTarget
private val ControlGap: Dp = Spacing.xs

private val NextTitleSize = 13.sp
private val NextChevronSize: Dp = 16.dp

/** The disc that stands in for missing or unloaded art. */
const val MINI_PLAYER_COVER_FALLBACK_TEST_TAG = "mini_player_cover_fallback"

/**
 * The hard 80dp square. Missing art draws the disc on a container ground rather than nothing at
 * all -- the bar's own day-one state, and until now a plain gap where a cover should be.
 *
 * A null URI is branched on rather than handed to Coil: the error slot would carry it, but only
 * as a failed request, and the loading slot would flicker through first.
 */
@Composable
internal fun MiniPlayerCover(
    albumArtUri: String?,
    modifier: Modifier = Modifier,
) {
    Box(modifier = modifier.clip(AppShapes.none)) {
        if (albumArtUri == null) {
            MiniPlayerCoverFallback(Modifier.fillMaxSize())
        } else {
            SubcomposeAsyncImage(
                model = albumArtUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                loading = { MiniPlayerCoverFallback(Modifier.fillMaxSize()) },
                error = { MiniPlayerCoverFallback(Modifier.fillMaxSize()) },
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@Composable
private fun MiniPlayerCoverFallback(modifier: Modifier = Modifier) {
    Box(
        modifier =
            modifier
                .testTag(MINI_PLAYER_COVER_FALLBACK_TEST_TAG)
                .background(MaterialTheme.colorScheme.surfaceContainer),
        contentAlignment = Alignment.Center,
    ) {
        Icon(
            imageVector = Icons.Default.Album,
            contentDescription = null,
            modifier = Modifier.size(CoverFallbackGlyphSize),
            tint = MaterialTheme.colorScheme.outlineVariant,
        )
    }
}

/**
 * Title, remaining time, and two transport blocks.
 *
 * [stacked] is the no-queue layout: with the NEXT band gone the band is 77dp rather than 48dp, and
 * the meta drops under the title instead of sitting beside it, which is what the day-one artboard
 * draws. Inline in a 77dp band leaves a single line floating in the middle of the bar.
 */
@Composable
internal fun MiniPlayerNowBand(
    title: String,
    remaining: String,
    isPlaying: Boolean,
    stacked: Boolean,
    onEvent: (PlayerEvent) -> Unit,
    modifier: Modifier = Modifier,
) {
    Row(
        modifier = modifier.padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.md),
    ) {
        if (stacked) {
            Column(modifier = Modifier.weight(1f)) {
                MiniPlayerTitle(title)
                Spacer(Modifier.height(Spacing.xs))
                MiniPlayerRemaining(remaining)
            }
        } else {
            MiniPlayerTitle(title, Modifier.weight(1f))
            MiniPlayerRemaining(remaining)
        }

        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(ControlGap),
        ) {
            // 48dp hit targets (Material's minimum) wrapped around 40dp of drawn control -- see
            // ControlTouchSize / ControlSize. The play block stays filled in both states: the glyph
            // and the seam carry playing/paused, and a block that empties out reads as disabled.
            Box(
                modifier =
                    Modifier
                        .size(ControlTouchSize)
                        .clickable { onEvent(PlayerEvent.PlayPause) },
                contentAlignment = Alignment.Center,
            ) {
                Box(
                    modifier =
                        Modifier
                            .size(ControlSize)
                            .clip(AppShapes.none)
                            .background(MaterialTheme.colorScheme.onSurface),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        imageVector =
                            if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                        contentDescription =
                            stringResource(if (isPlaying) R.string.cd_pause else R.string.cd_play),
                        modifier = Modifier.size(IconSize.md),
                        tint = MaterialTheme.colorScheme.surface,
                    )
                }
            }
            Box(
                modifier =
                    Modifier
                        .size(ControlTouchSize)
                        .clickable { onEvent(PlayerEvent.SkipToNext) },
                contentAlignment = Alignment.Center,
            ) {
                Icon(
                    imageVector = Icons.Default.SkipNext,
                    contentDescription = stringResource(R.string.cd_skip_next),
                    modifier = Modifier.size(IconSize.md),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun MiniPlayerTitle(
    title: String,
    modifier: Modifier = Modifier,
) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.onSurface,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}

@Composable
private fun MiniPlayerRemaining(remaining: String) {
    Text(
        text = remaining,
        style = MetaLabelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        maxLines = 1,
    )
}

/**
 * The seek bar, which is also the boundary between the two bands.
 *
 * Non-interactive -- no thumb, no pointer input -- but it keeps the progress semantics the old
 * underline carried, and unlike that underline it is drawn at every position, so the track itself
 * still marks the boundary at 0:00.
 */
@Composable
internal fun MiniPlayerSeam(
    fraction: Float,
    track: Color,
    fill: Color,
) {
    Box(
        modifier =
            Modifier
                .fillMaxWidth()
                .height(SeamHeight)
                .testTag(MINI_PLAYER_SEAM_TEST_TAG)
                .background(track)
                .semantics {
                    progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth(fraction)
                    .height(SeamHeight)
                    .testTag(MINI_PLAYER_SEAM_FILL_TEST_TAG)
                    .background(fill),
        )
    }
}

/**
 * What plays next, and the whole band is the tap target that opens the queue -- the same
 * disclosure 2A's up-next strip offers, in the same words.
 *
 * It is omitted entirely when nothing is queued rather than held open as an empty slot; see the
 * band constants in MiniPlayer.kt for what the bar does with the height it gets back.
 */
@Composable
internal fun MiniPlayerNextBand(
    nextTitle: String,
    upNextCount: Int,
    onOpenQueue: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val openQueueLabel = stringResource(R.string.cd_mini_open_queue)
    val scheme = MaterialTheme.colorScheme
    Row(
        modifier =
            modifier
                .clickable(onClickLabel = openQueueLabel, onClick = onOpenQueue)
                .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
    ) {
        Text(
            text = stringResource(R.string.mini_player_next),
            style = MetaLabelSmall,
            color = scheme.outline,
            maxLines = 1,
        )
        Text(
            text = nextTitle,
            style = MaterialTheme.typography.bodyMedium.copy(fontSize = NextTitleSize),
            color = scheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f),
        )
        Text(
            text = pluralStringResource(R.plurals.mini_player_queued, upNextCount, upNextCount),
            style = MetaLabelSmall,
            color = scheme.outline,
            maxLines = 1,
        )
        Icon(
            imageVector = Icons.Default.KeyboardArrowUp,
            // The band's own click label already names the action; a description here would give
            // TalkBack two nodes for one target.
            contentDescription = null,
            modifier = Modifier.size(NextChevronSize),
            tint = scheme.outline,
        )
    }
}
