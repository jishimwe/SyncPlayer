package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@HardCasePreviews
@Composable
private fun SongItemPreview() {
    SyncPlayerTheme(darkTheme = true) {
        val fakeSong =
            Song(
                id = 1,
                title = "Blinding Lights",
                artist = "The Weeknd",
                albumArtist = "The Weeknd",
                album = "After Hours",
                duration = 200000L,
                albumArtUri = null,
                playCount = 12,
                rating = Rating.GREAT.value,
                lastPlayed = 0L,
                albumId = 1,
                trackNumber = 1,
                year = 1993,
                dateAdded = 2026,
                contentUri = null,
                lastModified = 0L,
            )
        val menu =
            SongMenu(
                onPlayNext = {},
                onPlayNow = {},
                onAddToQueue = {},
                onAddToPlaylist = {},
                onGoToArtist = {},
                onGoToAlbum = {},
            )
        Column {
            SongItem(
                song = fakeSong,
                onClick = {},
                isSelected = true,
                menu = menu,
            )
            SongItem(
                song = fakeSong,
                onClick = {},
                isPlaying = true,
                menu = menu,
            )
            // Unrated and unplayed: no star segment, and a blank first numeral line
            // rather than a "0" (13e).
            SongItem(
                song = fakeSong.copy(rating = 0, playCount = 0),
                onClick = {},
                menu = menu,
            )
            // A long artist must ellipsise without taking the state segments with it (13d).
            SongItem(
                song = fakeSong.copy(artist = "Nick Cave and the Bad Seeds"),
                onClick = {},
                isPlaying = true,
                menu = menu,
            )
            // SongItemVariant.Reorderable is exercised in ReorderableColumn-hosted instrumented
            // tests (QueueSheet, PlaylistDetail); a static @Preview cannot supply the
            // ReorderableCollectionItemScope it now requires.
        }
    }
}
