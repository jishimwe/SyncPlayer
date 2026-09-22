package com.jpishimwe.syncplayer.ui.playlists

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.shared.SeamHeaderLayout
import com.jpishimwe.syncplayer.ui.shared.TitleToMetaGap
import com.jpishimwe.syncplayer.ui.shared.scaledFromTopStart
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.MetaLabelDefault
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import com.jpishimwe.syncplayer.ui.theme.rememberDisplayLocale
import com.jpishimwe.syncplayer.util.formatTotalDuration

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
    val locale = rememberDisplayLocale()
    val meta =
        pluralStringResource(
            R.plurals.playlist_song_summary,
            songCount,
            songCount,
            formatTotalDuration(totalDurationMs),
        ).uppercase(locale)

    SeamHeaderLayout(
        title = playlistName.lowercase(locale),
        collapseFraction = collapseFraction,
        modifier = modifier,
    ) {
        Text(
            text = meta,
            style = MetaLabelDefault,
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
