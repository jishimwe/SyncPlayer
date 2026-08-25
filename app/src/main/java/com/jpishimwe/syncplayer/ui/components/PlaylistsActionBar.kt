package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.em
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.theme.IconSize
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/**
 * Sticky action bar for the Playlists tab. Square, opaque, borderless -- the same treatment
 * [LibraryStrip] got in task 14a; both the frosted glass and the gradient border named in
 * Wave 0 task 5 as this task's one live `frostedGlassRendered` call site are gone (task 21f).
 *
 * The left edge -- an empty [Spacer] before this task -- now carries the playlist count in the
 * "Strip labels" idiom (task 21e, DECIDED): `labelSmall` mono at 600 weight, `.13em` tracking,
 * uppercase. The pivot header directly above already reads "playlists", so repeating the word
 * would be dead weight; the count is the one fact the screen does not already state.
 */
@Composable
fun PlaylistsActionBar(
    playlistCount: Int,
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    onImportPlaylist: (() -> Unit)? = null,
) {
    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .background(MaterialTheme.colorScheme.surface)
                .padding(horizontal = Spacing.lg, vertical = Spacing.xs),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text =
                pluralStringResource(R.plurals.playlists_count_label, playlistCount, playlistCount)
                    .uppercase(),
            style =
                MaterialTheme.typography.labelSmall.copy(
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold,
                    letterSpacing = 0.13.em,
                ),
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )

        Spacer(modifier = Modifier.weight(1f))

        if (onImportPlaylist != null) {
            IconButton(onClick = onImportPlaylist) {
                Icon(
                    imageVector = Icons.Default.FileDownload,
                    contentDescription = stringResource(R.string.m3u_import),
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(IconSize.md),
                )
            }
        }

        IconButton(onClick = onCreatePlaylist) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                contentDescription = "New playlist",
                tint = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(IconSize.md),
            )
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun PlaylistsActionBarPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlaylistsActionBar(playlistCount = 12, onCreatePlaylist = {}, onImportPlaylist = {})
    }
}
