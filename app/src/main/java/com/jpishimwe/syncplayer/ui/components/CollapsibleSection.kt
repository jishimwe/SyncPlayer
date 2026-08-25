package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.effect.noRippleClickable
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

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

    Row(
        modifier =
            Modifier
                .fillMaxWidth()
                .noRippleClickable { onToggle() }
                .padding(start = 16.dp, end = 4.dp, top = 8.dp, bottom = 8.dp),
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

        // Shuffle
        IconButton(onClick = onShuffle, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.Shuffle,
                contentDescription = "Shuffle $title",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }

        // Play all
        IconButton(onClick = onPlayAll, modifier = Modifier.size(48.dp)) {
            Icon(
                imageVector = Icons.Default.PlayArrow,
                contentDescription = "Play $title",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(18.dp),
            )
        }

        // Collapse chevron — decorative only. The whole Row already carries the click handler
        // (noRippleClickable above), so this is not an independent touch target and stays at
        // 36dp rather than growing to 48dp (20b): growing it would add dead space, not access.
        Icon(
            imageVector = Icons.Default.ExpandMore,
            contentDescription = if (isExpanded) "Collapse" else "Expand",
            tint = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.6f),
            modifier =
                Modifier
                    .size(36.dp)
                    .padding(8.dp)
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
                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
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
