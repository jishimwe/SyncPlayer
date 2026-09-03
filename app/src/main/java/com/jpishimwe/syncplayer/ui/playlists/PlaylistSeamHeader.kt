package com.jpishimwe.syncplayer.ui.playlists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.scaledFromTopStart
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import java.util.Locale

/**
 * The title's second size, as a fraction of its first. 17sp against the pivot's 36sp -- the same
 * trade Album and Artist detail make, so all three detail headers compact to one line at the same
 * scale. `PlaylistName2.dc.html` draws it too.
 */
private const val PINNED_TITLE_SCALE = 17f / 36f

private val HeaderTopPadding: Dp = 18.dp
private val HeaderBottomPadding: Dp = 12.dp
private val TitleToMetaGap: Dp = 10.dp

/** Uppercase and tracked -- duplicated from `ArtistSeamHeader`'s own `MetaLabel`, not shared. */
private val MetaLabel: TextStyle =
    TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.SemiBold,
        fontSize = 11.sp,
        letterSpacing = 0.13.em,
        fontFeatureSettings = "tnum",
    )

/**
 * The playlist name at the pivot's own scale, trading down to a compact line as the seam travels,
 * with the meta fact ("N songs · Xh Ym") collapsing to zero beneath it.
 *
 * Follows `ArtistSeamHeader`, not `AlbumSeamHeader`: the name scales via [scaledFromTopStart] and
 * the meta line runs the same transform in reverse (1 -> 0) so it shrinks out of the way while the
 * title compacts. Unlike Artist detail there is no facet switch to keep in the meta's place -- a
 * playlist is one flat list -- so once the seam pins, only the compact name remains.
 * `PlaylistName2.dc.html` is explicit that the meta line is what gets dropped.
 *
 * This also sidesteps Album detail's one recorded drawing-was-wrong defect, where the kept mono
 * meta label read louder than the compact title above it: here the meta label is gone by the time
 * the title finishes compacting.
 */
@Composable
fun PlaylistSeamHeader(
    playlistName: String,
    songCount: Int,
    totalDurationMs: Long,
    collapseFraction: () -> Float,
    modifier: Modifier = Modifier,
) {
    val meta =
        pluralStringResource(
            R.plurals.playlist_song_summary,
            songCount,
            songCount,
            formatPlaylistTotalDuration(totalDurationMs),
        ).uppercase(Locale.getDefault())

    Column(
        modifier =
            modifier
                .fillMaxWidth()
                .clipToBounds()
                .padding(
                    start = Spacing.lg,
                    end = Spacing.lg,
                    top = HeaderTopPadding,
                    bottom = HeaderBottomPadding,
                ),
    ) {
        Text(
            text = playlistName.lowercase(Locale.getDefault()),
            style = MaterialTheme.typography.displaySmall,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier.scaledFromTopStart {
                    1f + (PINNED_TITLE_SCALE - 1f) * collapseFraction()
                },
        )

        Text(
            text = meta,
            style = MetaLabel,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier =
                Modifier
                    .scaledFromTopStart { 1f - collapseFraction() }
                    .padding(top = TitleToMetaGap),
        )
    }
}

/** Arrival and pinned both, plus a long name, so the single-line trade is visible. */
@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun PlaylistSeamHeaderPreview() {
    SyncPlayerTheme(darkTheme = true) {
        Column {
            PlaylistSeamHeader(
                playlistName = "My Favourites",
                songCount = 42,
                totalDurationMs = 9_180_000L,
                collapseFraction = { 0f },
            )
            PlaylistSeamHeader(
                playlistName = "My Very Long and Detailed Playlist Name That Overflows",
                songCount = 42,
                totalDurationMs = 9_180_000L,
                collapseFraction = { 1f },
            )
        }
    }
}
