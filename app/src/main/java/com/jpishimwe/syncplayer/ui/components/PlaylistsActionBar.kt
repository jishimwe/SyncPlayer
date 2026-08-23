package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.PlaylistAdd
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.effect.frostedGlassRendered
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

/**
 * Sticky action bar for the Playlists tab.
 *
 * Visually identical to [SortFilterBar] — same frosted glass background and
 * gradient accent border — but carries no sort controls. Trailing edge carries
 * an "import M3U" button and a "create playlist" button.
 */
@Composable
fun PlaylistsActionBar(
    onCreatePlaylist: () -> Unit,
    modifier: Modifier = Modifier,
    onImportPlaylist: (() -> Unit)? = null,
) {
    val borderBrush =
        Brush.linearGradient(
            colors =
                listOf(
                    LocalExtendedColorScheme.current.brandAccent.copy(alpha = 0.24f),
                    LocalExtendedColorScheme.current.brandAccent.copy(alpha = 0.75f),
                    LocalExtendedColorScheme.current.brandAccent.copy(alpha = 0.24f),
                ),
        )
    val barShape = RoundedCornerShape(8.dp)

    Box(
        modifier =
            modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 4.dp)
                .border(BorderStroke(1.dp, borderBrush), barShape)
                .clip(barShape),
    ) {
        // Frosted glass background layer — must be first so content renders on top
        Box(modifier = Modifier.matchParentSize().frostedGlassRendered())

        Row(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Spacer(modifier = Modifier.weight(1f))

            if (onImportPlaylist != null) {
                IconButton(onClick = onImportPlaylist) {
                    Icon(
                        imageVector = Icons.Default.FileDownload,
                        contentDescription = stringResource(R.string.m3u_import),
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(24.dp),
                    )
                }
            }

            IconButton(onClick = onCreatePlaylist) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.PlaylistAdd,
                    contentDescription = "New playlist",
                    tint = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun PlaylistsActionBarPreview() {
    SyncPlayerTheme(darkTheme = true) {
        PlaylistsActionBar(onCreatePlaylist = {}, onImportPlaylist = {})
    }
}
