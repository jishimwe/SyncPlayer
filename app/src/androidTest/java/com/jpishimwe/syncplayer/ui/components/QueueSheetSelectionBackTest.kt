package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performTouchInput
import androidx.test.espresso.Espresso
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * Back in the queue sheet's select mode must clear the selection, not close the sheet. The sheet
 * is its own dialog window with its own back dispatcher, so the test presses the real Back key
 * (Espresso) -- calling the Activity's dispatcher would hit the wrong one and pass against the bug.
 */
class QueueSheetSelectionBackTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun selectedLabel() =
        composeTestRule.activity.resources
            .getQuantityString(R.plurals.selection_count, 1, 1)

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

    @Test
    fun back_inSelectMode_clearsSelectionThenClosesSheet() {
        var dismissed = 0
        val queue =
            (1L..3L).map {
                QueueItem(
                    song = song(it),
                    index = (it - 1).toInt(),
                    id = "q$it",
                )
            }
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                QueueSheet(
                    queue = queue,
                    currentIndex = 0,
                    currentPosition = 0L,
                    duration = 200_000L,
                    albumArtUri = null,
                    onDismiss = { dismissed++ },
                    onSongClick = {},
                    onRemove = {},
                    onReorder = { _, _ -> },
                    onClearQueue = {},
                    onMoveNext = {},
                    onRemoveItems = {},
                    onAddToPlaylist = {},
                )
            }
        }
        composeTestRule.waitForIdle()

        composeTestRule.onNodeWithText("Song 2").performTouchInput { longClick() }
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(selectedLabel()).assertExists()

        Espresso.pressBackUnconditionally()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(selectedLabel()).assertDoesNotExist()
        assertEquals("first Back must not close the sheet", 0, dismissed)

        Espresso.pressBackUnconditionally()
        composeTestRule.waitForIdle()
        composeTestRule.waitUntil(timeoutMillis = 5_000) { dismissed > 0 }
    }
}
