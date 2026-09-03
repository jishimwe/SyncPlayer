package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.theme.Spacing
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

private fun previewSong(
    id: Long,
    title: String,
) = Song(
    id = id,
    title = title,
    artist = "NMIXX",
    albumArtist = "NMIXX",
    album = "Fe3O4",
    albumId = 1L,
    duration = 213_000L,
    trackNumber = 1,
    year = 2024,
    dateAdded = 0L,
    contentUri = null,
    albumArtUri = null,
)

/**
 * The three states DF1 is drawn for: playing with a queue, paused with a queue, and day one --
 * no art, nothing queued, 0:00.
 *
 * `albumArtUri` is null in all three, so every preview also exercises the cover fallback; the
 * missing-art disc was a real defect on device before this direction, not a hypothetical.
 */
@Preview(showBackground = true, backgroundColor = 0xFF141313, widthDp = 390)
@Composable
private fun MiniPlayerPreview() {
    SyncPlayerTheme(darkTheme = true) {
        val current = previewSong(1L, "strange clouds")
        val queue =
            listOf(
                QueueItem(current, 0, id = "0"),
                QueueItem(previewSong(2L, "Party at a Rich Dude's House"), 1, id = "1"),
            ) +
                List(
                    10,
                ) { QueueItem(previewSong(10L + it, "Track ${it + 3}"), it + 2, id = "${it + 2}") }

        Column(
            modifier =
                Modifier
                    .fillMaxWidth()
                    .background(MaterialTheme.colorScheme.surface),
        ) {
            // Playing, eleven queued -- the populated DF1 artboard.
            MiniPlayer(
                uiState =
                    PlayerUiState(
                        currentSong = current,
                        playbackState = PlaybackState.PLAYING,
                        currentPosition = 136_000L,
                        duration = 213_000L,
                        queue = queue,
                        currentQueueIndex = 0,
                    ),
                onEvent = {},
                onClick = {},
                onOpenQueue = {},
            )

            Spacer(Modifier.height(Spacing.sm))

            // Paused, still queued -- only the glyph and the stalled seam change.
            MiniPlayer(
                uiState =
                    PlayerUiState(
                        currentSong = current,
                        playbackState = PlaybackState.PAUSED,
                        currentPosition = 65_000L,
                        duration = 213_000L,
                        queue = queue,
                        currentQueueIndex = 0,
                    ),
                onEvent = {},
                onClick = {},
                onOpenQueue = {},
            )

            Spacer(Modifier.height(Spacing.sm))

            // Day one: no art, nothing queued, 0:00. No NEXT band, NOW centres in the full 80dp,
            // the seam drops to the bar's bottom edge unfilled.
            MiniPlayer(
                uiState =
                    PlayerUiState(
                        currentSong = previewSong(1L, "Wild Ones"),
                        playbackState = PlaybackState.PAUSED,
                        currentPosition = 0L,
                        duration = 232_000L,
                        queue = listOf(QueueItem(previewSong(1L, "Wild Ones"), 0, id = "0")),
                        currentQueueIndex = 0,
                    ),
                onEvent = {},
                onClick = {},
                navigationBarInset = Spacing.xl,
                onOpenQueue = {},
            )

            Spacer(Modifier.height(Spacing.sm))

            // Nothing loaded at all -- duration 0, must not show NaN or crash.
            MiniPlayer(
                uiState = PlayerUiState(),
                onEvent = {},
                onClick = {},
                onOpenQueue = {},
            )
        }
    }
}
