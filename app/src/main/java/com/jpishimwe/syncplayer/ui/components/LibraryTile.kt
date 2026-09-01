package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.player.rememberCoverSwatch
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

enum class LibraryPlaybackState {
    None,
    Playing,
    Paused,
}

/** Inset of the type block from the tile edges (plan: `left/right/bottom = 12dp`). */
private val TypeBlockInset = Spacing.md

/** Inset of the two overlay controls from the tile corners (plan: 8dp). */
private val ControlInset = Spacing.sm

/** The equaliser chip above the name in the Playing state -- small, it reads beside 11sp text. */
private val PlayingGlyphSize = 14.dp

/**
 * Conservative scrim while `rememberCoverSwatch` is still resolving, so the name is legible on
 * the first frame; it settles to the contrast-computed value when the swatch arrives.
 */
private const val SCRIM_ALPHA_WHILE_RESOLVING = 0.55f

/**
 * Unified square grid tile for Artists and Albums: "name as ground" (Direction G,
 * `docs/features/screen-refinement/library-grids-plan.md`).
 *
 * The display name is the tile, over its own contrast-targeted scrim when there is cover art, on
 * `surfaceContainer` when there is not. The name wraps to two lines and grows up into the cover;
 * the subtitle is pinned to the bottom. Play sits bottom-start, overflow top-end -- so the
 * playing marker moves into the type block as an equaliser glyph + the word `PLAYING` + the
 * accent name + weight.
 *
 * Knows nothing of Artist vs Album: the caller supplies the name, subtitle and menu items.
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
    val swatch = rememberCoverSwatch(coverUri)
    val inkColor = MaterialTheme.colorScheme.onSurface

    // scrimAlphaForContrast is a cheap pure bisection, so recompute inline as the swatch resolves
    // rather than hopping through an effect: a flat conservative veil until the swatch arrives,
    // then the smallest black veil that clears the legibility target on this cover.
    val scrimAlpha =
        remember(coverUri, swatch, inkColor) {
            when {
                coverUri == null -> 0f
                swatch == null -> SCRIM_ALPHA_WHILE_RESOLVING
                else -> scrimAlphaForContrast(swatch, inkColor)
            }
        }

    LibraryTileContent(
        name = name,
        subtitle = subtitle,
        coverUri = coverUri,
        scrimAlpha = scrimAlpha,
        playbackState = playbackState,
        onPlayPause = onPlayPause,
        onClick = onClick,
        modifier = modifier,
        menuContent = menuContent,
    )
}

/**
 * Stateless body of [LibraryTile] -- takes the resolved [scrimAlpha] directly so tests can drive
 * every visual state without Coil or Palette.
 */
@Composable
fun LibraryTileContent(
    name: String,
    subtitle: String,
    coverUri: String?,
    scrimAlpha: Float,
    playbackState: LibraryPlaybackState,
    onPlayPause: () -> Unit,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    menuContent: @Composable (ColumnScope.(onDismiss: () -> Unit) -> Unit)? = null,
) {
    val isActive = playbackState != LibraryPlaybackState.None
    val inkColor = MaterialTheme.colorScheme.onSurface
    val accentColor = LocalExtendedColorScheme.current.accentColor.color

    val playCd =
        if (playbackState == LibraryPlaybackState.Playing) {
            stringResource(R.string.cd_pause_item, name)
        } else {
            stringResource(R.string.cd_play_item, name)
        }
    val optionsCd = stringResource(R.string.cd_item_options, name)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(MaterialTheme.colorScheme.surfaceContainer)
                .clickable(onClick = onClick),
    ) {
        if (coverUri != null) {
            AsyncImage(
                model = coverUri,
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize(),
            )
            Box(
                modifier =
                    Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = scrimAlpha)),
            )
        }

        Column(
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(TypeBlockInset)
                    .fillMaxWidth(),
        ) {
            if (playbackState == LibraryPlaybackState.Playing) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    modifier = Modifier.padding(bottom = 2.dp),
                ) {
                    Icon(
                        imageVector = Icons.Default.GraphicEq,
                        contentDescription = null,
                        tint = accentColor,
                        modifier = Modifier.size(PlayingGlyphSize),
                    )
                    Text(
                        text = stringResource(R.string.np_state_playing),
                        style =
                            MaterialTheme.typography.labelSmall.copy(
                                fontFamily = FontFamily.Monospace,
                                fontWeight = FontWeight.SemiBold,
                                fontSize = 11.sp,
                            ),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(start = Spacing.xs),
                    )
                }
            }

            Text(
                text = name,
                style =
                    MaterialTheme.typography.titleLarge.copy(
                        fontWeight = if (isActive) FontWeight.SemiBold else FontWeight.Light,
                        fontSize = 20.sp,
                    ),
                color = if (isActive) accentColor else inkColor,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                lineHeight = 24.sp,
            )

            Text(
                text = subtitle,
                style =
                    MaterialTheme.typography.labelSmall.copy(
                        fontFamily = FontFamily.Monospace,
                        fontWeight = FontWeight.SemiBold,
                        fontSize = 11.sp,
                    ),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        OverlayIconButton(
            icon =
                if (playbackState == LibraryPlaybackState.Playing) {
                    Icons.Default.Pause
                } else {
                    Icons.Default.PlayArrow
                },
            contentDescription = playCd,
            onClick = onPlayPause,
            modifier =
                Modifier
                    .align(Alignment.BottomStart)
                    .padding(ControlInset),
        )

        var menuExpanded by remember { mutableStateOf(false) }
        Box(modifier = Modifier.align(Alignment.TopEnd).padding(ControlInset)) {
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
    }
}

@Preview(widthDp = 180, heightDp = 180)
@Composable
private fun LibraryTilePreview() {
    SyncPlayerTheme(darkTheme = true) {
        LibraryTileContent(
            name = "The ReVe Festival 2022 - Feel My Rhythm",
            subtitle = "Red Velvet · 6 songs",
            coverUri = null,
            scrimAlpha = 0f,
            playbackState = LibraryPlaybackState.Playing,
            onPlayPause = {},
            onClick = {},
        )
    }
}
