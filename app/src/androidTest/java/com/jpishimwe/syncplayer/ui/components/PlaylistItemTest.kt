package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The row's two controls have no text, so their labels are all a screen reader gets. */
class PlaylistItemTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val playlist = Playlist(id = 1L, name = "Road Trip", createdAt = 0L, songCount = 12)

    private fun setRow(
        playbackState: PlaylistPlaybackState = PlaylistPlaybackState.Default,
        songCount: Int = 12,
        onClick: () -> Unit = {},
        onPlayClick: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                PlaylistItem(
                    playlist = playlist.copy(songCount = songCount),
                    playbackState = playbackState,
                    onClick = onClick,
                    onPlayClick = onPlayClick,
                    onRename = {},
                    onDelete = {},
                )
            }
        }
    }

    @Test
    fun playControl_namesThePlaylist_andFires() {
        var plays = 0
        setRow(onPlayClick = { plays++ })

        composeTestRule.onNodeWithContentDescription("Play Road Trip").performClick()

        assertEquals(1, plays)
    }

    @Test
    fun playingState_pauseControlNamesThePlaylist() {
        setRow(playbackState = PlaylistPlaybackState.Playing)

        composeTestRule.onNodeWithContentDescription("Pause Road Trip").assertIsDisplayed()
    }

    @Test
    fun playingRow_saysSoInWords() {
        setRow(playbackState = PlaylistPlaybackState.Playing)
        composeTestRule.onNodeWithText("12 songs · 0:00 · now\u00A0playing").assertIsDisplayed()
    }

    @Test
    fun pausedRow_saysSoInWords() {
        setRow(playbackState = PlaylistPlaybackState.Paused)
        composeTestRule.onNodeWithText("12 songs · 0:00 · paused").assertIsDisplayed()
    }

    @Test
    fun otherRow_hasNoStateWords() {
        setRow()
        composeTestRule.onNodeWithText("12 songs · 0:00").assertIsDisplayed()
    }

    @Test
    fun emptyPlaylist_offersToAddSongs_andOpensItsPage() {
        var opened = 0
        var plays = 0
        setRow(songCount = 0, onClick = { opened++ }, onPlayClick = { plays++ })

        composeTestRule.onNodeWithContentDescription("Play Road Trip").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Add songs to Road Trip").performClick()

        assertEquals(1, opened)
        assertEquals(0, plays)
    }

    @Test
    fun overflowButton_namesThePlaylist_andOpensTheMenu() {
        setRow()

        composeTestRule.onNodeWithContentDescription("Options for Road Trip").performClick()

        composeTestRule
            .onNodeWithText(composeTestRule.activity.getString(R.string.playlist_rename))
            .assertIsDisplayed()
    }
}
