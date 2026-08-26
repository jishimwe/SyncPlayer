package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.LocalExtendedColorScheme
import com.jpishimwe.syncplayer.ui.theme.MonoTabularNumerals
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.util.formatDuration

/**
 * A row on the album's own tracklist.
 *
 * Direction C spike: no artwork. Every song on this screen shares the album whose cover is
 * already on the page at 360dp, so a 40dp copy of it on each of eleven rows carries no
 * information -- the track NUMBER is what varies, so it takes the leading slot instead.
 *
 * Deliberately local to `albumdetail` rather than a variant of `SongItem`: the shared row has
 * seven callers and this spike should not destabilise them. If C is accepted, folding it in is
 * a separate decision.
 */
private val TrackRowHeight: Dp = 60.dp
private val TrackNumberWidth: Dp = 24.dp

@Composable
fun AlbumTrackRow(
    song: Song,
    isPlaying: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    trailing: @Composable () -> Unit = {},
) {
    val accent = LocalExtendedColorScheme.current.accentColor.color
    val muted = MaterialTheme.colorScheme.onSurfaceVariant

    Row(
        modifier =
            modifier
                .fillMaxWidth()
                .height(TrackRowHeight)
                .background(
                    if (isPlaying) {
                        MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.35f)
                    } else {
                        Color.Transparent
                    },
                ).clickable(onClick = onClick)
                .padding(horizontal = Spacing.lg),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(
            text = if (song.trackNumber > 0) song.trackNumber.toString() else "",
            style = MonoTabularNumerals,
            color = if (isPlaying) accent else muted.copy(alpha = 0.7f),
            textAlign = TextAlign.End,
            modifier = Modifier.width(TrackNumberWidth),
        )

        Spacer(Modifier.width(Spacing.md))

        Box(modifier = Modifier.weight(1f)) {
            Text(
                text = song.title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = if (isPlaying) FontWeight.Bold else FontWeight.Normal,
                color = if (isPlaying) accent else MaterialTheme.colorScheme.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }

        Spacer(Modifier.width(Spacing.sm))

        Text(
            text = formatDuration(song.duration),
            style = MonoTabularNumerals,
            color = muted,
        )

        trailing()
    }
}
