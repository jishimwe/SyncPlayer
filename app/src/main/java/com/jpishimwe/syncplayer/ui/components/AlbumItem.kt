package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Album
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.ui.theme.AppShapes
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

sealed interface AlbumPlaybackState {
    data object Default : AlbumPlaybackState

    data object Playing : AlbumPlaybackState

    data object Paused : AlbumPlaybackState
}

/**
 * Square album tile: artwork with overlaid play/pause and overflow chips, plain type below.
 *
 * The playing album is marked the way [SongItem] and [PlaylistItem] mark their rows (tasks 13,
 * 21d): the name takes the semantic accent, plus a [NowPlayingGlyph] badge over the artwork --
 * while [AlbumPlaybackState.Playing] only, not [AlbumPlaybackState.Paused], which keeps the
 * accent name but drops the badge (task 24f).
 */
@Composable
fun AlbumGridItem(
    album: Album,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    onAddToQueue: () -> Unit,
    onAddToPlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    playbackState: AlbumPlaybackState = AlbumPlaybackState.Default,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val isActive = playbackState != AlbumPlaybackState.Default
    val textColor =
        if (isActive) {
            LocalExtendedColorScheme.current.accentColor.color
        } else {
            MaterialTheme.colorScheme.onSurface
        }

    Column(
        modifier =
            modifier
                .clip(AppShapes.none)
                // Ripple restored (task 29a/29b) -- the tile drew no pressed state of its own.
                .clickable(onClick = onClick),
    ) {
        Box(
            Modifier
                .clip(AppShapes.none)
                .background(MaterialTheme.colorScheme.surfaceVariant)
                .wrapContentSize(),
        ) {
            SubcomposeAsyncImage(
                model = album.albumArtUri,
                contentDescription = stringResource(R.string.cd_album_art, album.name),
                contentScale = ContentScale.Crop,
                modifier =
                    Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .let { mod ->
                            if (sharedTransitionScope != null &&
                                animatedVisibilityScope != null
                            ) {
                                with(sharedTransitionScope) {
                                    mod.sharedElement(
                                        rememberSharedContentState(
                                            key = "album_art_${album.id}",
                                        ),
                                        clipInOverlayDuringTransition =
                                            OverlayClip(AppShapes.none),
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
                error = {
                    // A no-artwork tile must recede on the list ground, not become the
                    // heaviest object in the grid: the glyph is tinted onSurfaceVariant
                    // (untinted, it inherited black) and centred at a fraction of the tile
                    // so it reads as a mark, not a full-bleed disc -- matching
                    // HistoryHeroCellFallback and MiniPlayerCoverFallback.
                    Box(
                        modifier = Modifier.fillMaxWidth().aspectRatio(1f),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Icons.Default.Album,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.fillMaxSize(0.4f),
                        )
                    }
                },
            )

            val icon =
                when (playbackState) {
                    AlbumPlaybackState.Playing -> Icons.Default.Pause
                    AlbumPlaybackState.Paused -> Icons.Default.PlayArrow
                    // Default is reachable -- the button always renders, and starts playback.
                    AlbumPlaybackState.Default -> Icons.Default.PlayArrow
                }
            val playDesc =
                if (playbackState is AlbumPlaybackState.Playing) {
                    stringResource(R.string.cd_pause_album, album.name)
                } else {
                    stringResource(R.string.cd_play_album, album.name)
                }
            OverlayIconButton(
                icon = icon,
                contentDescription = playDesc,
                onClick = onPlayClick,
                modifier = Modifier.align(Alignment.BottomStart).padding(Spacing.xs),
            )

            // Badge -- the only free corner (play is bottom-start, menu is top-end). Playing
            // only, not Paused: a paused album keeps the accent name and drops the badge, so
            // the two states stay distinguishable without a third colour (task 24f).
            if (playbackState == AlbumPlaybackState.Playing) {
                NowPlayingGlyph(
                    size = IconSize.lg,
                    modifier = Modifier.align(Alignment.TopStart).padding(Spacing.md),
                )
            }

            // Menu -- top-right, always visible
            val menuDesc = stringResource(R.string.cd_album_options, album.name)
            Box(
                modifier =
                    Modifier
                        .align(Alignment.TopEnd)
                        .padding(Spacing.xs),
            ) {
                OverlayIconButton(
                    icon = Icons.Default.MoreVert,
                    contentDescription = menuDesc,
                    onClick = { menuExpanded = true },
                )
                DropdownMenu(
                    expanded = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.album_menu_add_to_queue)) },
                        onClick = {
                            menuExpanded = false
                            onAddToQueue()
                        },
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.album_menu_add_to_playlist)) },
                        onClick = {
                            menuExpanded = false
                            onAddToPlaylist()
                        },
                    )
                }
            }
        }

        // Plain type block on the list ground -- the pill's departure (task 24c) also drops
        // its 16dp of horizontal content padding, since the tile's own edge is the spine now.
        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 0.dp, vertical = Spacing.sm),
        ) {
            Text(
                text = album.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = textColor,
            )
            Text(
                text =
                    album.artist + stringResource(R.string.song_separator) +
                        pluralStringResource(
                            R.plurals.song_count_label,
                            album.songCount,
                            album.songCount,
                        ),
                style = MaterialTheme.typography.bodySmall.copy(fontWeight = FontWeight.Light),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun AlbumGridItemPreview() {
    SyncPlayerTheme(darkTheme = true) {
        val album =
            Album(
                id = 1L,
                name = "Fe3O4: FORWARD",
                artist = "NMIXX",
                songCount = 6,
                albumArtUri = null,
            )
        Row(modifier = Modifier.padding(Spacing.sm)) {
            AlbumGridItem(
                album = album,
                onClick = {},
                onPlayClick = {},
                onAddToQueue = {},
                onAddToPlaylist = {},
                playbackState = AlbumPlaybackState.Default,
                modifier = Modifier.weight(1f).padding(Spacing.xs),
            )
            AlbumGridItem(
                album = album,
                onClick = {},
                onPlayClick = {},
                onAddToQueue = {},
                onAddToPlaylist = {},
                playbackState = AlbumPlaybackState.Playing,
                modifier = Modifier.weight(1f).padding(Spacing.xs),
            )
            AlbumGridItem(
                album = album,
                onClick = {},
                onPlayClick = {},
                onAddToQueue = {},
                onAddToPlaylist = {},
                playbackState = AlbumPlaybackState.Paused,
                modifier = Modifier.weight(1f).padding(Spacing.xs),
            )
        }
    }
}
