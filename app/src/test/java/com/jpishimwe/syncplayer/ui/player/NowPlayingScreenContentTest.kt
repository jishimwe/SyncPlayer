package com.jpishimwe.syncplayer.ui.player

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.Rating
import junit.framework.TestCase.assertTrue
import org.junit.Rule
import org.junit.Test

/**
 * WARNING -- these cases are compiled but never executed.
 *
 * The module runs `useJUnitPlatform()` with only the JUnit 5 engine on the test runtime classpath;
 * there is no vintage engine, so these JUnit 4 cases produce no result XML and count for nothing
 * in the suite total. That was already true before 2A, which is how this file kept asserting on a
 * `FavoriteButton` while the androidTest namesake caught real regressions.
 *
 * They are updated rather than deleted so the file does not silently rot further, but the coverage
 * that MATTERS lives in `app/src/androidTest/.../NowPlayingScreenContentTest.kt`. Fixing the
 * runner is its own change.
 */
class NowPlayingScreenContentTest {
    @get:Rule
    val composeTestRule = createComposeRule()

    @Test
    fun `the fifth star sets Rating EXCELLENT`() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.NONE,
            )
        }

        composeTestRule.onNodeWithContentDescription("Rate 5 out of 5").performClick()
        assertTrue(events.contains(PlayerEvent.SetRating(Rating.EXCELLENT)))
    }

    @Test
    fun `tapping the current star clears the rating`() {
        val events = mutableListOf<PlayerEvent>()

        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(),
                onEvent = { events.add(it) },
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.GOOD,
            )
        }

        composeTestRule.onNodeWithContentDescription("Rate 3 out of 5").performClick()
        assertTrue(events.contains(PlayerEvent.SetRating(Rating.NONE)))
    }

    @Test
    fun `all five cells are present whatever the rating`() {
        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(),
                onEvent = {},
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.EXCELLENT,
            )
        }

        (1..5).forEach { star ->
            composeTestRule.onNodeWithContentDescription("Rate $star out of 5").assertExists()
        }
    }

    @Test
    fun `no favourite heart remains on the screen`() {
        composeTestRule.setContent {
            NowPlayingScreenContent(
                uiState = PlayerUiState(),
                onEvent = {},
                onNavigateBack = {},
                onAddToPlaylist = {},
                formatTime = { "0:00" },
                rating = Rating.EXCELLENT,
            )
        }

        composeTestRule.onNodeWithContentDescription("Remove from favorites").assertDoesNotExist()
    }
}
