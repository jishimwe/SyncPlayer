package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.effect.noRippleClickable
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/** Portrait diameter -- 152dp is component geometry, not a spacing gap (task 27c). */
private val DefaultArtistImageSize = 152.dp

sealed interface ArtistPlaybackState {
    // Name + overflow menu only
    data object Default : ArtistPlaybackState

    // Name + play icon + overflow menu
    data object Playable : ArtistPlaybackState

    // Accent tint, play icon + name + overflow menu
    data object Paused : ArtistPlaybackState

    // Accent tint, pause icon + name + overflow menu
    data object Playing : ArtistPlaybackState
}

sealed interface ArtistMenuAction {
    data object PlayAll : ArtistMenuAction

    data object Shuffle : ArtistMenuAction

    data object AddToPlaylist : ArtistMenuAction

    data object GoToArtist : ArtistMenuAction
}

/**
 * Artist portrait tile: circular image with overlaid play/pause and overflow chips, plain type
 * below (task 25c). The circle stays a circle -- §Visual specification's "square is the
 * default" governs artwork, rows, bars and the mini player, but a portrait of a person is the
 * one place the Zune vocabulary this plan preserves deliberately used a round mark, and
 * squaring it would make artists and albums indistinguishable at a glance.
 *
 * The playing tile is marked exactly like [AlbumGridItem]'s: accent name plus a
 * [NowPlayingGlyph] badge over the artwork, Playing only -- Paused keeps the accent name and
 * drops the badge, the same rule [PlaylistItem] follows.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun ArtistItem(
    artistName: String,
    imageUri: String?,
    songCount: Int,
    albumCount: Int,
    playbackState: ArtistPlaybackState,
    onClick: () -> Unit,
    onPlayPause: () -> Unit,
    onMenuAction: (ArtistMenuAction) -> Unit,
    modifier: Modifier = Modifier,
    imageSize: Dp = DefaultArtistImageSize,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val isActive =
        playbackState is ArtistPlaybackState.Playing ||
            playbackState is ArtistPlaybackState.Paused

    val textColor =
        if (isActive) {
            LocalExtendedColorScheme.current.accentColor.color
        } else {
            MaterialTheme.colorScheme.onSurface
        }

    Column(
        modifier =
            modifier
                .width(imageSize)
                .noRippleClickable { onClick() },
    ) {
        Box(modifier = Modifier.size(imageSize)) {
            CircularArtistImage(
                imageUri = imageUri,
                artistName = artistName,
                size = imageSize,
                modifier =
                    Modifier
                        .let { mod ->
                            if (sharedTransitionScope != null && animatedVisibilityScope != null) {
                                with(sharedTransitionScope) {
                                    mod.sharedElement(
                                        rememberSharedContentState(key = "artist_art_$artistName"),
                                        animatedVisibilityScope = animatedVisibilityScope,
                                        boundsTransform = {
                                            _,
                                            _,
                                            ->
                                            MotionTokens.SharedElementBoundsSpec
                                        },
                                    )
                                }
                            } else {
                                mod
                            }
                        },
            )

            // Badge -- the only free corner (play is bottom-start, overflow is bottom-end).
            // Playing only, not Paused (task 25d, mirroring 24f).
            if (playbackState == ArtistPlaybackState.Playing) {
                NowPlayingGlyph(
                    size = IconSize.lg,
                    modifier = Modifier.align(Alignment.TopStart).padding(Spacing.md),
                )
            }

            // Play/Pause -- shown for every state except Default.
            if (playbackState != ArtistPlaybackState.Default) {
                val playDesc =
                    if (playbackState is ArtistPlaybackState.Playing) {
                        stringResource(R.string.cd_pause_artist, artistName)
                    } else {
                        stringResource(R.string.cd_play_artist, artistName)
                    }
                OverlayIconButton(
                    icon =
                        if (playbackState is ArtistPlaybackState.Playing) {
                            Icons.Default.Pause
                        } else {
                            Icons.Default.PlayArrow
                        },
                    contentDescription = playDesc,
                    onClick = onPlayPause,
                    modifier = Modifier.align(Alignment.BottomStart).padding(Spacing.xs),
                )
            }

            // Overflow -- bottom-end, so both controls are chips on the portrait and the type
            // below stays uninterrupted (task 25c).
            var menuExpanded by remember { mutableStateOf(false) }
            Box(modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.xs)) {
                OverlayIconButton(
                    icon = Icons.Default.MoreVert,
                    contentDescription = stringResource(R.string.cd_artist_options, artistName),
                    onClick = { menuExpanded = true },
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    listOf(
                        ArtistMenuAction.PlayAll to R.string.artist_menu_play_all,
                        ArtistMenuAction.Shuffle to R.string.artist_menu_shuffle,
                        ArtistMenuAction.AddToPlaylist to R.string.artist_menu_add_to_playlist,
                        ArtistMenuAction.GoToArtist to R.string.artist_menu_go_to_artist,
                    ).forEach { (action, labelRes) ->
                        DropdownMenuItem(
                            text = { Text(stringResource(labelRes)) },
                            onClick = {
                                menuExpanded = false
                                onMenuAction(action)
                            },
                        )
                    }
                }
            }
        }

        Spacer(Modifier.height(Spacing.sm))

        // Plain type under the circle, left-aligned on the tile's own edge -- the same two
        // roles the album tile uses (task 24d).
        Text(
            text = artistName,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            style = MaterialTheme.typography.titleMedium,
            color = textColor,
        )
        Text(
            text =
                pluralStringResource(R.plurals.song_count_label, songCount, songCount) +
                    stringResource(R.string.song_separator) +
                    pluralStringResource(R.plurals.album_count_label, albumCount, albumCount),
            style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Light),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun ArtistItemPreview() {
    val states =
        listOf(
            ArtistPlaybackState.Default,
            ArtistPlaybackState.Playable,
            ArtistPlaybackState.Playing,
            ArtistPlaybackState.Paused,
        )
    SyncPlayerTheme(darkTheme = true) {
        Column(modifier = Modifier.padding(Spacing.lg)) {
            states.forEach { state ->
                ArtistItem(
                    artistName = "NMIXX",
                    imageUri =
                        "android.resource://com.jpishimwe.syncplayer/${R.drawable.artist_art}",
                    songCount = 30,
                    albumCount = 5,
                    playbackState = state,
                    onClick = {},
                    onPlayPause = {},
                    onMenuAction = {},
                    modifier = Modifier.padding(Spacing.sm),
                )
            }
        }
    }
}
