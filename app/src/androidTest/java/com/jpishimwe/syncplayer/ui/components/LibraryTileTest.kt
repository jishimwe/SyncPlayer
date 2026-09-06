package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Behavioural coverage for the unified square grid tile (GRID-3,
 * `docs/features/screen-refinement/library-grids-plan.md`). Text lives in the opaque band, never
 * over the cover.
 */
class LibraryTileTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val longName = "The ReVe Festival 2022 - Feel My Rhythm and Then Some More Words"

    private fun setTile(
        name: String = "Red Velvet",
        subtitle: String = "K-pop · 42 songs",
        coverUri: String? = null,
        playbackState: LibraryPlaybackState = LibraryPlaybackState.None,
        onPlayPause: () -> Unit = {},
        onClick: () -> Unit = {},
        menuContent: @Composable (ColumnScope.(onDismiss: () -> Unit) -> Unit)? = null,
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                LibraryTile(
                    name = name,
                    subtitle = subtitle,
                    coverUri = coverUri,
                    playbackState = playbackState,
                    onPlayPause = onPlayPause,
                    onClick = onClick,
                    menuContent = menuContent,
                )
            }
        }
    }

    @Test
    fun rendersNameAndSubtitle() {
        setTile()

        composeTestRule.onNodeWithText("Red Velvet").assertIsDisplayed()
        composeTestRule.onNodeWithText("K-pop · 42 songs").assertIsDisplayed()
    }

    @Test
    fun name_isASingleNode_evenWhenLong() {
        setTile(name = longName)

        composeTestRule.onAllNodesWithText(longName, substring = true).assertCountEquals(1)
    }

    @Test
    fun playingState_marksTheTileWithTheEqualiserAndAccentName() {
        setTile(name = "Red Velvet", playbackState = LibraryPlaybackState.Playing)

        composeTestRule
            .onNodeWithTag(LIBRARY_TILE_PLAYING_GLYPH_TEST_TAG, useUnmergedTree = true)
            .assertIsDisplayed()
        composeTestRule.onNodeWithText("Red Velvet").assertIsDisplayed()
    }

    @Test
    fun pausedState_dropsTheEqualiser_keepsTheName() {
        setTile(name = "Red Velvet", playbackState = LibraryPlaybackState.Paused)

        composeTestRule
            .onAllNodesWithTag(LIBRARY_TILE_PLAYING_GLYPH_TEST_TAG, useUnmergedTree = true)
            .assertCountEquals(0)
        composeTestRule.onNodeWithText("Red Velvet").assertIsDisplayed()
    }

    @Test
    fun noneState_hasNoEqualiser() {
        setTile(name = "Red Velvet", playbackState = LibraryPlaybackState.None)

        composeTestRule
            .onAllNodesWithTag(LIBRARY_TILE_PLAYING_GLYPH_TEST_TAG, useUnmergedTree = true)
            .assertCountEquals(0)
    }

    @Test
    fun playControl_carriesNamedContentDescription_andFires() {
        var plays = 0
        setTile(name = "Red Velvet", onPlayPause = { plays++ })

        composeTestRule.onNodeWithContentDescription("Play Red Velvet").performClick()

        assertEquals(1, plays)
    }

    @Test
    fun playingState_playControlReadsPause() {
        setTile(name = "Red Velvet", playbackState = LibraryPlaybackState.Playing)

        composeTestRule.onNodeWithContentDescription("Pause Red Velvet").assertIsDisplayed()
    }

    @Test
    fun tileClick_fires() {
        var clicks = 0
        setTile(name = "Red Velvet", onClick = { clicks++ })

        composeTestRule.onNodeWithText("Red Velvet").performClick()

        assertEquals(1, clicks)
    }

    @Test
    fun noMenuContent_drawsNoOverflowButton() {
        setTile(name = "Red Velvet", menuContent = null)

        composeTestRule
            .onAllNodesWithContentDescription("Options for Red Velvet")
            .assertCountEquals(0)
    }

    @Test
    fun withMenuContent_overflowButtonOpensTheMenu_andItemFires() {
        var picked = 0
        setTile(
            name = "Red Velvet",
            menuContent = { onDismiss ->
                DropdownMenuItem(
                    text = { Text("Add to queue") },
                    onClick = {
                        onDismiss()
                        picked++
                    },
                )
            },
        )

        composeTestRule.onNodeWithContentDescription("Options for Red Velvet").performClick()
        composeTestRule.onNodeWithText("Add to queue").assertIsDisplayed()
        composeTestRule.onNodeWithText("Add to queue").performClick()

        assertEquals(1, picked)
    }
}
