package com.jpishimwe.syncplayer.ui.shared

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.components.FrostedGlassPill
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/**
 * Shared top bar for album and artist detail screens.
 * Three frosted-glass pills: back button, center info, overflow menu.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun DetailTopBar(
    title: String,
    subtitle: String,
    onNavigateBack: () -> Unit,
    onAddAllToPlaylist: () -> Unit = {},
    contentAlpha: Float,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    Row(
        modifier =
            Modifier
                .height(64.dp)
                .padding(8.dp)
                .let { mod ->
                    if (sharedTransitionScope != null) {
                        with(sharedTransitionScope) {
                            mod.renderInSharedTransitionScopeOverlay(zIndexInOverlay = 1f)
                        }
                    } else {
                        mod
                    }
                }.alpha(contentAlpha),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Back button
        FrostedGlassPill(
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(0.dp),
            active = true,
        ) {
            IconButton(
                onClick = onNavigateBack,
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.KeyboardArrowDown,
                    contentDescription = "Back",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(48.dp),
                )
            }
        }

        Spacer(Modifier.width(4.dp))

        // Center info pill
        FrostedGlassPill(
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(4.dp),
            modifier = Modifier.weight(1f),
            active = true,
        ) {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
                modifier = Modifier.fillMaxWidth().fillMaxHeight(),
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                if (subtitle.isNotEmpty()) {
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = subtitle,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }

        Spacer(Modifier.width(4.dp))

        // Overflow menu button
        var menuExpanded by remember { mutableStateOf(false) }
        FrostedGlassPill(
            shape = RoundedCornerShape(8.dp),
            contentPadding = PaddingValues(0.dp),
            active = true,
        ) {
            IconButton(
                onClick = { menuExpanded = true },
                modifier = Modifier.size(48.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.MoreVert,
                    contentDescription = "More options",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Add all to playlist") },
                    onClick = {
                        menuExpanded = false
                        onAddAllToPlaylist()
                    },
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Visible")
@Composable
private fun DetailTopBarVisiblePreview() {
    SyncPlayerTheme(darkTheme = true) {
        DetailTopBar(
            title = "The Weeknd",
            subtitle = "6 albums · 84 songs",
            onNavigateBack = {},
            contentAlpha = 1f,
        )
    }
}
