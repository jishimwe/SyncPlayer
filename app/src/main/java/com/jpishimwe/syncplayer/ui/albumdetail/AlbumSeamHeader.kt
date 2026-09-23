package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.SeamHeaderLayout
import com.jpishimwe.syncplayer.ui.shared.TitleToMetaGap
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.MetaLabelDefault
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.rememberDisplayLocale

/**
 * The album name at the pivot's own scale, trading down to a compact line as the seam travels.
 *
 * The trade is a continuous scale about the title's top-left corner, not a crossfade between two
 * Texts. Three reasons: one semantics node instead of two overlapping ones, no text re-measure per
 * frame, and the meta line follows the title up on its own because [scaledFromTopStart] reports
 * the scaled height to the Column. Whether a scale is the RIGHT answer to "how do the two sizes
 * trade" is the question this spike exists to settle -- it cannot be judged from a drawing.
 */
@Composable
fun AlbumSeamHeader(
    albumName: String,
    artist: String,
    year: Int,
    trackCount: Int,
    totalDurationMs: Long,
    collapseFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
    val locale = rememberDisplayLocale()
    val summary =
        pluralStringResource(
            R.plurals.album_track_summary,
            trackCount,
            trackCount,
            (totalDurationMs / 60_000L).toInt(),
        )
    val meta =
        buildList {
            if (artist.isNotBlank()) add(artist)
            if (year > 0) add(year.toString())
            add(summary)
        }.joinToString(" · ").uppercase(locale)

    SeamHeaderLayout(
        title = albumName.lowercase(locale),
        collapseFraction = collapseFraction,
        modifier = modifier,
    ) {
        // Album's meta never collapses -- see the class kdoc -- so it carries no scaledFromTopStart
        // wrapper; a fixed top padding on the Text itself is therefore exactly equivalent to a
        // leading Spacer(TitleToMetaGap), and is what Artist and Playlist detail already write
        // (I18N/#159's one recorded, resolved drift -- picked padding(top =), not Spacer).
        Text(
            text = meta,
            style = MetaLabelDefault,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(top = TitleToMetaGap),
        )
    }
}

/** Arrival (seam expanded) and pinned (seam travelled) both, so the title trade is visible. */
@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun AlbumSeamHeaderPreview() {
    SyncPlayerTheme(darkTheme = true) {
        Column {
            AlbumSeamHeader(
                albumName = "After Hours",
                artist = "The Weeknd",
                year = 2020,
                trackCount = 14,
                totalDurationMs = 3_360_000L,
                collapseFraction = { 0f },
            )
            AlbumSeamHeader(
                albumName = "After Hours",
                artist = "The Weeknd",
                year = 2020,
                trackCount = 14,
                totalDurationMs = 3_360_000L,
                collapseFraction = { 1f },
            )
        }
    }
}
