package com.jpishimwe.syncplayer.ui.playlists

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import com.jpishimwe.syncplayer.model.Song
import org.junit.Rule
import org.junit.Test

class SongPickerSheetTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // Enough songs to overflow any screen: a half-expanded sheet then puts Confirm below the
    // window edge (#171).
    @Test
    fun confirmIsDisplayedWhenSheetOpens() {
        composeTestRule.setContent {
            SongPickerSheet(
                allSongs = List(50) { testSong(it.toLong()) },
                selectedSongs = emptyList(),
                onDismiss = {},
                onAddSongs = {},
                onRemoveSongs = {},
            )
        }

        composeTestRule.onNodeWithText("Confirm").assertIsDisplayed()
    }

    private fun testSong(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 180_000L,
            trackNumber = 1,
            year = 2000,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )
}
