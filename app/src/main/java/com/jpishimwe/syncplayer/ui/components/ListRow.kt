package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing

/**
 * The geometry every list row in the app is built from, in one place.
 *
 * Two families exist and are named apart on purpose. The library rows (`SongItem`,
 * `PlaylistItem`) predate the detail-screen spikes; Album and Artist detail (Directions I / IH)
 * were drawn later on their own numbers. Whether the library rows move onto the detail geometry
 * is an open canvas decision -- until it is made, both sets live here so the drift is visible
 * rather than scattered across four files.
 */
object ListRowDefaults {
    /** Library rows: [LeadingSize] plus [VerticalPadding] above and below. */
    val Height: Dp = 64.dp
    val VerticalPadding: Dp = Spacing.md
    val LeadingSize: Dp = IconSize.xl
    val LeadingGap: Dp = Spacing.md

    /** Album and Artist detail rows: no vertical padding, the content centres in the height. */
    val DetailHeight: Dp = 60.dp
    val DetailLeadingSize: Dp = 44.dp
    val DetailLeadingGap: Dp = 14.dp

    /** Between the weighted text block and whatever trails it. */
    val TrailingGap: Dp = Spacing.sm
}

/**
 * The shared row frame: full width, fixed height, the [Spacing.lg] spine, a ripple, and content
 * centred vertically. [leading] (artwork, collage) sits before [content] with [leadingGap] after
 * it; rows whose leading element shares a baseline with the title (`AlbumTrackRow`'s numeral)
 * pass none and lay it out inside [content].
 *
 * [content] is the rest of the row. It owns its own weighting and trailing elements, because the
 * rows genuinely differ there (a numeral column, a play button, a drag handle) and a slot for
 * each would be one parameter per caller.
 *
 * [verticalPadding] is part of each row's look, not a detail: it caps the height the trailing
 * 48dp targets are measured into, so changing it changes how large their glyphs draw.
 */
@Composable
fun ListRow(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    height: Dp = ListRowDefaults.Height,
    verticalPadding: Dp = ListRowDefaults.VerticalPadding,
    background: Color = Color.Unspecified,
    leading: (@Composable () -> Unit)? = null,
    leadingGap: Dp = ListRowDefaults.LeadingGap,
    content: @Composable RowScope.() -> Unit,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(height)
                .background(background)
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.lg, vertical = verticalPadding),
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
