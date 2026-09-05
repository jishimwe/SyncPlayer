package com.jpishimwe.syncplayer.ui.home.tabs

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

// Split out of HistoryTabScreen.kt (issue #37).

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun HistoryTabScreenPreview() {
    val songs =
        listOf(
            Song(
                id = 1,
                title = "Bohemian Rhapsody",
                artist = "Queen",
                albumArtist = "Queen",
                album = "A Night at the Opera",
                albumId = 1,
                duration = 355000,
                trackNumber = 1,
                year = 1975,
                dateAdded = 0,
                contentUri = null,
                albumArtUri = null,
            ),
            Song(
                id = 2,
                title = "Enter Sandman",
                artist = "Metallica",
                albumArtist = "Metallica",
                album = "Metallica",
                albumId = 2,
                duration = 331000,
                trackNumber = 1,
                year = 1991,
                dateAdded = 0,
                contentUri = null,
                albumArtUri = null,
            ),
        )
    SyncPlayerTheme(darkTheme = true) {
        HistoryTabScreenContent(
            recentSongs = songs,
            recentAlbums = emptyList(),
            recentArtists = emptyList(),
            currentSongId = 2L,
            currentAlbumId = null,
            currentArtistName = null,
            isPlaying = true,
            onSongClick = { _, _ -> },
            onAlbumClick = { _, _ -> },
            onAlbumPlayPause = {},
            onAlbumAddToQueue = {},
            onAlbumAddToPlaylist = {},
            onArtistClick = {},
            onArtistPlayPause = {},
            onPlayNext = {},
            onAddToQueue = {},
            onAddToPlaylist = {},
        )
    }
}
