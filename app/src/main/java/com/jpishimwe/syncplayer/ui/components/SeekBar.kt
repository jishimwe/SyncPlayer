package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.TouchTarget
import com.jpishimwe.syncplayer.util.formatDuration
import com.jpishimwe.syncplayer.util.formatRemainingTime

/**
 * The seam is 3dp, drawn at the very top of a 48dp touch strip.
 *
 * Those two numbers are doing different jobs and must not be reconciled: 3dp is what the artboard
 * draws -- a hairline where the cover meets the panel, not a control sitting in the panel -- and
 * 48dp is the minimum touch target a finger (or an accessibility service) can reliably hit.
 * Drawing the rule at the top of the strip puts it flush against the cover's bottom edge while
 * leaving the rest of the target in the panel, where nothing else is competing for the touch.
 */
private val SeekTrackThickness: Dp = 3.dp
private val SeamTouchHeight: Dp = TouchTarget

/** No thumb. The filled fraction IS the playhead -- see the 2A artboards, both of which omit one. */
@Composable
fun SeekBar(
    currentPosition: Long,
    duration: Long,
    trackColor: Color,
    progressColor: Color,
    labelColor: Color,
    onSeek: (Long) -> Unit,
    formatTime: (Long) -> String,
    modifier: Modifier = Modifier,
) {
    var isDragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var trackWidthPx by remember { mutableFloatStateOf(1f) }

    val safeDuration = duration.coerceAtLeast(1L)
    // derivedStateOf so the drag-state reads (isDragging / dragFraction can change many times
    // between the 500ms position ticks) only invalidate the seam's drawBehind and progress
    // semantics when the displayed fraction actually moves. Keyed on currentPosition /
    // safeDuration because those arrive as plain params, not snapshot state -- the key keeps the
    // derived value from going stale as playback advances (#63).
    val displayFraction by remember(currentPosition, safeDuration) {
        derivedStateOf {
            if (isDragging) dragFraction else progressFraction(currentPosition, safeDuration)
        }
    }
    val displayPosition =
        if (isDragging) {
            (dragFraction * safeDuration).toLong().coerceIn(0L, safeDuration)
        } else {
            currentPosition
        }

    Column(modifier = modifier.fillMaxWidth()) {
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .height(SeamTouchHeight)
                    .onSizeChanged { trackWidthPx = it.width.toFloat().coerceAtLeast(1f) }
                    .pointerInput(safeDuration) {
                        detectTapGestures { offset ->
                            val fraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            onSeek((fraction * safeDuration).toLong())
                        }
                    }.pointerInput(safeDuration) {
                        detectHorizontalDragGestures(
                            onDragStart = { offset ->
                                isDragging = true
                                dragFraction = (offset.x / trackWidthPx).coerceIn(0f, 1f)
                            },
                            onDragEnd = {
                                onSeek((dragFraction * safeDuration).toLong())
                                isDragging = false
                            },
                            onDragCancel = { isDragging = false },
                            onHorizontalDrag = { _, dragAmount ->
                                dragFraction =
                                    (dragFraction + dragAmount / trackWidthPx).coerceIn(0f, 1f)
                            },
                        )
                    }.semantics {
                        progressBarRangeInfo = ProgressBarRangeInfo(displayFraction, 0f..1f)
                        // progressBarRangeInfo + setProgress is what makes an accessibility
                        // service treat this as an adjustable slider. Same fraction -> position
                        // conversion the tap/drag path uses, so a screen reader lands on exactly
                        // the frame a tap at that point would.
                        setProgress { targetFraction ->
                            onSeek(
                                (targetFraction.coerceIn(0f, 1f) * safeDuration)
                                    .toLong()
                                    .coerceIn(0L, safeDuration),
                            )
                            true
                        }
                    },
            contentAlignment = Alignment.TopStart,
        ) {
            Box(
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .height(SeekTrackThickness)
                        .drawBehind {
                            drawRect(trackColor)
                            drawRect(
                                progressColor,
                                size = Size(size.width * displayFraction, size.height),
                            )
                        },
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Text(
                text = formatTime(displayPosition),
                style = MonoTabularNumerals,
                color = labelColor,
            )
            Text(
                text = formatRemainingTime(displayPosition, safeDuration),
                style = MonoTabularNumerals,
                color = labelColor,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF241B14)
@Composable
private fun SeekBarArtDerivedPreview() {
    SyncPlayerTheme(darkTheme = true) {
        SeekBar(
            currentPosition = 158_000L,
            duration = 226_000L,
            trackColor = Color.White.copy(alpha = 0.16f),
            progressColor = Color(0xFFEEB36B),
            labelColor = Color(0xFFB9A894),
            onSeek = {},
            formatTime = ::formatDuration,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF1C1B1B)
@Composable
private fun SeekBarDayOnePreview() {
    SyncPlayerTheme(darkTheme = true) {
        SeekBar(
            currentPosition = 14_000L,
            duration = 172_000L,
            trackColor = Color(0xFF2B2A2A),
            progressColor = Color(0xFFE5E2E1),
            labelColor = Color(0xFF8F8E92),
            onSeek = {},
            formatTime = ::formatDuration,
        )
    }
}
