package com.jpishimwe.syncplayer.ui.navigation

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.DockedSearchBar
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SearchBarDefaults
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
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.effect.noRippleClickable
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Opacity
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DockedSearchBarContent(
    query: String = "",
    active: Boolean = true,
    onQueryChanged: (String) -> Unit,
    onActiveChanged: (Boolean) -> Unit,
    onClearSearchQuery: () -> Unit,
) {
    DockedSearchBar(
        inputField = {
            SearchBarDefaults.InputField(
                query = query,
                onQueryChange = { onQueryChanged(it) },
                onSearch = {},
                expanded = active,
                onExpandedChange = { onActiveChanged(it) },
                placeholder = { Text("Search") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = "Search") },
            )
        },
        expanded = active,
        onExpandedChange = {
            onActiveChanged(it)
            if (!it) {
                onQueryChanged("")
                onClearSearchQuery()
            }
        },
        modifier =
            Modifier
                .fillMaxWidth()
                .heightIn(max = 64.dp)
                .statusBarsPadding(),
    ) {}
}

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
    val viewPortWidthDp = with(density) { viewPortWidth.toDp() }
    val lastTab = LibraryTab.entries.last()
    val lastTabWidthDp = with(density) { (tabBounds[lastTab]?.width ?: 0).toDp() }

    // Under left-edge pinning the leading spacer (which used to let tab 0 reach centre) is
    // pure dead scroll range, so it's gone. This one keeps the last, widest tab reachable —
    // it was under-sized even before this change; the old centring formula just absorbed the
    // shortfall via the coerceIn below.
    val trailingSpacerDp = (viewPortWidthDp - Spacing.lg - lastTabWidthDp).coerceAtLeast(0.dp)

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .onGloballyPositioned { viewPortWidth = it.size.width }
                .horizontalScroll(scrollState)
                .padding(start = Spacing.lg, end = 0.dp),
        verticalAlignment = Alignment.Bottom,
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
                text = tab.label.lowercase(),
                modifier =
                    Modifier
                        .onGloballyPositioned { coordinates ->
                            // positionInParent() is relative to the Row, which is the
                            // scrollable content itself — this already includes the Row's
                            // own start padding (the spine).
                            val pos = coordinates.positionInParent()
                            tabBounds[tab] = TabBounds(pos.x.toInt(), coordinates.size.width)
                        }.noRippleClickable { onSelectedTabChanged(tab) }
                        .padding(horizontal = 8.dp, vertical = 8.dp),
                // One size for active and inactive alike — opacity marks selection instead.
                // Identical line boxes under Alignment.Bottom align by construction, so no
                // baseline hack is needed here any more.
                style =
                    MaterialTheme.typography.displaySmall.copy(
                        fontWeight = FontWeight.ExtraLight,
                    ),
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

        val spinePx = with(density) { Spacing.lg.toPx() }
        val targetScroll = (bounds.x - spinePx).roundToInt()
        scrollState.animateScrollTo(targetScroll.coerceIn(0, scrollState.maxValue))
    }
}

@Preview
@Composable
fun CustomTabRowPreview() {
    SyncPlayerTheme(darkTheme = true) {
        CustomTabRow(selectedTab = LibraryTab.SONGS, onSelectedTabChanged = {})
    }
}
