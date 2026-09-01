package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

enum class LibraryPlaybackState {
    None,
    Playing,
    Paused,
}

/** The equaliser marker before a playing tile's name -- small, it reads beside ~14sp text. */
private val PlayingGlyphSize = 14.dp

/**
 * Unified grid tile for Artists and Albums (GRID-3, issue #29,
 * `docs/features/screen-refinement/library-grids-plan.md`).
 *
 * A **square cover** with the name and subtitle in a caption **below** it -- text is never drawn
 * over the artwork (Direction G's "name as ground" was tried and dropped at COMPARE: type over
 * real covers was unreadable; and cropping square art into a band left square covers letterboxed,
 * so the tile is taller than wide instead). No cover -> a flat `surfaceContainer` square, so a
 * just-scanned library is a legible A--Z index rather than a wall of fallback glyphs.
 *
 * Overflow sits top-end, play bottom-end of the cover. Playing state: an equaliser glyph plus the
 * accent name in semibold; paused keeps the accent name only.
 *
 * Knows nothing of Artist vs Album -- the caller supplies the name, subtitle and menu items.
 */
@Composable
fun LibraryTile(
    name: String,
    subtitle: String,
    coverUri: String?,
    playbackState: LibraryPlaybackState,
    onPlayPause: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menuContent: @Composable (ColumnScope.(onDismiss: () -> Unit) -> Unit)? = null,
) {
    val isActive = playbackState != LibraryPlaybackState.None
    val isPlaying = playbackState == LibraryPlaybackState.Playing
    val accent = LocalExtendedColorScheme.current.accentColor.color

    val playCd =
        stringResource(
            if (isPlaying) R.string.cd_pause_item else R.string.cd_play_item,
            name,
        )
    val optionsCd = stringResource(R.string.cd_item_options, name)

    Column(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        // -- Square cover -----------------------------------------------------------------
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            if (coverUri != null) {
                AsyncImage(
                    model = coverUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            var menuExpanded by remember { mutableStateOf(false) }
            Box(modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm)) {
                OverlayIconButton(
                    icon = Icons.Default.MoreVert,
                    contentDescription = optionsCd,
                    onClick = { menuExpanded = true },
                )
                if (menuContent != null) {
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        menuContent { menuExpanded = false }
                    }
                }
            }

            OverlayIconButton(
                icon = if (isPlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
                contentDescription = playCd,
                onClick = onPlayPause,
                modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.sm),
            )
        }

        // -- Caption, on the list background --------------------------------------------
        Row(
            modifier = Modifier.fillMaxWidth().padding(top = Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            if (isPlaying) {
                Icon(
                    imageVector = Icons.Default.GraphicEq,
                    contentDescription = stringResource(R.string.np_state_playing),
                    tint = accent,
                    modifier = Modifier.size(PlayingGlyphSize),
                )
                Spacer(Modifier.width(Spacing.xs))
            }
            Text(
                text = name,
                style = MaterialTheme.typography.titleSmall,
                fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Normal,
                color = if (isActive) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Text(
            text = subtitle,
            style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.fillMaxWidth().padding(top = 1.dp),
        )
    }
}

@Preview(widthDp = 180)
@Composable
private fun LibraryTilePreview() {
    SyncPlayerTheme(darkTheme = true) {
        LibraryTile(
            name = "The ReVe Festival 2022 - Feel My Rhythm",
            subtitle = "Red Velvet · 6 songs",
            coverUri = null,
            playbackState = LibraryPlaybackState.Playing,
            onPlayPause = {},
            onClick = {},
        )
    }
}
