package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing

/**
 * The geometry every list row in the app is built from: the detail screens' R1 (60 / 44 / 14),
 * now the library's too (list-row plan §3). The 44dp lead holds a two-digit track number and a
 * cover in the same column. There is no vertical padding: the content centres in the height, so
 * the trailing 48dp targets measure into the full row and their glyphs draw at 24dp.
 */
object ListRowDefaults {
    /** A minimum: a row is exactly this at the default font scale and grows at large ones. */
    val Height: Dp = 60.dp
    val LeadingSize: Dp = 44.dp
    val LeadingGap: Dp = 14.dp

    /** Between the weighted text block and whatever trails it. */
    val TrailingGap: Dp = Spacing.sm
}

/**
 * The shared row frame: full width, at least [minHeight] tall, the [Spacing.lg] spine, a ripple,
 * and content centred vertically. The row grows when its text needs more, at a large font scale
 * (#183), so anything in it taller than [minHeight] grows it too.
 *
 * [leading] (artwork, collage) sits before [content] with [leadingGap] after it; rows whose
 * leading element shares a baseline with the title (`AlbumTrackRow`'s numeral) pass none and lay
 * it out inside [content].
 *
 * [content] is the rest of the row. It owns its own weighting and trailing elements, because the
 * rows genuinely differ there (a numeral column, a play button, a drag handle) and a slot for
 * each would be one parameter per caller.
 *
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ListRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    minHeight: Dp = ListRowDefaults.Height,
    background: Color = Color.Unspecified,
    // A long-press enters select mode with this row ticked (plan section 5).
    onLongClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null,
    leadingGap: Dp = ListRowDefaults.LeadingGap,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .heightIn(min = minHeight)
                .background(background)
                .combinedClickable(onClick = onClick, onLongClick = onLongClick)
                .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (leading != null) {
            leading()
            Spacer(Modifier.width(leadingGap))
        }
        content()
    }
}

/**
 * The current row's title colour. The accent goes on the title alone -- never the subtitle or the
 * icons -- so a playing row reads as one emphasised line. [useAccent] is false on the player
 * surfaces (the queue), which keep the accent off entirely.
 */
@Composable
fun listRowTitleColor(
    isCurrent: Boolean,
    useAccent: Boolean = true,
): Color =
    if (isCurrent && useAccent) {
        LocalExtendedColorScheme.current.accentColor.color
    } else {
        MaterialTheme.colorScheme.onSurface
    }

/** Bold for the current row's title, regular otherwise. */
fun listRowTitleWeight(isCurrent: Boolean): FontWeight =
    if (isCurrent) FontWeight.Bold else FontWeight.Normal
