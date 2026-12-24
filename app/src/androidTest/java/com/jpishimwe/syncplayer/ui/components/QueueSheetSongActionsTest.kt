package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.rating.RatedSignal
import com.jpishimwe.syncplayer.ui.songdetails.QueueSongActions
import com.jpishimwe.syncplayer.ui.songdetails.SongDetailsEvent
import com.jpishimwe.syncplayer.ui.songdetails.SongDetailsSheetContent
import com.jpishimwe.syncplayer.ui.songdetails.SongDetailsUiState
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Details and rating from the queue sheet, which is a window of its own (#215). */
class QueueSheetSongActionsTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var details by mutableStateOf<SongDetailsUiState>(SongDetailsUiState.Hidden)
    private var signal by mutableStateOf<RatedSignal?>(null)
    private val rated = mutableListOf<List<Long>>()
    private var queueDismissed = 0
    private var undone = 0

    // Song 2 is queued twice: two rows, two queue-item ids, one song.
    private val queue =
        listOf(1L, 2L, 3L, 2L).mapIndexed { index, id ->
            QueueItem(song = song(id), index = index, id = "q$index")
        }

    private fun setQueue() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                QueueSheet(
                    queue = queue,
                    currentIndex = 0,
                    currentPosition = 0L,
                    duration = 200_000L,
                    albumArtUri = null,
                    onDismiss = { queueDismissed++ },
                    onSongClick = {},
                    onRemove = {},
                    onReorder = { _, _ -> },
                    onClearQueue = {},
                    onMoveNext = {},
                    onRemoveItems = {},
                    onAddToPlaylist = {},
                    songActions =
                        QueueSongActions(
                            onShowDetails = { details = SongDetailsUiState.Loaded(song(it)) },
                            onRate = { rated += it },
                            ratedSignal = signal,
                            onUndoRating = {
                                undone++
                                signal = null
                            },
                            onRatedMessageGone = { signal = null },
                        ),
                )
                SongDetailsSheetContent(
                    uiState = details,
                    onEvent = {
                        if (it == SongDetailsEvent.Dismiss) details = SongDetailsUiState.Hidden
                    },
                )
            }
        }
        composeTestRule.waitForIdle()
    }

    @Test
    fun details_openAboveTheQueue_andBackReturnsToIt() {
        setQueue()

        // The current track has no menu, so the first one belongs to Song 2.
        composeTestRule.onAllNodesWithContentDescription("More options").onFirst().performClick()
        composeTestRule.onNodeWithText("Details").performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PLAY COUNT").assertExists()
        assertEquals(SongDetailsUiState.Loaded(song(2L)), details)

        Espresso.pressBackUnconditionally()
        composeTestRule.waitUntil(timeoutMillis = 5_000) { details == SongDetailsUiState.Hidden }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText("PLAY COUNT").assertDoesNotExist()
        composeTestRule.onNodeWithText("Song 3").assertExists()
        assertEquals("Back must close the details only", 0, queueDismissed)
    }

    @Test
    fun rate_takesASongQueuedTwiceOnce() {
        setQueue()

        composeTestRule
            .onAllNodesWithText("Song 2")
            .onFirst()
            .performTouchInput { longClick() }
        composeTestRule.onNodeWithText("Select all").performClick()
        composeTestRule.onNodeWithText("Rate").performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(listOf(1L, 2L, 3L)), rated) }
        composeTestRule.onNodeWithText("Select all").assertDoesNotExist()
    }

    @Test
    fun theRatedMessage_showsInsideTheSheet_withUndo() {
        setQueue()

        composeTestRule.runOnIdle { signal = RatedSignal(id = 0L, songCount = 3) }
        composeTestRule.waitUntil(timeoutMillis = 5_000) {
            composeTestRule
                .onAllNodesWithText("Rated 3 songs")
                .fetchSemanticsNodes()
                .isNotEmpty()
        }
        composeTestRule.onNodeWithText("Undo").performClick()

        composeTestRule.waitUntil(timeoutMillis = 5_000) { undone == 1 }
    }

    private fun song(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 200_000L,
            trackNumber = id.toInt(),
            year = 2024,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )
}
