package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Behavioural coverage for Direction G's `LibraryTile`
 * (`docs/features/screen-refinement/library-grids-plan.md`). Drives the stateless
 * [LibraryTileContent] so the scrim alpha is an input, not a Coil/Palette result.
 */
class LibraryTileContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val longName = "The ReVe Festival 2022 - Feel My Rhythm and Then Some More Words"

    private fun setTile(
        name: String = "Red Velvet",
        subtitle: String = "K-pop · 42 songs",
        coverUri: String? = null,
        scrimAlpha: Float = 0f,
        playbackState: LibraryPlaybackState = LibraryPlaybackState.None,
        onPlayPause: () -> Unit = {},
        onClick: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                LibraryTileContent(
                    name = name,
                    subtitle = subtitle,
                    coverUri = coverUri,
                    scrimAlpha = scrimAlpha,
                    playbackState = playbackState,
                    onPlayPause = onPlayPause,
                    onClick = onClick,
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
    fun coverlessTile_rendersNameExactlyOnce_noWatermark() {
        setTile(name = "Metallica", coverUri = null)

        // A monogram/watermark of the same string would be a second node; Direction G drops it.
        composeTestRule.onAllNodesWithText("Metallica").assertCountEquals(1)
    }

    @Test
    fun longName_stillRenders_singleNode() {
        setTile(name = longName)

        // maxLines = 2 + ellipsis: the text node is still present and is the only one.
        composeTestRule.onAllNodesWithText(longName, substring = true).assertCountEquals(1)
    }

    @Test
    fun playingState_showsEqualiserMarkerWord() {
        setTile(name = "Red Velvet", playbackState = LibraryPlaybackState.Playing)

        composeTestRule.onNodeWithText("PLAYING").assertIsDisplayed()
        composeTestRule.onNodeWithText("Red Velvet").assertIsDisplayed()
    }

    @Test
    fun pausedState_dropsMarkerWord_keepsName() {
        setTile(name = "Red Velvet", playbackState = LibraryPlaybackState.Paused)

        composeTestRule.onAllNodesWithText("PLAYING").assertCountEquals(0)
        composeTestRule.onNodeWithText("Red Velvet").assertIsDisplayed()
    }

    @Test
    fun noneState_hasNoMarkerWord() {
        setTile(name = "Red Velvet", playbackState = LibraryPlaybackState.None)

        composeTestRule.onAllNodesWithText("PLAYING").assertCountEquals(0)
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
}
