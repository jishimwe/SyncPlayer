package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.offset
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.roundToInt

// Inactive labels shrink to ~26sp against the active displaySmall's 36sp (Samsung's active tab
// reads ~1.40x its inactive ones on device; 36 / 1.4 ~= 25.7, rounded to a clean 26sp target).
// Expressed as a scale ratio since it drives a graphicsLayer transform plus a matching `layout`
// report, not a fontSize -- see the comments on the Text modifier below for why, and for how the
// two are kept from fighting each other.
private const val INACTIVE_LABEL_SCALE = 26f / 36f

// How close the first and last tabs may sit to the screen edges -- the row's "give". The active
// tab is centred wherever the scroll range allows, and the ends clamp here instead of being
// dragged to the centre: half a viewport of padding centred *every* tab, which left half the
// screen blank on history and on playlists. Modelled on a 411dp screen, 80dp keeps songs, albums
// and artists exactly centred and faves 16dp short of it, while history and playlists settle 83dp
// and 74dp toward their own ends. Less give means more: 120dp centres faves too and leaves the
// ends only ~40dp off; 16dp swallows nearly the whole ~80dp scroll range and is the old
// left-pinned row again.
private val TAB_ROW_END_INSET = 80.dp

@Composable
fun CustomTabRow(
    // The pager's continuous position -- currentPage + currentPageOffsetFraction -- not its
    // settled page. Colour, alpha, scale and the row's own scroll are all derived from this one
    // float below, so they cannot disagree with each other or with the content, and an abandoned
    // swipe (or an interrupted tap-triggered animateScrollToPage) unwinds for free because there
    // is no separate "target" for the row to fall back to -- it just reads wherever the pager
    // currently is (#130).
    tabPosition: Float,
    onSelectedTabChanged: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val density = LocalDensity.current
    // The inter-tab gap in px, matching Arrangement.spacedBy(Spacing.lg) below.
    val gapPx = with(density) { Spacing.lg.roundToPx() }

    // Each label's full-size (unscaled) measured width, in px. Written from the label's `layout`
    // below only when it actually changes -- once on entry, then on a font or locale change -- so
    // it is stable across a drag. Everything positional in this row is computed from these and
    // tabPosition alone, never read back from last frame's placement: the old
    // onGloballyPositioned bounds were one layout pass behind the scale they described, so the
    // scroll chased widths that had already changed. This map is read in composition (#63), but
    // it is written at most once per width change, not per frame.
    val fullWidths = remember { mutableStateMapOf<LibraryTab, Int>() }

    val endInsetPx = with(density) { TAB_ROW_END_INSET.roundToPx() }

    var viewPortWidth by remember { mutableIntStateOf(0) }
    val lastIndex = LibraryTab.entries.lastIndex

    // Trailing compensation that keeps the row's total content width constant through a swipe.
    // Without it, scrollState.maxValue is (content - viewport), and content grows by however much
    // wider the *active* label is than its inactive size -- so wherever the scroll sits at its
    // end stop, that stop moved by the difference between two labels' widths and everything left
    // of the active tab slid with it (faves' left edge went 16.0 / 12.2 / 7.4 / 11.8 / 4.4dp
    // across faves..playlists on the left-pinned row). Reserving the largest growth any single
    // tab can add makes the stop one fixed number.
    val compensationPx =
        if (fullWidths.size < LibraryTab.entries.size) {
            0
        } else {
            val maxGrowth = LibraryTab.entries.maxOf { growthPx(fullWidths.getValue(it), 1f) }
            val growth =
                LibraryTab.entries.sumOf {
                    growthPx(fullWidths.getValue(it), tabProgress(tabPosition, it.ordinal))
                }
            (maxGrowth - growth).coerceAtLeast(0)
        }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .selectableGroup()
                .onGloballyPositioned { viewPortWidth = it.size.width }
                .horizontalScroll(scrollState)
                // TAB_ROW_END_INSET on each side -- the furthest the first and last tabs can sit
                // from the screen edges -- plus compensationPx on the trailing side so the end
                // stop cannot move. A layout rather than padding(): the compensation is in px and
                // changes every frame of a swipe, and a px -> dp -> px round trip through
                // padding() can land a pixel off, which is exactly the jitter it is there to
                // remove.
                .layout { measurable, constraints ->
                    val start = endInsetPx
                    val end = endInsetPx + compensationPx
                    val placeable =
                        measurable.measure(constraints.offset(horizontal = -(start + end)))
                    layout(placeable.width + start + end, placeable.height) {
                        placeable.placeRelative(start, 0)
                    }
                },
        verticalAlignment = Alignment.CenterVertically,
        // The inter-tab gap is stated once here rather than as padding on each label (36b), so a
        // tab's left edge is simply the sum of the scaled widths and gaps before it -- see
        // tabLeftEdgePx.
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        // Which tab is nearest the pager's current position -- used only for the semantic
        // `selected` flag below (TalkBack needs exactly one tab marked selected at a time, #62).
        // The visual state (colour/alpha/scale) is a continuous function of tabPosition itself,
        // not of this, so it never has to agree with a discrete snap point to look right.
        val nearestTabIndex = tabPosition.roundToInt().coerceIn(0, lastIndex)

        LibraryTab.entries.forEach { tab ->
            val isSelected = tab.ordinal == nearestTabIndex

            // A swipe between two adjacent tabs fades/scales one down and the other up in
            // lockstep, off the same number the row's own scroll below reads.
            val progress = tabProgress(tabPosition, tab.ordinal)

            val labelColor =
                lerp(
                    MaterialTheme.colorScheme.onSurface,
                    LocalExtendedColorScheme.current.accentColor.color,
                    progress,
                )
            val labelAlpha = Opacity.inactivePivot + (1f - Opacity.inactivePivot) * progress
            val labelScale = labelScale(progress)

            Text(
                // Deliberately Locale.ROOT, not rememberDisplayLocale(): a fixed set of app-defined
                // control labels (the tab strip), not library content, so a stable casing is the
                // stated choice rather than a coin flip (I18N, #70 / #160).
                text = stringResource(tab.labelRes).lowercase(Locale.ROOT),
                modifier =
                    Modifier
                        .selectable(
                            selected = isSelected,
                            interactionSource = remember { MutableInteractionSource() },
                            // No ripple -- the label's own colour/alpha/scale animation is the
                            // press feedback, as noRippleClickable gave before (A11Y, #62).
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectedTabChanged(tab) },
                        ).padding(vertical = Spacing.sm)
                        // graphicsLayer over interpolating fontSize: fontSize would re-measure
                        // and re-layout the text every frame of a drag, which is the one thing
                        // this row cannot afford mid-scroll. graphicsLayer only *paints* the
                        // already-measured text smaller -- the box it was measured into stays
                        // full size, so on its own this is invisible to layout: tabBounds,
                        // selectable's touch target and the Row's spacedBy gaps all still saw the
                        // full, unscaled width (measured on device: byte-identical box geometry
                        // before/after, and the 16dp inter-label gaps blew out to 26-42dp, worse
                        // for longer labels, because the paint shrank but the box it sat in
                        // didn't). This `layout` is what makes the shrink real to everyone else:
                        // it measures the text once (still no per-frame re-measurement) and then
                        // reports a *scaled-down* width upward, so the touch target, tabBounds
                        // (and so the scroll lerp below) and the row's packing all agree with
                        // what graphicsLayer is about to paint. The unscaled width it measures is
                        // also the one input the row's positional maths needs -- see fullWidths.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            if (fullWidths[tab] !=
                                placeable.width
                            ) {
                                fullWidths[tab] = placeable.width
                            }
                            val scaledWidth = scaledWidthPx(placeable.width, progress)
                            layout(scaledWidth, placeable.height) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                        // Anchored LEFT-centre (0f, 0.5f). Left, because `layout` above shrinks
                        // the box from its left edge (the placeable sits at x = 0 inside a
                        // narrower reported box), so the paint has to shrink toward that same
                        // edge or the two fight. Vertically centred, not bottom: every box keeps
                        // its full, unscaled height, so the bottom of the box is the line box's
                        // descent, not the text's baseline -- anchoring there made a shrinking
                        // label's baseline climb (by the descent times the lost scale) while the
                        // growing one's sank, so two labels crossing mid-swipe see-sawed. From
                        // the centre, growth splits evenly above and below, and every label at
                        // every scale shares one midline.
                        .graphicsLayer {
                            scaleX = labelScale
                            scaleY = labelScale
                            transformOrigin = TransformOrigin(0f, 0.5f)
                        },
                // displaySmall is ExtraLight by definition now (task 27d) -- CustomTabRow was
                // the role's only consumer and always overrode it to this weight anyway.
                style = MaterialTheme.typography.displaySmall,
                color = labelColor.copy(alpha = labelAlpha),
            )
        }
    }

    // The row's scroll is a derived position, not an animation with its own curve: it reads
    // straight off tabPosition, the same float driving colour/alpha/scale above, so it cannot
    // fall out of step with them or with the pager. Centres the active tab, interpolating between
    // the centres of the two tabs tabPosition sits between, then clamps to the scroll range --
    // which is where the give comes from: near either end the centring target runs past the
    // range, and the first or last tab settles TAB_ROW_END_INSET from its edge instead. Both
    // centres are computed for *this* tabPosition from fullWidths, not read back from the last
    // layout. scrollState.maxValue stays in the key set for cold start, where it only resolves
    // after the first layout pass.
    LaunchedEffect(tabPosition, viewPortWidth, scrollState.maxValue, fullWidths.size) {
        if (viewPortWidth == 0 || fullWidths.size < LibraryTab.entries.size) return@LaunchedEffect

        val clamped = tabPosition.coerceIn(0f, lastIndex.toFloat())
        val lowerIndex = floor(clamped).toInt().coerceIn(0, lastIndex)
        val upperIndex = (lowerIndex + 1).coerceAtMost(lastIndex)
        val fraction = clamped - lowerIndex

        val lowerCentre = tabCentrePx(lowerIndex, clamped, fullWidths, gapPx)
        val upperCentre = tabCentrePx(upperIndex, clamped, fullWidths, gapPx)

        // Content-box x to scroll: the leading inset shifts the content right by endInsetPx,
        // and centring puts that point half a viewport in from the left.
        val centre = lowerCentre + (upperCentre - lowerCentre) * fraction
        val targetScroll = endInsetPx + centre - viewPortWidth / 2f
        scrollState.scrollTo(targetScroll.roundToInt().coerceIn(0, scrollState.maxValue))
    }
}

// 1 exactly on this tab, 0 a full page away, linear in between.
private fun tabProgress(
    tabPosition: Float,
    ordinal: Int,
): Float = (1f - abs(tabPosition - ordinal)).coerceIn(0f, 1f)

private fun labelScale(progress: Float): Float =
    INACTIVE_LABEL_SCALE + (1f - INACTIVE_LABEL_SCALE) * progress

// The width a label reports to layout -- the one rounding rule every calculation here reuses, so
// the row's maths and its actual packing agree to the pixel.
private fun scaledWidthPx(
    fullWidth: Int,
    progress: Float,
): Int = (fullWidth * labelScale(progress)).roundToInt()

// How much wider than its fully-inactive size a label currently is.
private fun growthPx(
    fullWidth: Int,
    progress: Float,
): Int = scaledWidthPx(fullWidth, progress) - scaledWidthPx(fullWidth, 0f)

// A tab's left edge inside the Row's content box at the given position: the scaled widths and
// gaps of everything before it.
private fun tabLeftEdgePx(
    index: Int,
    tabPosition: Float,
    fullWidths: Map<LibraryTab, Int>,
    gapPx: Int,
): Int =
    LibraryTab.entries.take(index).sumOf {
        scaledWidthPx(fullWidths.getValue(it), tabProgress(tabPosition, it.ordinal)) + gapPx
    }

// A tab's horizontal centre inside the Row's content box at the given position.
private fun tabCentrePx(
    index: Int,
    tabPosition: Float,
    fullWidths: Map<LibraryTab, Int>,
    gapPx: Int,
): Float {
    val tab = LibraryTab.entries[index]
    val width = scaledWidthPx(fullWidths.getValue(tab), tabProgress(tabPosition, index))
    return tabLeftEdgePx(index, tabPosition, fullWidths, gapPx) + width / 2f
}

@Preview
@Composable
private fun CustomTabRowPreview() {
    SyncPlayerTheme(darkTheme = true) {
        CustomTabRow(tabPosition = LibraryTab.SONGS.ordinal.toFloat(), onSelectedTabChanged = {})
    }
}
