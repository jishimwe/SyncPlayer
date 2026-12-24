package com.jpishimwe.syncplayer.ui.player

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTouchInput
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * The queue opened from Now Playing must act on its songs like the one opened from the mini player
 * (#232): it used to draw these buttons with nothing behind them.
 */
class NowPlayingQueueActionsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<PlayerEvent>()
    private val addedToPlaylist = mutableListOf<List<Long>>()

    // "Song 0" plays; the up-next list starts at "Song 1". Queue-item ids (q1) and song ids (101)
    // differ, so passing one where the other belongs fails.
    private val queue =
        (0..6).map { QueueItem(song = song(it), index = it, id = "q$it") }

    @Test
    fun menu_playNext_movesThatQueueItem() {
        openQueue()

        openMenuOf(3)
        composeTestRule.onNodeWithText("Play next").performClick()

        assertReached(events = listOf(PlayerEvent.MoveQueueItemsNext(setOf("q3"))))
    }

    @Test
    fun menu_addToPlaylist_passesThatSong() {
        openQueue()

        openMenuOf(3)
        composeTestRule.onNodeWithText("Add to playlist").performClick()

        assertReached(playlist = listOf(listOf(103L)))
    }

    @Test
    fun selectMode_playNext_movesTheTickedItems() {
        openQueue()

        tickSongs2And4()
        tapBarAction("Play next")

        assertReached(events = listOf(PlayerEvent.MoveQueueItemsNext(setOf("q2", "q4"))))
    }

    @Test
    fun selectMode_addToPlaylist_passesTheTickedSongs() {
        openQueue()

        tickSongs2And4()
        tapBarAction("Add to playlist")

        assertReached(playlist = listOf(listOf(102L, 104L)))
    }

    @Test
    fun selectMode_remove_dropsTheTickedItems() {
        openQueue()

        tickSongs2And4()
        tapBarAction("Remove")

        assertReached(events = listOf(PlayerEvent.RemoveQueueItems(setOf("q2", "q4"))))
    }

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun openQueue() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                NowPlayingScreenContent(
                    uiState =
                        PlayerUiState(
                            currentSong = queue.first().song,
                            duration = 200_000L,
                            queue = queue,
                            currentQueueIndex = 0,
                        ),
                    onEvent = { events += it },
                    onNavigateBack = {},
                    onAddToPlaylist = { addedToPlaylist += it },
                    formatTime = { "0:00" },
                    rating = Rating.NONE,
                )
            }
        }
        composeTestRule.onNodeWithContentDescription("Queue").performClick()
        composeTestRule.waitForIdle()
    }

    /** Small screens do not fit the list, and select mode's bar covers its foot. */
    private fun scrollToSong(number: Int) {
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToIndex(number - 1)
    }

    private fun openMenuOf(number: Int) {
        scrollToSong(number)
        composeTestRule
            .onNode(
                hasContentDescription("More options") and
                    hasAnyAncestor(hasText("Song $number")),
            ).performClick()
    }

    private fun tickSongs2And4() {
        scrollToSong(2)
        composeTestRule.onNodeWithText("Song 2").performTouchInput { longClick() }
        scrollToSong(4)
        composeTestRule.onNodeWithText("Song 4").performClick()
    }

    /** A bar too narrow for every verb keeps some of them behind More. */
    private fun tapBarAction(label: String) {
        if (composeTestRule.onAllNodesWithText(label).fetchSemanticsNodes().isEmpty()) {
            composeTestRule.onNodeWithText("More").performClick()
        }
        composeTestRule.onNodeWithText(label).performClick()
    }

    /** Exactly these and nothing else, so a tap that also did something wrong fails too. */
    private fun assertReached(
        events: List<PlayerEvent> = emptyList(),
        playlist: List<List<Long>> = emptyList(),
    ) {
        composeTestRule.runOnIdle {
            assertEquals(events, this.events)
            assertEquals(playlist, addedToPlaylist)
        }
    }

    private fun song(number: Int) =
        Song(
            id = 100L + number,
            title = "Song $number",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 200_000L,
            trackNumber = number,
            year = 2024,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )
}
