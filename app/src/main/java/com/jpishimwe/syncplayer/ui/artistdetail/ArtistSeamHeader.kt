package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.lerp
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
import com.jpishimwe.syncplayer.ui.shared.scaledFromTopStart
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.fontFamily
import java.util.Locale
import kotlin.math.roundToInt

/**
 * The title's second size, as a fraction of its first -- identical numbers to Album detail's own
 * [PINNED_TITLE_SCALE], because both artboards trade the pivot's `displaySmall` (36sp) for the
 * same 17sp compact line.
 */
private const val PINNED_TITLE_SCALE = 17f / 36f

/** The facet switch's second size: 13sp against its own 19sp, straight off the artboards. */
private const val FACET_LABEL_PINNED_SCALE = 13f / 19f

// Font weight can't be scaled by a graphicsLayer transform the way size can -- it's a discrete
// axis on this variable font (100..800 in steps of 100, see Type.kt's fontFamily). The artboards
// draw a real weight change (200 at arrival, 600 pinned for the active label), not just a size
// change, so this is read directly in composition rather than in a layout/draw lambda -- unlike
// everything else in this header, it recomposes once per scroll frame while the seam travels.
// That is a disclosed cost, not an oversight: the subtree is two short words, and stepping through
// the family's five declared weights (200/300/400/500/600) as the fraction advances is the
// closest a discrete font family gets to "continuous."
private const val FACET_WEIGHT_SELECTED_ARRIVAL = 200
private const val FACET_WEIGHT_SELECTED_PINNED = 600
private const val FACET_WEIGHT_UNSELECTED_ARRIVAL = 200
private const val FACET_WEIGHT_UNSELECTED_PINNED = 400

private val HeaderTopPadding: Dp = 18.dp
private val HeaderBottomPadding: Dp = 12.dp
private val TitleToMetaGap: Dp = 10.dp
private val MetaToFacetGap: Dp = 10.dp
private val FacetLabelGap: Dp = 20.dp

/** Uppercase and tracked -- duplicated from `AlbumSeamHeader`'s own `MetaLabel`, not shared. */
private val MetaLabel: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.13.em,
        fontFeatureSettings = "tnum",
    )

private val FacetLabelStyle: TextStyle =
    TextStyle(fontFamily = fontFamily, fontSize = 19.sp)

/**
 * Albums lead, songs is a facet away -- E's argument, taken: this screen is about a body of work,
 * so it opens on the albums grid rather than hiding it behind a tab the way the pre-restyle screen
 * did. Declared here (used only by this package) since playlist detail hasn't been designed and
 * nothing about this control generalises to it yet. Public rather than `internal`, unlike the
 * pre-restyle enum it replaces -- `ArtistDetailScreenContent` now exposes it (`initialFacet`) so
 * the Songs facet is previewable and testable, and a public function can't expose an internal
 * parameter type.
 */
enum class ArtistSubTab(
    val label: String,
) {
    Albums("Albums"),
    Songs("Songs"),
}

/**
 * The artist name at the pivot's own scale, trading down to a compact line as the seam travels,
 * with the facet switch surviving the trade and the meta fact ("N albums · M songs") dropped
 * instead. Mirrors `AlbumSeamHeader`'s title trade -- same [scaledFromTopStart] technique, same
 * reasons (one semantics node, no re-measure per frame, later content follows the shrinking title
 * up automatically).
 *
 * Deviation from `ArtistIH2.dc.html`, disclosed: the drawing moves the facet switch inline beside
 * the compact title once pinned ("exactly where Album detail put the artist tag it kept"). That
 * placement depends on the *rendered* width of an ellipsized, continuously-scaling title, which
 * varies by artist name -- getting it pixel-exact would need a runtime-measured, per-frame
 * position interpolation on top of everything else already animating here. This build keeps the
 * switch on its own line below the meta block instead, using the same collapse-to-zero technique
 * as the meta label so it still reads as one continuous move, just not a repositioning one. The
 * spike's report says whether that reads as a real loss.
 */
@Composable
fun ArtistSeamHeader(
    artistName: String,
    albumCount: Int,
    songCount: Int,
    selectedFacet: ArtistSubTab,
    onFacetChanged: (ArtistSubTab) -> Unit,
    collapseFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
    val meta =
        (
            pluralStringResource(R.plurals.album_count_label, albumCount, albumCount) +
                " · " +
                pluralStringResource(R.plurals.song_count_label, songCount, songCount)
        ).uppercase(Locale.getDefault())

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
            text = artistName.lowercase(Locale.getDefault()),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.scaledFromTopStart {
                    1f + (PINNED_TITLE_SCALE - 1f) * collapseFraction()
                },
        )

        // The meta fact collapses to nothing -- same scale mechanism as the title, run in
        // reverse (1 -> 0 instead of 1 -> a fraction) -- while the facet switch below survives.
        // That asymmetry is the whole point the artboards make: you can't act on a fact, but you
        // can act on which list you're looking at.
        Text(
            text = meta,
            style = MetaLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .scaledFromTopStart { 1f - collapseFraction() }
                    .padding(top = TitleToMetaGap, bottom = MetaToFacetGap),
        )

        FacetSwitchRow(
            selectedFacet = selectedFacet,
            onFacetChanged = onFacetChanged,
            collapseFraction = collapseFraction,
        )
    }
}

/**
 * Broken out of [ArtistSeamHeader] so the per-frame [collapseFraction] read below -- needed for
 * weight, unlike size, which the shared [scaledFromTopStart] handles without recomposing anything
 * -- invalidates only these two words, not the title and meta text above it.
 */
@Composable
private fun FacetSwitchRow(
    selectedFacet: ArtistSubTab,
    onFacetChanged: (ArtistSubTab) -> Unit,
    collapseFraction: () -> Float,
) {
    Row(
        modifier =
            Modifier.scaledFromTopStart {
                1f + (FACET_LABEL_PINNED_SCALE - 1f) * collapseFraction()
            },
    ) {
        val fraction = collapseFraction()
        ArtistSubTab.entries.forEachIndexed { index, tab ->
            val isSelected = tab == selectedFacet
            val weight =
                if (isSelected) {
                    lerpInt(
                        FACET_WEIGHT_SELECTED_ARRIVAL,
                        FACET_WEIGHT_SELECTED_PINNED,
                        fraction,
                    )
                } else {
                    lerpInt(
                        FACET_WEIGHT_UNSELECTED_ARRIVAL,
                        FACET_WEIGHT_UNSELECTED_PINNED,
                        fraction,
                    )
                }
            val color =
                if (isSelected) {
                    LocalExtendedColorScheme.current.accentColor.color
                } else {
                    lerp(
                        MaterialTheme.colorScheme.onSurface.copy(alpha = 0.5f),
                        MaterialTheme.colorScheme.onSurfaceVariant,
                        fraction,
                    )
                }
            if (index > 0) Spacer(Modifier.width(FacetLabelGap))
            Text(
                text = tab.label.lowercase(Locale.getDefault()),
                style = FacetLabelStyle,
                fontWeight = FontWeight(weight),
                color = color,
                modifier = Modifier.noRippleClickable { onFacetChanged(tab) },
            )
        }
    }
}

private fun lerpInt(
    start: Int,
    stop: Int,
    fraction: Float,
): Int = (start + (stop - start) * fraction).roundToInt()

/** Both facets selected, at arrival and pinned, so the switch's weight/scale trade is visible. */
@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun ArtistSeamHeaderPreview() {
    SyncPlayerTheme(darkTheme = true) {
        Column {
            ArtistSeamHeader(
                artistName = "The Weeknd",
                albumCount = 5,
                songCount = 42,
                selectedFacet = ArtistSubTab.Albums,
                onFacetChanged = {},
                collapseFraction = { 0f },
            )
            ArtistSeamHeader(
                artistName = "The Weeknd",
                albumCount = 5,
                songCount = 42,
                selectedFacet = ArtistSubTab.Songs,
                onFacetChanged = {},
                collapseFraction = { 1f },
            )
        }
    }
}
