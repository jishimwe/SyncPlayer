package com.jpishimwe.syncplayer.ui.player

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.tooling.preview.Preview
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.HardCasePreviews
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

internal val previewSong =
    Song(
        id = 1L,
        title = "Fe3O4: FORWARD",
        artist = "NMIXX",
        albumArtist = "NMIXX",
        album = "Fe3O4",
        albumId = 1L,
        albumArtUri = "android.resource://com.jpishimwe.syncplayer/${R.drawable.album_art}",
        duration = 213000L,
        trackNumber = 1,
        year = 2024,
        dateAdded = 0L,
        contentUri = null,
        playCount = 7,
    )

/** No cover: this is the day-one artboard, and the ground becomes the progress field. */
internal val previewSongNoArt =
    previewSong.copy(
        id = 2L,
        title = "Blah Blah Blah (Feat. 3OH!3)",
        artist = "Ke\$ha",
        album = "Animal + Cannibal",
        albumArtUri = null,
        playCount = 0,
    )

private val previewQueue =
    listOf(
        QueueItem(song = previewSong, index = 0, id = "a"),
        QueueItem(song = previewSongNoArt, index = 1, id = "b"),
    )

@Preview(showBackground = true, backgroundColor = 0xFF141313, widthDp = 360, heightDp = 760)
@Composable
private fun NowPlayingScreenContentPreview() {
    SyncPlayerTheme(darkTheme = true) {
        NowPlayingScreenContent(
            uiState =
                PlayerUiState(
                    currentSong = previewSong,
                    playbackState = PlaybackState.PLAYING,
                    currentPosition = 158000L,
                    duration = 213000L,
                    queue = previewQueue,
                    currentQueueIndex = 0,
                ),
            onEvent = {},
            onNavigateBack = {},
            onAddToPlaylist = {},
            formatTime = { ms -> "%d:%02d".format(ms / 60000, (ms / 1000) % 60) },
            rating = Rating.GREAT,
        )
    }
}

/**
 * Day one at 0:00 -- the state the first pass got wrong.
 *
 * With a two-tone progress field, zero progress meant one flat near-black rectangle sitting exactly
 * where a cover would be, which reads as a failed image load rather than a design. This preview
 * exists to keep that state in front of whoever next touches the ground.
 */
@Preview(showBackground = true, backgroundColor = 0xFF141313, widthDp = 360, heightDp = 760)
@Composable
private fun NowPlayingScreenContentDayOneAtZeroPreview() {
    SyncPlayerTheme(darkTheme = true) {
        NowPlayingScreenContent(
            uiState =
                PlayerUiState(
                    currentSong = previewSongNoArt,
                    playbackState = PlaybackState.PAUSED,
                    currentPosition = 0L,
                    duration = 172000L,
                    queue = previewQueue,
                    currentQueueIndex = 1,
                ),
            onEvent = {},
            onNavigateBack = {},
            onAddToPlaylist = {},
            formatTime = { ms -> "%d:%02d".format(ms / 60000, (ms / 1000) % 60) },
            rating = Rating.NONE,
        )
    }
}

/** Day one: no cover, never played, not rated, paused. */
@Preview(showBackground = true, backgroundColor = 0xFF141313, widthDp = 360, heightDp = 760)
@Composable
private fun NowPlayingScreenContentDayOnePreview() {
    SyncPlayerTheme(darkTheme = true) {
        NowPlayingScreenContent(
            uiState =
                PlayerUiState(
                    currentSong = previewSongNoArt,
                    playbackState = PlaybackState.PAUSED,
                    currentPosition = 14000L,
                    duration = 172000L,
                    queue = previewQueue,
                    currentQueueIndex = 1,
                ),
            onEvent = {},
            onNavigateBack = {},
            onAddToPlaylist = {},
            formatTime = { ms -> "%d:%02d".format(ms / 60000, (ms / 1000) % 60) },
            rating = Rating.NONE,
        )
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF141313)
@HardCasePreviews
@Composable
private fun NowPlayingRatingRowPreview() {
    SyncPlayerTheme(darkTheme = true) {
        val skin = rememberNowPlayingSkin(swatch = null)
        Column(
            verticalArrangement = Arrangement.spacedBy(16.dp),
            modifier = Modifier.background(skin.panel).padding(vertical = 16.dp),
        ) {
            NowPlayingRatingRow(rating = Rating.NONE, skin = skin, onSetRating = {})
            NowPlayingRatingRow(rating = Rating.GOOD, skin = skin, onSetRating = {})
            NowPlayingRatingRow(rating = Rating.EXCELLENT, skin = skin, onSetRating = {})
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF141313)
@Composable
private fun NowPlayingTrackInfoPreview() {
    SyncPlayerTheme(darkTheme = true) {
        val skin = rememberNowPlayingSkin(swatch = null)
        Column(
            verticalArrangement = Arrangement.spacedBy(24.dp),
            modifier =
                Modifier
                    .background(MaterialTheme.colorScheme.surfaceContainerLow)
                    .padding(vertical = 16.dp),
        ) {
            NowPlayingTrackInfo(song = previewSong, skin = skin)
            NowPlayingTrackInfo(song = previewSongNoArt, skin = skin)
            NowPlayingTrackInfo(song = null, skin = skin)
        }
    }
}

@Preview(showBackground = true, backgroundColor = 0xFF141313)
@Composable
private fun NowPlayingUpNextStripPreview() {
    SyncPlayerTheme(darkTheme = true) {
        NowPlayingUpNextStrip(
            upNextCount = 11,
            nextTitle = "Heart of a Lion (Kid Cudi Theme Music)",
            skin = rememberNowPlayingSkin(swatch = null),
            onClick = {},
        )
    }
}
