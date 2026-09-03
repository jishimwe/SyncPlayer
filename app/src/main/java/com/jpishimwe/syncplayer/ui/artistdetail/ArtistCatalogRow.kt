package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.bodySmallLight

/**
 * A row on either of the artist's own facets -- Albums or Songs.
 *
 * Both facets share one row shape because the artboards draw one: leading artwork, a two-line
 * title/subtitle column, a recessive mono trailing figure, and an optional trailing action. What
 * changes between facets is only what's passed in -- the artwork, and whether the subtitle names
 * a song count or an album -- not the row itself.
 *
 * No track numeral, unlike `AlbumTrackRow`. A track number only ever meant "position within this
 * album"; there is no equivalent ordinal across an artist's whole catalogue, so the 44dp leading
 * slot it filled on Album detail becomes artwork here instead -- the thing that actually varies
 * row to row on both of *this* screen's facets, by the same logic that dropped row artwork from
 * Album detail because there it did NOT vary (every row shares the one cover that is the screen's
 * own ground).
 *
 * Deliberately local to `artistdetail`, matching `AlbumTrackRow`'s own precedent: `SongItem` has
 * seven callers this spike must not destabilise, and playlist detail hasn't been designed yet, so
 * nothing here is shared with it pending that decision.
 */
private val CatalogRowHeight: Dp = 60.dp
private val ArtworkSize: Dp = 44.dp
private val ArtworkToTitleGap: Dp = 14.dp

/** Mirrors `AlbumTrackRow`'s recessive trailing figure -- monospace, tabular, muted. */
private val TrailingFigure: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        fontFeatureSettings = "tnum",
    )

@Composable
fun ArtistCatalogRow(
    imageUri: String?,
    imageContentDescription: String,
    title: String,
    subtitle: String,
    trailingFigure: String,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val accent = LocalExtendedColorScheme.current.accentColor.color

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(CatalogRowHeight)
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(ArtworkSize)) {
            AsyncImage(
                model = imageUri,
                contentDescription = imageContentDescription,
                contentScale = ContentScale.Crop,
                error = rememberVectorPainter(Icons.Default.Album),
                modifier = Modifier.fillMaxSize(),
            )
        }

        Spacer(Modifier.width(ArtworkToTitleGap))

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                color = if (isPlaying) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            // Prose weight, not mono -- mono on this screen stays reserved for the meta label and
            // the numeral/duration register, never for a name (an album name here, same rule
            // AlbumTrackRow's own kdoc states for its numeral column).
            Text(
                text = subtitle,
                style = bodySmallLight,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(Spacing.sm))

        Text(
            text = trailingFigure,
            style = TrailingFigure,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        trailing()
    }
}
