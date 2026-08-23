package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentSize
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import coil3.compose.SubcomposeAsyncImage
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.ui.effect.noRippleClickable
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

sealed interface AlbumPlaybackState {
    data object Default : AlbumPlaybackState

    data object Playing : AlbumPlaybackState

    data object Paused : AlbumPlaybackState
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun AlbumGridItem(
    album: Album,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    onPlayAll: () -> Unit,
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
            LocalExtendedColorScheme.current.brandAccent
        } else {
            MaterialTheme.colorScheme.onSurface
        }

    val albumArtShape =
        RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp, bottomStart = 4.dp, bottomEnd = 4.dp)
    val albumInfoShape =
        RoundedCornerShape(topStart = 4.dp, topEnd = 4.dp, bottomStart = 8.dp, bottomEnd = 8.dp)

    Box(
        modifier =
            modifier
                .clip(RoundedCornerShape(8.dp))
                .noRippleClickable(
                    onClick = onClick,
                ),
    ) {
        Column {
            Box(
                Modifier
                    .clip(albumArtShape)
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
                                                OverlayClip(
                                                    RoundedCornerShape(8.dp),
                                                ),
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
                        Icon(
                            Icons.Default.Album,
                            contentDescription = null,
                            modifier =
                                Modifier
                                    .fillMaxWidth()
                                    .aspectRatio(1f)
                                    .padding(24.dp),
                        )
                    },
                )

                val icon =
                    when (playbackState) {
                        AlbumPlaybackState.Playing -> Icons.Default.PlayArrow
                        AlbumPlaybackState.Paused -> Icons.Default.Pause
                        AlbumPlaybackState.Default -> Icons.Default.PlayArrow // unreachable
                    }
                val playDesc =
                    if (playbackState is AlbumPlaybackState.Playing) {
                        stringResource(R.string.cd_pause_album, album.name)
                    } else {
                        stringResource(R.string.cd_play_album, album.name)
                    }
                Box(
                    modifier =
                        Modifier
                            .padding(4.dp)
                            .size(48.dp)
                            .align(Alignment.BottomStart)
                            .noRippleClickable { onPlayClick() }
                            .semantics { contentDescription = playDesc },
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(32.dp)
                                .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            imageVector = icon,
                            contentDescription = null,
                            tint =
                                if (isActive) {
                                    LocalExtendedColorScheme.current.brandAccent
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                            modifier = Modifier.size(20.dp),
                        )
                    }
                }

                // Menu — top-right, always visible
                val menuDesc = stringResource(R.string.cd_album_options, album.name)
                Box(
                    modifier =
                        Modifier
                            .align(Alignment.TopEnd)
                            .padding(4.dp),
                ) {
                    Box(
                        modifier =
                            Modifier
                                .size(48.dp)
                                .noRippleClickable { menuExpanded = true }
                                .semantics { contentDescription = menuDesc },
                        contentAlignment = Alignment.Center,
                    ) {
                        Box(
                            modifier =
                                Modifier
                                    .size(32.dp)
                                    .background(Color.Black.copy(alpha = 0.45f), CircleShape),
                            contentAlignment = Alignment.Center,
                        ) {
                            Icon(
                                imageVector = Icons.Default.MoreVert,
                                contentDescription = null,
                                tint =
                                    if (isActive) {
                                        LocalExtendedColorScheme.current.brandAccent
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                    DropdownMenu(
                        expanded = menuExpanded,
                        onDismissRequest = { menuExpanded = false },
                    ) {
                        DropdownMenuItem(
                            text = { Text("Play all") },
                            onClick = {
                                menuExpanded = false
                                onPlayAll()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Add all to queue") },
                            onClick = {
                                menuExpanded = false
                                onAddToQueue()
                            },
                        )
                        DropdownMenuItem(
                            text = { Text("Add all to playlist") },
                            onClick = {
                                menuExpanded = false
                                onAddToPlaylist()
                            },
                        )
                    }
                }
            }

            FrostedGlassPill(modifier = Modifier.fillMaxWidth(), shape = albumInfoShape) {
                Column {
                    Text(
                        text = album.name,
                        style =
                            MaterialTheme.typography.bodyMedium.copy(
                                fontWeight = FontWeight.SemiBold,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color = textColor,
                    )
                    Text(
                        text = album.artist,
                        style =
                            MaterialTheme.typography.bodySmall.copy(
                                fontWeight = FontWeight.Light,
                            ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        color =
                            if (isActive) {
                                LocalExtendedColorScheme.current.brandAccent.copy(alpha = 0.75f)
                            } else {
                                MaterialTheme.colorScheme.onSurfaceVariant
                            },
                    )
                }
            }
        }
        if (isActive) {
            Box(
                Modifier
                    .matchParentSize()
                    .border(
                        BorderStroke(1.5.dp, LocalExtendedColorScheme.current.brandAccent),
                        RoundedCornerShape(8.dp),
                    ),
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
        Row(modifier = Modifier.padding(8.dp)) {
            AlbumGridItem(
                album = album,
                onClick = {},
                onPlayClick = {},
                onPlayAll = {},
                onAddToQueue = {},
                onAddToPlaylist = {},
                playbackState = AlbumPlaybackState.Default,
                modifier = Modifier.weight(1f).padding(4.dp),
            )
            AlbumGridItem(
                album = album,
                onClick = {},
                onPlayClick = {},
                onPlayAll = {},
                onAddToQueue = {},
                onAddToPlaylist = {},
                playbackState = AlbumPlaybackState.Playing,
                modifier = Modifier.weight(1f).padding(4.dp),
            )
            AlbumGridItem(
                album = album,
                onClick = {},
                onPlayClick = {},
                onPlayAll = {},
                onAddToQueue = {},
                onAddToPlaylist = {},
                playbackState = AlbumPlaybackState.Paused,
                modifier = Modifier.weight(1f).padding(4.dp),
            )
        }
    }
}
