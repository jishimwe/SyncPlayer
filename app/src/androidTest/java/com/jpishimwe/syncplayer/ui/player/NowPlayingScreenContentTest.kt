package com.jpishimwe.syncplayer.ui.player

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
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

        composeTestRule.onNodeWithContentDescription("Play").performScrollTo().performClick()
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

        composeTestRule.onNodeWithContentDescription("Pause").performScrollTo().performClick()
        assertTrue(events.contains(PlayerEvent.PlayPause))
    }

    /** The fourth coding of playing state, after weight, colour and glyph. */
    @Test
    fun statesThePlayingStateInWords() {
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PLAYING),
        )

        composeTestRule.onNodeWithText("PLAYING").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun statesThePausedStateInWords() {
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PAUSED),
        )

        composeTestRule.onNodeWithText("PAUSED").performScrollTo().assertIsDisplayed()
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

        composeTestRule.onNodeWithContentDescription("Skip next").performScrollTo().performClick()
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

        composeTestRule
            .onNodeWithContentDescription("Skip previous")
            .performScrollTo()
            .performClick()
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

    /**
     * Faves is a threshold, not a fixed pair of stars (#97) -- a rating below a non-default
     * [NowPlayingRatingRow.favesThreshold] must not carry the suffix that names it "in Faves".
     * Composed directly, since [NowPlayingScreenContent] does not expose the threshold parameter
     * (there is no settings row yet to supply anything other than the default).
     */
    @Test
    fun ratingRow_hidesInFavesSuffixBelowANonDefaultThreshold() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                NowPlayingRatingRow(
                    rating = Rating.GREAT,
                    skin = rememberNowPlayingSkin(swatch = null),
                    onSetRating = {},
                    favesThreshold = Rating.EXCELLENT,
                )
            }
        }

        composeTestRule.onNodeWithText("GREAT").assertIsDisplayed()
        composeTestRule.onNodeWithText("GREAT · IN FAVES").assertDoesNotExist()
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
        assertEquals(listOf(PlayerEvent.SetRating(Rating.EXCELLENT)), events)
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

    /** The heart is gone: EXCELLENT is the fifth star, not a separate control. */
    @Test
    fun noFavouriteHeartRemains() {
        setScreen(uiState = PlayerUiState(currentSong = testSong()), rating = Rating.EXCELLENT)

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
                    // The strip names the song at nextQueueIndex, not at currentQueueIndex + 1
                    // (#108), so it stays right under shuffle. Left at its -1 default the strip
                    // has no next song and drops out of the tree entirely. The count beside it is
                    // carried in play order for the same reason, so it is stated rather than
                    // derived from the queue's size.
                    nextQueueIndex = 1,
                    upNextCount = 1,
                ),
        )

        composeTestRule.onNodeWithText("Second Song").performScrollTo().assertIsDisplayed()
        composeTestRule.onNodeWithText("UP NEXT 1").performScrollTo().assertIsDisplayed()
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

    // ── transport rhythm and toggle state ─────────────────────────────────────

    /**
     * The one case that would have caught the first pass's worst divergence.
     *
     * With the transport bottom-anchored, every dp by which a real phone is taller than the
     * 360x760 artboard pooled into a single void between the rating and the transport -- 107dp
     * measured on a 1080x2400 capture against the drawing's 40. In flow, the gap is the artboard's
     * rhythm regardless of screen height, and the leftover falls below the up-next strip. Icons
     * never reach the semantics tree, so spacing is the only part of a restyle a test can see;
     * this asserts the part it can.
     */
    @Test
    fun transportFollowsTheRatingByTheArtboardsGapNotTheLeftoverHeight() {
        setScreen(
            uiState =
                PlayerUiState(currentSong = testSong(), playbackState = PlaybackState.PAUSED),
        )

        val ratingBottom =
            composeTestRule
                .onNodeWithContentDescription("Rate 5 out of 5")
                .getUnclippedBoundsInRoot()
                .bottom
        val transportTop =
            composeTestRule.onNodeWithContentDescription("Play").getUnclippedBoundsInRoot().top
        val gap = transportTop - ratingBottom

        // 40dp of spacer plus the rating's own threshold line, which lives inside the rating block
        // rather than floating in the gap as the drawing had it. The ceiling is what matters: the
        // void must not grow with the screen.
        assertTrue("rating to transport gap was $gap", gap > 30.dp && gap < 80.dp)
    }

    /**
     * ON and OFF stay distinguishable to TalkBack across the toggle, which is the only part of the
     * control a test can reach: the rule under the glyph is drawn, not semantic. What this pins is
     * that both states exist and are named. It cannot see the change that mattered -- the filled
     * pink badge `Icons.Default.ShuffleOn` drew, which no assertion in this suite can reach and
     * which had to be caught by eye on a screenshot.
     */
    @Test
    fun shuffleNamesItsOnAndOffStates() {
        var enabled by mutableStateOf(false)
        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(currentSong = testSong(), isShuffleEnabled = enabled),
                onEvent = {},
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Shuffle off").assertExists()
        enabled = true
        composeTestRule.onNodeWithContentDescription("Shuffle on").assertExists()
    }

    @Test
    fun repeatNamesAllThreeOfItsStates() {
        var mode by mutableStateOf(RepeatMode.OFF)
        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(currentSong = testSong(), repeatMode = mode),
                onEvent = {},
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Repeat off").assertExists()
        mode = RepeatMode.ALL
        composeTestRule.onNodeWithContentDescription("Repeat all").assertExists()
        mode = RepeatMode.ONE
        composeTestRule.onNodeWithContentDescription("Repeat one").assertExists()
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
                onAddToPlaylist = {},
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
