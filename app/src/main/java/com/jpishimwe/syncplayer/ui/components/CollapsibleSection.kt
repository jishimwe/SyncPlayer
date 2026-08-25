package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.ExpandMore
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Shuffle
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/** Shuffle/Play-all glyph size -- component geometry, not IconSize (no 18dp step exists). */
private val ActionIconSize = 18.dp

/**
 * Collapse chevron size. Stays fixed rather than growing to a 48dp target: the whole header
 * row already carries the click (task 20b), so this is decorative, not an independent target.
 */
private val ChevronIconSize = 36.dp

/**
 * A section header with Shuffle + Play All actions and an animated
 * expand/collapse chevron. This composable renders only the header —
 * the caller swaps the content beneath it based on [isExpanded].
 *
 * Caller controls state via [isExpanded] / [onToggle] for full hoisting.
 */
@Composable
fun CollapsibleSectionHeader(
    title: String,
    isExpanded: Boolean,
    onShuffle: () -> Unit,
    onPlayAll: () -> Unit,
    onToggle: () -> Unit,
    count: Int? = null,
    modifier: Modifier = Modifier,
) {
    val chevronRotation by animateFloatAsState(
        targetValue = if (isExpanded) 0f else -90f,
        label = "chevron_rotation",
    )

    // A ripple here would cover the whole row -- title, count and both action buttons --
    // rather than reading as one control, so a flat pressed tint stands in for it instead
    // (task 29b). indication stays null; the tint is drawn from the same interaction source.
    val interactionSource = remember { MutableInteractionSource() }
    val isPressed by interactionSource.collectIsPressedAsState()
    val pressedTint = MaterialTheme.colorScheme.onSurface.copy(alpha = if (isPressed) 0.08f else 0f)

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .background(pressedTint)
                .clickable(
                    interactionSource = interactionSource,
                    indication = null,
                    onClick = onToggle,
                ).padding(
                    start = Spacing.lg,
                    end = Spacing.xs,
                    top = Spacing.sm,
                    bottom = Spacing.sm,
                ),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Section header takes the Letter header role exactly (⛑ DECIDED 2026-08-25, task 20c):
        // headlineSmall at weight 200, onSurface at Opacity.inactivePivot — the same object as a
        // Songs letter header, a sticky bar naming the group beneath it.
        Text(
            text = title,
            style = MaterialTheme.typography.headlineSmall.copy(fontWeight = FontWeight.ExtraLight),
            color = MaterialTheme.colorScheme.onSurface.copy(alpha = Opacity.inactivePivot),
            modifier = Modifier.weight(1f),
        )

        if (count != null) {
            Text(
                text = count.toString(),
                style = MonoTabularNumerals,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Spacer(Modifier.width(Spacing.sm))
        }

        // Shuffle -- 48dp is the accessibility touch-target minimum, not spacing (task 27c).
        IconButton(onClick = onShuffle, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = "Shuffle $title",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(ActionIconSize),
            )
        }

        // Play all -- same 48dp touch target as Shuffle above.
        IconButton(onClick = onPlayAll, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Play $title",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(ActionIconSize),
            )
        }

        // Collapse chevron — decorative only. The whole Row already carries the click handler
        // (the Row's own clickable above), so this is not an independent touch target and stays
        // at 36dp rather than growing to 48dp (20b): growing it would add dead space, not access.
        Icon(
            imageVector = Icons.Default.ExpandMore,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier =
                Modifier
                    .size(ChevronIconSize)
                    .padding(Spacing.sm)
                    .rotate(chevronRotation),
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun CollapsibleSectionHeaderExpandedPreview() {
    val fakeSongs = listOf("Bohemian Rhapsody", "Enter Sandman", "Back in Black")
    SyncPlayerTheme(darkTheme = true) {
        Column {
            CollapsibleSectionHeader(
                title = "Rock",
                isExpanded = true,
                onToggle = {},
                onShuffle = {},
                onPlayAll = {},
            )
            fakeSongs.forEach { title ->
                HorizontalDivider()
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.padding(horizontal = Spacing.lg, vertical = Spacing.md),
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun CollapsibleSectionHeaderCollapsedPreview() {
    SyncPlayerTheme(darkTheme = true) {
        CollapsibleSectionHeader(
            title = "Rock",
            isExpanded = false,
            onToggle = {},
            onShuffle = {},
            onPlayAll = {},
        )
    }
}
