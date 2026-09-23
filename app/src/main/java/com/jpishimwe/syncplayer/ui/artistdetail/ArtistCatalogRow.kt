package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.ui.components.ListRow
import com.jpishimwe.syncplayer.ui.components.ListRowDefaults
import com.jpishimwe.syncplayer.ui.components.listRowTitleColor
import com.jpishimwe.syncplayer.ui.components.listRowTitleWeight
import com.jpishimwe.syncplayer.ui.theme.bodySmallLight

/** Mirrors `AlbumTrackRow`'s recessive trailing figure -- monospace, tabular, muted. */
private val TrailingFigure: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 12.sp,
        fontFeatureSettings = "tnum",
    )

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
 * Its own composable, matching `AlbumTrackRow`'s precedent, but on the shared [ListRow] frame and
 * [ListRowDefaults]' detail geometry.
 */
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
    ListRow(
        onClick = onClick,
        modifier = modifier,
        height = ListRowDefaults.DetailHeight,
        verticalPadding = 0.dp,
        leading = {
            Box(Modifier.size(ListRowDefaults.DetailLeadingSize)) {
                AsyncImage(
                    model = imageUri,
                    contentDescription = imageContentDescription,
                    contentScale = ContentScale.Crop,
                    error = rememberVectorPainter(Icons.Default.Album),
                    modifier = Modifier.fillMaxSize(),
                )
            }
        },
        leadingGap = ListRowDefaults.DetailLeadingGap,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = listRowTitleWeight(isPlaying),
                color = listRowTitleColor(isPlaying),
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

        Spacer(Modifier.width(ListRowDefaults.TrailingGap))

        Text(
            text = trailingFigure,
            style = TrailingFigure,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        trailing()
    }
}
