package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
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
import com.jpishimwe.syncplayer.ui.effect.noRippleClickable
import com.jpishimwe.syncplayer.ui.shared.HeaderBottomPadding
import com.jpishimwe.syncplayer.ui.shared.HeaderTopPadding
import com.jpishimwe.syncplayer.ui.shared.PINNED_TITLE_SCALE
import com.jpishimwe.syncplayer.ui.shared.scaledFromTopStart
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import java.util.Locale

/** Identical numbers to `ArtistSeamHeader`'s own trade -- see that file's kdoc for why. */
private const val SWITCH_PINNED_SCALE = 13f / 19f
private val TitleToSwitchGap: Dp = 16.dp
private val SwitchSeparatorGap: Dp = 6.dp

/** Mono/caps/tracked -- H2's counted-switch register, carried over rather than reinvented. */
private val SwitchLabelStyle: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        letterSpacing = 0.14.em,
        fontFeatureSettings = "tnum",
    )

/**
 * History's three facets. Unlike `ArtistSubTab`'s two, all three are also already the pivot's own
 * tab labels ("songs" / "albums" / "artists"), so [singular] is deliberately the singular form --
 * "song album artist" reads as an axis rather than repeating the pivot verbatim (canvas review
 * finding (B), see the plan doc).
 */
enum class HistoryFacet(
    val singular: String,
) {
    Songs("song"),
    Albums("album"),
    Artists("artist"),
}

/**
 * History's own seam header -- `ArtistSeamHeader`'s shape (a title trading down to a pinned scale
 * as the seam travels), not its content. Written local to this screen rather than shared, matching
 * Album/Artist/Playlist's own precedent of duplicating this trio rather than extracting it early
 * (see the plan doc's "Standing decisions this touches").
 *
 * Two deliberate departures from `ArtistSeamHeader`, both named in the plan doc
 * (docs/features/screen-refinement/history-tab-plan.md, "What the drawing specifies"):
 *
 * - **The title states the ACTIVE facet, not "history".** The switch below it shows only the
 *   other two, so nothing on screen ever names the active facet twice, and the active facet's own
 *   count is never shown here either -- it is already legible as the row count in the list below.
 * - **The active facet takes no accent colour.** `ArtistSubTab`'s selected label spends the
 *   semantic accent there; on History that would clone the pivot's own active-tab colour 120dp
 *   below it (canvas review finding (C), `n-p7`). Weight and colour contrast only -- and since the
 *   active facet is never rendered inside the switch at all here, there is no "selected" state to
 *   colour in the first place, only two plain, equally-weighted, tappable entries.
 *
 * There is also no surviving meta line: `ArtistSeamHeader` keeps one ("6 albums · 40 songs"),
 * collapsing it to nothing as the seam pins. The synthesis drops that row entirely rather than
 * collapsing it -- restating "2 songs" next to a switch that already reads "1 album · 1 artist"
 * was judged redundant, not reinforcing (`n-p9`).
 */
@Composable
fun HistorySeamHeader(
    activeFacet: HistoryFacet,
    songCount: Int,
    albumCount: Int,
    artistCount: Int,
    onFacetChanged: (HistoryFacet) -> Unit,
    collapseFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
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
            text = activeFacet.singular,
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.scaledFromTopStart {
                    1f + (PINNED_TITLE_SCALE - 1f) * collapseFraction()
                },
        )

        Row(
            modifier =
                Modifier
                    .padding(top = TitleToSwitchGap)
                    .scaledFromTopStart {
                        1f + (SWITCH_PINNED_SCALE - 1f) * collapseFraction()
                    },
        ) {
            val others = HistoryFacet.entries.filter { it != activeFacet }
            others.forEachIndexed { index, facet ->
                if (index > 0) {
                    Text(
                        text = "·",
                        style = SwitchLabelStyle,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(horizontal = SwitchSeparatorGap),
                    )
                }
                val count =
                    when (facet) {
                        HistoryFacet.Songs -> songCount
                        HistoryFacet.Albums -> albumCount
                        HistoryFacet.Artists -> artistCount
                    }
                val label =
                    when (facet) {
                        HistoryFacet.Songs ->
                            pluralStringResource(R.plurals.song_count_label, count, count)
                        HistoryFacet.Albums ->
                            pluralStringResource(R.plurals.album_count_label, count, count)
                        HistoryFacet.Artists ->
                            pluralStringResource(R.plurals.artist_count_label, count, count)
                    }
                Text(
                    text = label.uppercase(Locale.getDefault()),
                    style = SwitchLabelStyle,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.noRippleClickable { onFacetChanged(facet) },
                )
            }
        }
    }
}

/** The Songs facet active, at arrival and pinned, so the counted switch's trade is visible. */
@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun HistorySeamHeaderPreview() {
    SyncPlayerTheme(darkTheme = true) {
        Column {
            HistorySeamHeader(
                activeFacet = HistoryFacet.Songs,
                songCount = 24,
                albumCount = 8,
                artistCount = 5,
                onFacetChanged = {},
                collapseFraction = { 0f },
            )
            HistorySeamHeader(
                activeFacet = HistoryFacet.Songs,
                songCount = 24,
                albumCount = 8,
                artistCount = 5,
                onFacetChanged = {},
                collapseFraction = { 1f },
            )
        }
    }
}
