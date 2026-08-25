package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

@Preview(showBackground = true, backgroundColor = 0xFF111113)
@Composable
private fun MiniPlayerPreview() {
    SyncPlayerTheme(darkTheme = true) {
        val fakeSong =
            Song(
                id = 1L,
                title = "Fe3O4: FORWARD",
                artist = "NMIXX",
                albumArtist = "NMIXX",
                album = "Fe3O4",
                albumId = 1L,
                duration = 213000L,
                trackNumber = 1,
                year = 2024,
                dateAdded = 0L,
                contentUri = null,
                albumArtUri = null,
            )
        Column {
            // No song loaded — duration is 0, must not crash or show NaN
            MiniPlayer(
                uiState = PlayerUiState(),
                onEvent = {},
                onClick = {},
            )

            Spacer(Modifier.height(Spacing.sm))
            // Paused, mid-queue
            MiniPlayer(
                uiState =
                    PlayerUiState(
                        currentSong = fakeSong,
                        playbackState = PlaybackState.PAUSED,
                        currentPosition = 65_000L,
                        duration = 213_000L,
                        queue = List(5) { QueueItem(fakeSong, it) },
                        currentQueueIndex = 2,
                    ),
                onEvent = {},
                onClick = {},
            )
            Spacer(Modifier.height(Spacing.sm))
            // Playing, last track — up-next segment omitted
            MiniPlayer(
                uiState =
                    PlayerUiState(
                        currentSong = fakeSong,
                        playbackState = PlaybackState.PLAYING,
                        currentPosition = 65_000L,
                        duration = 213_000L,
                        queue = List(3) { QueueItem(fakeSong, it) },
                        currentQueueIndex = 2,
                    ),
                onEvent = {},
                onClick = {},
                navigationBarInset = Spacing.lg,
            )
        }
    }
}
