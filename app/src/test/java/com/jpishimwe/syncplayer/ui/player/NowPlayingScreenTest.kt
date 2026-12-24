package com.jpishimwe.syncplayer.ui.player

import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import junit.framework.TestCase
import org.junit.Rule
import org.junit.Test

/**
 * WARNING -- compiled, never executed. See the note on `NowPlayingScreenContentTest` in this
 * package: no vintage engine, so no JUnit 4 case in `src/test` runs.
 *
 * The proof is in this file's own history: it clicked content descriptions "Next" and "Previous",
 * which belong to the mini player and have never existed on this screen. A running test would have
 * failed the day it was written.
 */
class NowPlayingScreenTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    private val testSong =
        Song(
            id = 1,
            title = "Test Song",
            artist = "Test Artist",
            albumArtist = "Test Artist",
            album = "Test Album",
            albumArtUri = null,
            duration = 225000L,
            albumId = 1,
            trackNumber = 1,
            year = 1993,
            dateAdded = 2025,
            contentUri = null,
        )

    @Test
    fun nowPlayingScreen_displaysCurrentSong() {
        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(currentSong = testSong),
                onEvent = {},
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "3:45" },
                rating = Rating.NONE,
            )
        }

        // Lowercase: the title is set in the pivot header's role.
        composeTestRule.onNodeWithText("test song").assertIsDisplayed()
        composeTestRule.onNodeWithText("Test Artist").assertIsDisplayed()
    }

    @Test
    fun playButton_triggersPlayPauseEvent() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState =
                    PlayerUiState(
                        currentSong = testSong,
                        playbackState = PlaybackState.PAUSED,
                    ),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Play").performClick()
        TestCase.assertTrue(events.contains(PlayerEvent.PlayPause))
    }

    @Test
    fun pauseButton_triggersPlayPauseEvent() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState =
                    PlayerUiState(
                        currentSong = testSong,
                        playbackState = PlaybackState.PLAYING,
                    ),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Pause").performClick()
        TestCase.assertTrue(events.contains(PlayerEvent.PlayPause))
    }

    @Test
    fun skipNext_triggersSkipToNextEvent() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState =
                    PlayerUiState(
                        currentSong = testSong,
                        playbackState = PlaybackState.PLAYING,
                    ),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Skip next").performClick()
        TestCase.assertTrue(events.contains(PlayerEvent.SkipToNext))
    }

    @Test
    fun skipPrevious_triggersSkipToPreviousEvent() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState =
                    PlayerUiState(
                        currentSong = testSong,
                        playbackState = PlaybackState.PLAYING,
                    ),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Skip previous").performClick()
        TestCase.assertTrue(events.contains(PlayerEvent.SkipToPrevious))
    }

    @Test
    fun shuffleButton_triggersToggleShuffleEvent() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(currentSong = testSong),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Shuffle off").performClick()
        TestCase.assertTrue(events.contains(PlayerEvent.ToggleShuffle))
    }

    @Test
    fun repeatButton_triggersToggleRepeatEvent() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(currentSong = testSong),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Repeat off").performClick()
        TestCase.assertTrue(events.contains(PlayerEvent.ToggleRepeat))
    }
}
