package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.model.key
import com.jpishimwe.syncplayer.ui.shared.previewAlbums
import com.jpishimwe.syncplayer.ui.shared.previewArtist
import com.jpishimwe.syncplayer.ui.shared.previewSongBlindingLights
import com.jpishimwe.syncplayer.ui.shared.previewSongSaveYourTears
import com.jpishimwe.syncplayer.ui.shared.previewSongStarboy
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

private val previewSongs =
    listOf(
        previewSongBlindingLights,
        previewSongSaveYourTears,
        previewSongStarboy,
    )

/**
 * Albums facet, no photo -- both the default facet and the default ground. [previewArtist] has a
 * null `artUri`, which is the common case this direction designs for, not the edge case.
 */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Albums facet, no photo")
@Composable
private fun ArtistDetailAlbumsPreview() {
    SyncPlayerTheme(darkTheme = true) {
        ArtistDetailScreenContent(
            artist = previewArtist,
            artistName = "The Weeknd",
            songs = previewSongs,
            albums = previewAlbums,
            currentSongId = null,
            currentAlbumKey = previewAlbums.first().key,
            onSongClick = { _, _ -> },
            onAlbumClick = {},
            onPlayNext = {},
            onAddToQueue = {},
            onNavigateBack = {},
        )
    }
}

/** Songs facet -- leading artwork is each song's own album cover, first song playing. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Songs facet")
@Composable
private fun ArtistDetailSongsPreview() {
    SyncPlayerTheme(darkTheme = true) {
        ArtistDetailScreenContent(
            artist = previewArtist,
            artistName = "The Weeknd",
            songs = previewSongs,
            albums = previewAlbums,
            currentSongId = 1L,
            currentAlbumKey = null,
            onSongClick = { _, _ -> },
            onAlbumClick = {},
            onPlayNext = {},
            onAddToQueue = {},
            onNavigateBack = {},
            initialFacet = ArtistSubTab.Songs,
        )
    }
}

/** Empty state — no songs or albums loaded yet, no artist, no photo. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Empty state")
@Composable
private fun ArtistDetailEmptyPreview() {
    SyncPlayerTheme(darkTheme = true) {
        ArtistDetailScreenContent(
            artist = null,
            artistName = "Unknown Artist",
            songs = emptyList(),
            albums = emptyList(),
            currentSongId = null,
            currentAlbumKey = null,
            onSongClick = { _, _ -> },
            onAlbumClick = {},
            onPlayNext = {},
            onAddToQueue = {},
            onNavigateBack = {},
        )
    }
}
