package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.scaledFromTopStart
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import java.util.Locale

/**
 * The title's second size, as a fraction of its first. 17sp against the pivot's 36sp -- both
 * numbers come off the artboards (AlbumIH1 sets the album name at album scale, AlbumIH2 trades it
 * for one compact line).
 */
private const val PINNED_TITLE_SCALE = 17f / 36f

private val HeaderTopPadding: Dp = 18.dp
private val HeaderBottomPadding: Dp = 12.dp
private val TitleToMetaGap: Dp = 10.dp

/**
 * The mono meta label: uppercase and tracked.
 *
 * Both halves are needed. The C spike set this style and still rendered lowercase and untracked,
 * because MonoTabularNumerals does not uppercase anything and the plural string is written in
 * lowercase -- the transform has to be applied to the text, not just asked for in the style.
 */
private val MetaLabel: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.13.em,
        fontFeatureSettings = "tnum",
    )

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
        }.joinToString(" · ").uppercase(Locale.getDefault())

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clipToBounds()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = HeaderTopPadding,
                    bottom = HeaderBottomPadding,
                ),
    ) {
        Text(
            text = albumName.lowercase(Locale.getDefault()),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.scaledFromTopStart {
                    1f + (PINNED_TITLE_SCALE - 1f) * collapseFraction()
                },
        )
        Spacer(Modifier.height(TitleToMetaGap))
        Text(
            text = meta,
            style = MetaLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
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
