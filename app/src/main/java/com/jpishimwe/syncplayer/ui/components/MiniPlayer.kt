package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerEvent
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.theme.AppShapes
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing
import java.util.Locale

// Referenced by other files for bottom padding calculations.
// Full-bleed: the pill's own margin is gone, so peek == the bar's content height.
// The navigation-bar inset is added separately where it's needed (NavGraph.kt).
val MiniPlayerHeight = 80.dp
val MiniPlayerPeek = MiniPlayerHeight

private val HairlineWidth = 1.dp
private val ProgressUnderlineHeight = 2.dp

/** Album art -- component geometry, not IconSize (56dp is not one of its four steps). */
private val MiniPlayerArtSize = 56.dp

/** Outer tap target for the play/pause button -- matches the 54dp in 27c's named-literal list. */
private val PlayPauseButtonSize = 54.dp

@Composable
fun MiniPlayer(
    uiState: PlayerUiState,
    onEvent: (PlayerEvent) -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    navigationBarInset: Dp = 0.dp,
) {
    val isActive = uiState.currentSong != null
    val isPlaying = uiState.playbackState == PlaybackState.PLAYING

    val fraction = progressFraction(uiState.currentPosition, uiState.duration)
    val upNext = upNextCount(uiState.queue.size, uiState.currentQueueIndex)
    val secondLineText =
        if (isActive) {
            buildMiniPlayerSecondLine(
                remainingTime = formatRemainingTime(uiState.currentPosition, uiState.duration),
                upNextCount = upNext,
                upNextText = stringResource(R.string.mini_player_up_next, upNext),
            )
        } else {
            ""
        }

    val hairlineColor = MaterialTheme.colorScheme.outlineVariant
    val openNowPlayingLabel = stringResource(R.string.cd_open_now_playing)

    // Full-bleed, opaque bar. The nav-bar inset is blank space below the content
    // so the background still paints behind the gesture bar without controls sitting under it.
    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clip(AppShapes.none)
                .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                .drawBehind {
                    drawLine(
                        color = hairlineColor,
                        start = Offset(0f, 0f),
                        end = Offset(size.width, 0f),
                        strokeWidth = HairlineWidth.toPx(),
                    )
                },
    ) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(MiniPlayerHeight)
                    .clickable(onClickLabel = openNowPlayingLabel, onClick = onClick),
        ) {
            Row(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        // Spacing.lg, not the 8dp this used to be (task 27e): the mini player
                        // was the last element off the shared 16dp spine -- pivot, rows, strip
                        // and tiles all sit at Spacing.lg already.
                        .padding(horizontal = Spacing.lg, vertical = 0.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                // Album art — 56x56 with rounded corners
                AsyncImage(
                    model = uiState.currentSong?.albumArtUri,
                    contentDescription = null,
                    modifier =
                        Modifier
                            .size(MiniPlayerArtSize)
                            .clip(AppShapes.subtle),
                )

                Spacer(Modifier.width(Spacing.md))

                // Track info — title / remaining time · up next count
                Column(
                    modifier = Modifier.weight(1f),
                ) {
                    Text(
                        text = uiState.currentSong?.title ?: "",
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = secondLineText,
                        style = MonoTabularNumerals,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                // Controls: skip prev | play/pause | skip next
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(0.dp),
                ) {
                    // Skip previous
                    IconButton(
                        onClick = { onEvent(PlayerEvent.SkipToPrevious) },
                        modifier = Modifier.size(IconSize.xl),
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipPrevious,
                            contentDescription = "Previous",
                            modifier = Modifier.size(IconSize.md),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }

                    // Play/Pause — accent-tinted background when active
                    IconButton(
                        onClick = { onEvent(PlayerEvent.PlayPause) },
                        modifier = Modifier.size(PlayPauseButtonSize),
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(IconSize.xl)
                                    // 8dp corner: not on the Spacing/IconSize scales and no
                                    // AppShapes entry matches it either -- left as a literal.
                                    .clip(RoundedCornerShape(8.dp))
                                    .background(
                                        if (isActive) {
                                            LocalExtendedColorScheme.current.accentColor.color
                                                .copy(alpha = 0.15f)
                                        } else {
                                            MaterialTheme.colorScheme.surfaceVariant.copy(
                                                alpha = 0.3f,
                                            )
                                        },
                                    ),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector =
                                    if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                                contentDescription = if (isPlaying) "Pause" else "Play",
                                modifier = Modifier.size(IconSize.lg),
                                tint =
                                    if (isActive) {
                                        LocalExtendedColorScheme.current.accentColor.color
                                    } else {
                                        MaterialTheme.colorScheme.onSurface
                                    },
                            )
                        }
                    }

                    // Skip next
                    IconButton(
                        onClick = { onEvent(PlayerEvent.SkipToNext) },
                        modifier = Modifier.size(IconSize.xl),
                    ) {
                        Icon(
                            imageVector = Icons.Default.SkipNext,
                            contentDescription = "Next",
                            modifier = Modifier.size(IconSize.md),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                }
            }

            // Progress underline — full bar width, drawn as the bar's bottom edge.
            // Non-interactive: no thumb, no pointerInput. Only moves while playing
            // (position updates poll only when isPlaying), so the numeric second line
            // is the fallback that keeps it interpretable at rest.
            if (isActive) {
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.BottomStart)
                            .fillMaxWidth(fraction)
                            .height(ProgressUnderlineHeight)
                            .background(LocalExtendedColorScheme.current.accentColor.color)
                            .semantics {
                                progressBarRangeInfo = ProgressBarRangeInfo(fraction, 0f..1f)
                            },
                )
            }
        }

        if (navigationBarInset > 0.dp) {
            Spacer(Modifier.height(navigationBarInset))
        }
    }
}

// ── Pure helpers — unit-tested in MiniPlayerTest ──────────────────────────────

/** `currentPosition / duration`, guarded against `duration == 0` (division by zero / NaN). */
internal fun progressFraction(
    currentPosition: Long,
    duration: Long,
): Float {
    val safeDuration = duration.coerceAtLeast(1L)
    return (currentPosition.toFloat() / safeDuration.toFloat()).coerceIn(0f, 1f)
}

/**
 * Songs remaining in the queue after the current one. `currentQueueIndex` defaults to -1
 * (nothing loaded yet), which must read as 0 — not `queueSize` — so the segment is omitted
 * rather than showing one too many.
 */
internal fun upNextCount(
    queueSize: Int,
    currentQueueIndex: Int,
): Int {
    if (currentQueueIndex < 0) return 0
    return (queueSize - currentQueueIndex - 1).coerceAtLeast(0)
}

/** Time remaining until the track ends, e.g. "-1:44". Guarded the same way as [progressFraction]. */
internal fun formatRemainingTime(
    currentPosition: Long,
    duration: Long,
): String {
    val safeDuration = duration.coerceAtLeast(1L)
    val remainingMs = (safeDuration - currentPosition).coerceIn(0L, safeDuration)
    val totalSeconds = remainingMs / 1000
    val hours = totalSeconds / 3600
    val minutes = (totalSeconds % 3600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        String.format(Locale.getDefault(), "-%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.getDefault(), "-%d:%02d", minutes, seconds)
    }
}

/** Combines the remaining time with the up-next count, omitting the segment entirely at 0. */
internal fun buildMiniPlayerSecondLine(
    remainingTime: String,
    upNextCount: Int,
    upNextText: String,
): String =
    if (upNextCount > 0) {
        "$remainingTime · $upNextText"
    } else {
        remainingTime
    }
