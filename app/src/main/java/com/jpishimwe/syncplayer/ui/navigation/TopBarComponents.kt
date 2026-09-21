package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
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
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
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
    val tabBounds = remember { mutableStateMapOf<LibraryTab, TabBounds>() }

    val density = LocalDensity.current

    var viewPortWidth by remember { mutableIntStateOf(0) }
    val lastTab = LibraryTab.entries.last()
    val lastIndex = LibraryTab.entries.lastIndex

    // Under left-edge pinning the leading spacer (which used to let tab 0 reach centre) is
    // pure dead scroll range, so it's gone. This one keeps the last, widest tab reachable —
    // it was under-sized even before this change; the old centring formula just absorbed the
    // shortfall via the coerceIn below.
    //
    // The viewPortWidth / tabBounds reads sit inside derivedStateOf so a tab-geometry callback
    // (one onGloballyPositioned write per tab on entry, then again on every width change)
    // invalidates only the trailing Spacer that reads trailingSpacerDp, not the whole
    // CustomTabRow body and its per-tab forEach. viewPortWidth is still read directly by the
    // LaunchedEffect below, which needs it as a key for scroll sync, so a viewport change still
    // recomposes the row; taking that further is more than a derivedStateOf wrap (#63).
    val trailingSpacerDp by remember(density) {
        derivedStateOf {
            val viewPortWidthDp = with(density) { viewPortWidth.toDp() }
            val lastTabWidthDp = with(density) { (tabBounds[lastTab]?.width ?: 0).toDp() }
            (viewPortWidthDp - Spacing.lg - lastTabWidthDp).coerceAtLeast(0.dp)
        }
    }

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .selectableGroup()
                .onGloballyPositioned { viewPortWidth = it.size.width }
                .horizontalScroll(scrollState)
                .padding(start = Spacing.lg, end = 0.dp),
        verticalAlignment = Alignment.Bottom,
        // The inter-tab gap is stated once here rather than as padding on each label (36b) --
        // see the Text's own modifier comment for why that also fixes the scroll-pinning maths.
        horizontalArrangement = Arrangement.spacedBy(Spacing.lg),
    ) {
        // Which tab is nearest the pager's current position -- used only for the semantic
        // `selected` flag below (TalkBack needs exactly one tab marked selected at a time, #62).
        // The visual state (colour/alpha/scale) is a continuous function of tabPosition itself,
        // not of this, so it never has to agree with a discrete snap point to look right.
        val nearestTabIndex = tabPosition.roundToInt().coerceIn(0, lastIndex)

        LibraryTab.entries.forEach { tab ->
            val isSelected = tab.ordinal == nearestTabIndex

            // 1 exactly on this tab, 0 a full page away, linear in between -- so a swipe between
            // two adjacent tabs fades/scales one down and the other up in lockstep, off the same
            // number the row's own scroll below reads.
            val progress = (1f - abs(tabPosition - tab.ordinal)).coerceIn(0f, 1f)

            val labelColor =
                lerp(
                    MaterialTheme.colorScheme.onSurface,
                    LocalExtendedColorScheme.current.accentColor.color,
                    progress,
                )
            val labelAlpha = Opacity.inactivePivot + (1f - Opacity.inactivePivot) * progress
            val labelScale = INACTIVE_LABEL_SCALE + (1f - INACTIVE_LABEL_SCALE) * progress

            Text(
                // Deliberately Locale.ROOT, not rememberDisplayLocale(): a fixed set of app-defined
                // control labels (the tab strip), not library content, so a stable casing is the
                // stated choice rather than a coin flip (I18N, #70 / #160).
                text = stringResource(tab.labelRes).lowercase(Locale.ROOT),
                modifier =
                    Modifier
                        .onGloballyPositioned { coordinates ->
                            // positionInParent() is measured inside the Row's content box,
                            // i.e. inside the padding(start = Spacing.lg) modifier — it does
                            // NOT include that start padding. On screen a tab sits at
                            // paddingStart + bounds.x - scroll; pinning it to the spine means
                            // paddingStart + bounds.x - scroll = paddingStart, so
                            // scroll = bounds.x (39a). Subtracting the spine here subtracted
                            // it a second time.
                            val pos = coordinates.positionInParent()
                            tabBounds[tab] = TabBounds(pos.x.toInt(), coordinates.size.width)
                        }.selectable(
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
                        // what graphicsLayer is about to paint.
                        .layout { measurable, constraints ->
                            val placeable = measurable.measure(constraints)
                            val scaledWidth = (placeable.width * labelScale).roundToInt()
                            layout(scaledWidth, placeable.height) {
                                placeable.placeRelative(0, 0)
                            }
                        }
                        // Anchored bottom-LEFT (0f, 1f), not bottom-centre: `layout` above shrinks
                        // the box from its left edge (the placeable is placed at x = 0 inside a
                        // narrower reported box), so the paint has to shrink toward that same
                        // corner or the two fight -- a centre-anchored paint inside a left-shrunk
                        // box drifts the glyphs rightward past their own tighter box. The 1f
                        // (bottom) half is unchanged from the original approximation: boxes are
                        // still full (unscaled) height under Alignment.Bottom, so anchoring paint
                        // to the box's bottom edge keeps every label's visual foot on the same
                        // line regardless of scale.
                        .graphicsLayer {
                            scaleX = labelScale
                            scaleY = labelScale
                            transformOrigin = TransformOrigin(0f, 1f)
                        },
                // displaySmall is ExtraLight by definition now (task 27d) -- CustomTabRow was
                // the role's only consumer and always overrode it to this weight anyway.
                style = MaterialTheme.typography.displaySmall,
                color = labelColor.copy(alpha = labelAlpha),
            )
        }
        // Trailing spacer — see the comment above; leading spacer removed entirely.
        Spacer(Modifier.width(trailingSpacerDp))
    }

    // The row's scroll is a derived position, not an animation with its own curve: it reads
    // straight off tabPosition, the same float driving colour/alpha/scale above, so it cannot
    // fall out of step with them or with the pager. Pins the active tab's LEFT EDGE to the spine
    // (one-directional bleed) instead of centering it, interpolating between the two tabs
    // tabPosition sits between. scrollState.maxValue is in the key set because it depends on the
    // trailing spacer, which depends on tabBounds — on cold start the target would otherwise be
    // clamped by an under-sized range before the last tab's width is known.
    LaunchedEffect(tabPosition, viewPortWidth, scrollState.maxValue) {
        if (viewPortWidth == 0) return@LaunchedEffect

        val clamped = tabPosition.coerceIn(0f, lastIndex.toFloat())
        val lowerIndex = floor(clamped).toInt().coerceIn(0, lastIndex)
        val upperIndex = (lowerIndex + 1).coerceAtMost(lastIndex)
        val fraction = clamped - lowerIndex

        val lowerBounds = tabBounds[LibraryTab.entries[lowerIndex]] ?: return@LaunchedEffect
        val upperBounds = tabBounds[LibraryTab.entries[upperIndex]] ?: return@LaunchedEffect

        val targetScroll = lowerBounds.x + (upperBounds.x - lowerBounds.x) * fraction
        scrollState.scrollTo(targetScroll.roundToInt().coerceIn(0, scrollState.maxValue))
    }
}

@Preview
@Composable
private fun CustomTabRowPreview() {
    SyncPlayerTheme(darkTheme = true) {
        CustomTabRow(tabPosition = LibraryTab.SONGS.ordinal.toFloat(), onSelectedTabChanged = {})
    }
}
