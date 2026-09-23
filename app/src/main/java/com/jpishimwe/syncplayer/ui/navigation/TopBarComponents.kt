package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import java.util.Locale

@Composable
fun CustomTabRow(
    selectedTab: LibraryTab,
    onSelectedTabChanged: (LibraryTab) -> Unit,
    modifier: Modifier = Modifier,
) {
    val scrollState = rememberScrollState()
    val tabBounds = remember { mutableStateMapOf<LibraryTab, TabBounds>() }

    val density = LocalDensity.current

    var viewPortWidth by remember { mutableIntStateOf(0) }
    val lastTab = LibraryTab.entries.last()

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
        LibraryTab.entries.forEach { tab ->
            val isSelected = selectedTab == tab
            val labelColor by animateColorAsState(
                targetValue =
                    if (isSelected) {
                        LocalExtendedColorScheme.current.accentColor.color
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    },
                animationSpec = MotionTokens.TabColorTransition,
                label = "tabColor",
            )
            val labelAlpha by animateFloatAsState(
                targetValue = if (isSelected) 1f else Opacity.inactivePivot,
                animationSpec = MotionTokens.TabSizeTransition,
                label = "tabAlpha",
            )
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
                            // No ripple -- the label's own colour/alpha animation is the press
                            // feedback, as noRippleClickable gave before (A11Y, #62).
                            indication = null,
                            role = Role.Tab,
                            onClick = { onSelectedTabChanged(tab) },
                        ).padding(vertical = Spacing.sm),
                // One size for active and inactive alike — opacity marks selection instead.
                // Identical line boxes under Alignment.Bottom align by construction, so no
                // baseline hack is needed here any more.
                // displaySmall is ExtraLight by definition now (task 27d) -- CustomTabRow was
                // the role's only consumer and always overrode it to this weight anyway.
                style = MaterialTheme.typography.displaySmall,
                color = labelColor.copy(alpha = labelAlpha),
            )
        }
        // Trailing spacer — see the comment above; leading spacer removed entirely.
        Spacer(Modifier.width(trailingSpacerDp))
    }

    // Sync scroll when tab changes from pager swipe (not tap). Pins the active tab's LEFT EDGE
    // to the spine (one-directional bleed) instead of centering it. scrollState.maxValue is in
    // the key set because it depends on the trailing spacer, which depends on tabBounds — on
    // cold start the target would otherwise be clamped by an under-sized range before the last
    // tab's width is known.
    LaunchedEffect(selectedTab, viewPortWidth, scrollState.maxValue) {
        val bounds = tabBounds[selectedTab] ?: return@LaunchedEffect
        if (viewPortWidth == 0) return@LaunchedEffect

        val targetScroll = bounds.x
        scrollState.animateScrollTo(targetScroll.coerceIn(0, scrollState.maxValue))
    }
}

@Preview
@Composable
private fun CustomTabRowPreview() {
    SyncPlayerTheme(darkTheme = true) {
        CustomTabRow(selectedTab = LibraryTab.SONGS, onSelectedTabChanged = {})
    }
}
