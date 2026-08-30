package com.jpishimwe.syncplayer.ui.player

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * The suite that actually runs against this screen. Its `src/test` namesake is compiled but never
 * executed -- the module runs `useJUnitPlatform()` with no vintage engine, so its JUnit 4 cases
 * produce no result XML at all. Anything that must hold has to be asserted here.
 */
class NowPlayingScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // ── track info ────────────────────────────────────────────────────────────

    @Test
    fun displaysCurrentSongTitleLowercasedAndArtist() {
        setScreen(
            uiState =
                PlayerUiState(
                    currentSong = testSong(title = "Bohemian Rhapsody", artist = "Queen"),
                ),
        )

        // 2A sets the title in the pivot header's role, which is lowercase everywhere it appears.
        composeTestRule.onNodeWithText("bohemian rhapsody").assertIsDisplayed()
        composeTestRule.onNodeWithText("Queen").assertIsDisplayed()
    }

    @Test
    fun showsNoSongTitleWhenNoCurrentSong() {
        setScreen(uiState = PlayerUiState(currentSong = null))

        composeTestRule.onNodeWithText("Now Playing").assertDoesNotExist()
    }

    @Test
    fun showsNeverPlayedForAnUnplayedSong() {
        setScreen(uiState = PlayerUiState(currentSong = testSong()))

        composeTestRule.onNodeWithText("NEVER PLAYED").assertIsDisplayed()
    }

    @Test
    fun showsPlayCountForAPlayedSong() {
        setScreen(uiState = PlayerUiState(currentSong = testSong().copy(playCount = 3)))

        composeTestRule.onNodeWithText("3 PLAYS").assertIsDisplayed()
    }

    // ── play / pause ──────────────────────────────────────────────────────────

    @Test
    fun clickingPlayPause_firesPlayPauseEvent() {
        val events = mutableListOf<PlayerEvent>()
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PAUSED),
            onEvent = { events.add(it) },
        )

        composeTestRule.onNodeWithContentDescription("Play").performClick()
        assertTrue(events.contains(PlayerEvent.PlayPause))
    }

    @Test
    fun clickingPause_firesPlayPauseEvent() {
        val events = mutableListOf<PlayerEvent>()
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PLAYING),
            onEvent = { events.add(it) },
        )

        composeTestRule.onNodeWithContentDescription("Pause").performClick()
        assertTrue(events.contains(PlayerEvent.PlayPause))
    }

    /** The fourth coding of playing state, after weight, colour and glyph. */
    @Test
    fun statesThePlayingStateInWords() {
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PLAYING),
        )

        composeTestRule.onNodeWithText("PLAYING").assertIsDisplayed()
    }

    @Test
    fun statesThePausedStateInWords() {
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PAUSED),
        )

        composeTestRule.onNodeWithText("PAUSED").assertIsDisplayed()
    }

    // ── skip ──────────────────────────────────────────────────────────────────

    @Test
    fun clickingSkipNext_firesSkipToNextEvent() {
        val events = mutableListOf<PlayerEvent>()
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PLAYING),
            onEvent = { events.add(it) },
        )

        composeTestRule.onNodeWithContentDescription("Skip next").performClick()
        assertTrue(events.contains(PlayerEvent.SkipToNext))
    }

    @Test
    fun clickingSkipPrevious_firesSkipToPreviousEvent() {
        val events = mutableListOf<PlayerEvent>()
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PLAYING),
            onEvent = { events.add(it) },
        )

        composeTestRule.onNodeWithContentDescription("Skip previous").performClick()
        assertTrue(events.contains(PlayerEvent.SkipToPrevious))
    }

    // ── rating: five cells, always ────────────────────────────────────────────

    @Test
    fun ratingRow_showsAllFiveCellsWhenUnrated() {
        setScreen(uiState = PlayerUiState(currentSong = testSong()), rating = Rating.NONE)

        (1..5).forEach { star ->
            composeTestRule.onNodeWithContentDescription("Rate $star out of 5").assertExists()
        }
        composeTestRule.onNodeWithText("NOT RATED").assertIsDisplayed()
    }

    @Test
    fun ratingRow_stillShowsAllFiveCellsWhenRated() {
        setScreen(uiState = PlayerUiState(currentSong = testSong()), rating = Rating.GREAT)

        (1..5).forEach { star ->
            composeTestRule.onNodeWithContentDescription("Rate $star out of 5").assertExists()
        }
        composeTestRule.onNodeWithText("GREAT · IN FAVES").assertIsDisplayed()
    }

    @Test
    fun ratingRow_statesTheFavouritesThreshold() {
        setScreen(uiState = PlayerUiState(currentSong = testSong()), rating = Rating.NONE)

        composeTestRule.onNodeWithText("FAVES FROM HERE").assertIsDisplayed()
    }

    @Test
    fun clickingTheFifthStar_firesSetRatingFavorite() {
        val events = mutableListOf<PlayerEvent>()
        setScreen(
            uiState = PlayerUiState(currentSong = testSong()),
            onEvent = { events.add(it) },
            rating = Rating.NONE,
        )

        composeTestRule.onNodeWithContentDescription("Rate 5 out of 5").performClick()
        assertEquals(listOf(PlayerEvent.SetRating(Rating.FAVORITE)), events)
    }

    @Test
    fun clickingTheCurrentStar_clearsTheRating() {
        val events = mutableListOf<PlayerEvent>()
        setScreen(
            uiState = PlayerUiState(currentSong = testSong()),
            onEvent = { events.add(it) },
            rating = Rating.GOOD,
        )

        composeTestRule.onNodeWithContentDescription("Rate 3 out of 5").performClick()
        assertEquals(listOf(PlayerEvent.SetRating(Rating.NONE)), events)
    }

    /** The heart is gone: FAVORITE is the fifth star, not a separate control. */
    @Test
    fun noFavouriteHeartRemains() {
        setScreen(uiState = PlayerUiState(currentSong = testSong()), rating = Rating.FAVORITE)

        composeTestRule.onNodeWithContentDescription("Add to favorites").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Remove from favorites").assertDoesNotExist()
    }

    // ── up next ───────────────────────────────────────────────────────────────

    @Test
    fun upNextStrip_namesTheNextSong() {
        val next = testSong(title = "Second Song").copy(id = 2L)
        setScreen(
            uiState =
                PlayerUiState(
                    currentSong = testSong(),
                    queue =
                        listOf(
                            QueueItem(song = testSong(), index = 0, id = "a"),
                            QueueItem(song = next, index = 1, id = "b"),
                        ),
                    currentQueueIndex = 0,
                ),
        )

        composeTestRule.onNodeWithText("Second Song").assertIsDisplayed()
        composeTestRule.onNodeWithText("UP NEXT 1").assertIsDisplayed()
    }

    @Test
    fun upNextStrip_isAbsentWhenNothingFollows() {
        setScreen(
            uiState =
                PlayerUiState(
                    currentSong = testSong(),
                    queue = listOf(QueueItem(song = testSong(), index = 0, id = "a")),
                    currentQueueIndex = 0,
                ),
        )

        composeTestRule.onNodeWithText("UP NEXT 0").assertDoesNotExist()
        // The queue is still reachable from the top bar, which is the strip's fallback.
        composeTestRule.onNodeWithContentDescription("Queue").assertIsDisplayed()
    }

    // ── navigate back ─────────────────────────────────────────────────────────

    @Test
    fun clickingBackButton_invokesNavigateBack() {
        var navigatedBack = false
        setScreen(
            uiState = PlayerUiState(currentSong = testSong()),
            onNavigateBack = { navigatedBack = true },
        )

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(navigatedBack)
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun setScreen(
        uiState: PlayerUiState,
        onEvent: (PlayerEvent) -> Unit = {},
        onNavigateBack: () -> Unit = {},
        rating: Rating = Rating.NONE,
    ) {
        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = uiState,
                onEvent = onEvent,
                onNavigateBack = onNavigateBack,
                formatTime = { "0:00" },
                rating = rating,
            )
        }
    }

    private fun testSong(
        title: String = "Song Title",
        artist: String = "Artist",
    ) = Song(
        id = 1L,
        title = title,
        artist = artist,
        albumArtist = artist,
        album = "Album",
        albumId = 1,
        duration = 200_000,
        trackNumber = 1,
        year = 2024,
        dateAdded = 1000L,
        contentUri = null,
        albumArtUri = null,
    )
}
