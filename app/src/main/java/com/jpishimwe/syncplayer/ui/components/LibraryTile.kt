package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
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
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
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
 * Tags the decorative equaliser glyph so tests can assert its presence/absence -- it carries no
 * contentDescription (the overlay play/pause button announces play state, A11Y #62), so it is
 * otherwise invisible to the semantics tree.
 */
const val LIBRARY_TILE_PLAYING_GLYPH_TEST_TAG = "library_tile_playing_glyph"

/**
 * Unified grid tile for Artists and Albums (GRID-3, issue #29,
 * `docs/features/screen-refinement/library-grids-plan.md`).
 *
 * A **square cover** with the name and subtitle in a caption **below** it -- text is never drawn
 * over the artwork (Direction G's "name as ground" was tried and dropped at COMPARE: type over
 * real covers was unreadable; and cropping square art into a band left square covers letterboxed,
 * so the tile is taller than wide instead). The cover art is drawn **uncropped**
 * (`ContentScale.Fit`); non-square art letterboxes onto the `surfaceContainer` square (GRID-5,
 * issue #41). No cover -> a flat `surfaceContainer` square, so a just-scanned library is a
 * legible A--Z index rather than a wall of fallback glyphs.
 *
 * Overflow sits top-end, play bottom-end of the cover. Playing state: an equaliser glyph plus the
 * accent name in semibold; paused keeps the accent name only.
 *
 * Knows nothing of Artist vs Album -- the caller supplies the name, subtitle and menu items.
 *
 * When [sharedElementKey], [sharedTransitionScope] and [animatedVisibilityScope] are all supplied
 * the **square cover only** (not the caption) is a shared element, so it morphs into the matching
 * ground on Album/Artist detail. The caller owns the key so this component stays Artist/Album
 * agnostic -- pass the same scheme the detail screens expect (`"album_art_<id>"`,
 * `"artist_art_<name>"`). All three are null from History, previews and tests, where the modifier
 * is a no-op.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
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
    sharedElementKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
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

    val coverSharedModifier =
        if (sharedElementKey != null &&
            sharedTransitionScope != null &&
            animatedVisibilityScope != null
        ) {
            with(sharedTransitionScope) {
                Modifier.sharedElement(
                    rememberSharedContentState(key = sharedElementKey),
                    animatedVisibilityScope = animatedVisibilityScope,
                    boundsTransform = { _, _ -> MotionTokens.SharedElementBoundsSpec },
                )
            }
        } else {
            Modifier
        }

    Column(
        modifier = modifier.fillMaxWidth().clickable(onClick = onClick),
    ) {
        // -- Square cover -----------------------------------------------------------------
        Box(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .aspectRatio(1f)
                    .then(coverSharedModifier)
                    .background(MaterialTheme.colorScheme.surfaceContainer),
        ) {
            if (coverUri != null) {
                AsyncImage(
                    model = coverUri,
                    contentDescription = null,
                    contentScale = ContentScale.Fit,
                    modifier = Modifier.fillMaxSize(),
                )
            }

            if (menuContent != null) {
                TileOverflowMenu(
                    contentDescription = optionsCd,
                    menuContent = menuContent,
                    modifier = Modifier.align(Alignment.TopEnd).padding(Spacing.sm),
                )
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
                    // Decorative: the overlay play/pause button already announces play state,
                    // and it borrowed a Now-Playing uppercase string besides (A11Y, #62).
                    contentDescription = null,
                    tint = accent,
                    modifier =
                        Modifier
                            .size(PlayingGlyphSize)
                            .testTag(LIBRARY_TILE_PLAYING_GLYPH_TEST_TAG),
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

/**
 * Top-end overflow control for [LibraryTile] -- the [OverlayIconButton] plus its [DropdownMenu],
 * with the expanded state owned here so the tile body carries no menu bookkeeping. [LibraryTile]
 * renders this only when the caller supplies `menuContent`: no menu items, no button, no phantom
 * tap target in the cover's top-end corner (GRID-4, issue #40).
 */
@Composable
private fun TileOverflowMenu(
    contentDescription: String,
    menuContent: @Composable ColumnScope.(onDismiss: () -> Unit) -> Unit,
    modifier: Modifier = Modifier,
) {
    var expanded by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        OverlayIconButton(
            icon = Icons.Default.MoreVert,
            contentDescription = contentDescription,
            onClick = { expanded = true },
        )
        DropdownMenu(
            expanded = expanded,
            onDismissRequest = { expanded = false },
        ) {
            menuContent { expanded = false }
        }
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
