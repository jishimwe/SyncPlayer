package com.jpishimwe.syncplayer.ui.components

import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionScope
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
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
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MotionTokens
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.bodySmallLight

/**
 * Mirrors AlbumPlaybackState -- three visual states for a playlist row.
 *
 * Default  -> white/grey text and icons
 * Playing  -> accent text and icons, pause icon, static equaliser glyph on the collage
 * Paused   -> accent text and icons, play icon
 */
enum class PlaylistPlaybackState { Default, Playing, Paused }

/** 40dp collage plus [Spacing.md] above and below it -- matches SongItem's 64dp row (task 21b). */
private val PlaylistItemHeight = 64.dp

/**
 * A playlist row matching SongItem's geometry (DECIDED 2026-08-25, task 21b) so the Songs and
 * Playlists tabs read as one list style: 64dp row, 40dp collage, [Spacing.md] gap, [Spacing.lg]
 * spine.
 *
 * Layout: [40x40 collage] [name / #songs . duration] [play/pause] [overflow]
 *
 * The gradient border that "no borders" removed was the only signal a playlist was the one
 * playing. Re-coded (task 21d) the way SongItem marks its playing row: the name in the semantic
 * accent, plus a static [NowPlayingGlyph] overlaid on the collage -- only while
 * [PlaylistPlaybackState.Playing], not [PlaylistPlaybackState.Paused].
 *
 * @param artUris Up to 4 album art URIs forwarded to [PlaylistCollage]. Pass an
 *   empty list to show the music-note fallback until per-playlist art URIs are
 *   wired through the data layer.
 */
@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
fun PlaylistItem(
    playlist: Playlist,
    playbackState: PlaylistPlaybackState,
    onClick: () -> Unit,
    onPlayClick: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
    modifier: Modifier = Modifier,
    artUris: List<String?> = emptyList(),
    sharedElementKey: String? = null,
    sharedTransitionScope: SharedTransitionScope? = null,
    animatedVisibilityScope: AnimatedVisibilityScope? = null,
) {
    val isActive = playbackState != PlaylistPlaybackState.Default

    // The name is the only element that takes the accent, matching SongItem. Task 13's review
    // found this exact shape there -- subtitle and icons tinted too, and the inactive state
    // using colorScheme.primary/secondary rather than a neutral -- and fixed it; §Visual
    // specification lists the five places accent may appear and says "nowhere else".
    // State stays legible without the tints: Default is a neutral name, Paused an accent name,
    // Playing an accent name plus the glyph over the collage.
    val primaryTextColor =
        if (isActive) {
            LocalExtendedColorScheme.current.accentColor.color
        } else {
            MaterialTheme.colorScheme.onSurface
        }
    val secondaryTextColor = MaterialTheme.colorScheme.onSurfaceVariant
    val iconTint = MaterialTheme.colorScheme.onSurfaceVariant

    var menuExpanded by remember { mutableStateOf(false) }

    // The 2x2 collage is the shared element when the caller supplies a key and both scopes,
    // keyed the same "playlist_collage_<id>" way PlaylistCollageGround keys the detail-side
    // mosaic, so opening a playlist morphs one into the other (NAV-02, #66). Mirrors LibraryTile.
    val collageSharedModifier =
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

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(PlaylistItemHeight)
                .clickable(onClick = onClick)
                .padding(horizontal = Spacing.lg, vertical = Spacing.md),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // Leading: 2x2 collage, overlaid with the playing glyph while this playlist plays
        Box(modifier = Modifier.size(IconSize.xl).then(collageSharedModifier)) {
            PlaylistCollage(
                artUris = artUris,
                modifier = Modifier.fillMaxSize(),
            )
            if (playbackState == PlaylistPlaybackState.Playing) {
                NowPlayingGlyph()
            }
        }

        Spacer(modifier = Modifier.width(Spacing.md))

        // Text block -- expands to fill available space
        Column(modifier = Modifier.weight(1f)) {
            // 400, like every other row title (task 21c). The Medium (500) override task 3 kept
            // so playlist names stayed lighter than song titles now runs backwards, since task 13
            // set song titles to 400 too -- dropped rather than left inverted.
            Text(
                text = playlist.name,
                style = MaterialTheme.typography.titleMedium,
                color = primaryTextColor,
                maxLines = 1,
            )
            Text(
                text =
                    pluralStringResource(
                        R.plurals.playlist_item_subtitle,
                        playlist.songCount,
                        playlist.songCount,
                        formatPlaylistDuration(playlist.totalDuration),
                    ),
                style = bodySmallLight,
                color = secondaryTextColor,
                maxLines = 1,
            )
        }

        // Play / Pause control
        // Shows Pause when actively playing; Play in every other state (Default
        // and Paused both show the play arrow -- tint difference conveys state).
        IconButton(onClick = onPlayClick) {
            Icon(
                imageVector =
                    if (playbackState == PlaylistPlaybackState.Playing) {
                        Icons.Filled.Pause
                    } else {
                        Icons.Filled.PlayArrow
                    },
                contentDescription =
                    if (playbackState == PlaylistPlaybackState.Playing) {
                        "Pause playlist"
                    } else {
                        "Play playlist"
                    },
                tint = iconTint,
            )
        }

        // Overflow menu
        // Box anchors the DropdownMenu so it appears below the icon, not at the
        // top of the screen (a common Compose gotcha with floating menus).
        Box {
            IconButton(onClick = { menuExpanded = true }) {
                Icon(
                    imageVector = Icons.Filled.MoreVert,
                    contentDescription = "More options",
                    tint = iconTint,
                )
            }
            DropdownMenu(
                expanded = menuExpanded,
                onDismissRequest = { menuExpanded = false },
            ) {
                DropdownMenuItem(
                    text = { Text("Rename") },
                    onClick = {
                        menuExpanded = false
                        onRename()
                    },
                )
                DropdownMenuItem(
                    text = { Text("Delete") },
                    onClick = {
                        menuExpanded = false
                        onDelete()
                    },
                )
            }
        }
    }
}

// -- Duration formatting -----------------------------------------------------

/**
 * Formats a duration in milliseconds as "m:ss" (< 1 hr) or "h:mm:ss" (>= 1 hr).
 *
 * Examples: 185_000 ms -> "3:05", 4_200_000 ms -> "1:10:00"
 */
private fun formatPlaylistDuration(ms: Long): String {
    val totalSeconds = ms / 1_000
    val hours = totalSeconds / 3_600
    val minutes = (totalSeconds % 3_600) / 60
    val seconds = totalSeconds % 60
    return if (hours > 0) {
        "%d:%02d:%02d".format(hours, minutes, seconds)
    } else {
        "%d:%02d".format(minutes, seconds)
    }
}

// -- Previews -- one per playback state --------------------------------------

// Shared sample data so all three previews show the same content
private val samplePlaylist =
    Playlist(
        id = 1L,
        name = "Playlist Name",
        createdAt = 0L,
        songCount = 12,
        totalDuration = 2_940_000L, // 49 minutes -> "49:00"
    )

/** Default state: white text, grey icons. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Default")
@HardCasePreviews
@Composable
private fun PlaylistItemDefaultPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlaylistItem(
            playlist = samplePlaylist,
            playbackState = PlaylistPlaybackState.Default,
            onClick = {},
            onPlayClick = {},
            onRename = {},
            onDelete = {},
        )
    }
}

/** Playing state: accent text, pause icon, equaliser glyph on the collage. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Playing")
@Composable
private fun PlaylistItemPlayingPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlaylistItem(
            playlist = samplePlaylist,
            playbackState = PlaylistPlaybackState.Playing,
            onClick = {},
            onPlayClick = {},
            onRename = {},
            onDelete = {},
        )
    }
}

/** Paused state: accent text, play icon (not pause), no equaliser glyph. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Paused")
@Composable
private fun PlaylistItemPausedPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlaylistItem(
            playlist = samplePlaylist,
            playbackState = PlaylistPlaybackState.Paused,
            onClick = {},
            onPlayClick = {},
            onRename = {},
            onDelete = {},
        )
    }
}
