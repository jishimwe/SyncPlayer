package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AlbumDetailScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // Direction I+H sets the album name lowercase, at the pivot's own scale -- the same transform
    // CustomTabRow applies to its labels. That is a real text change, so it reaches semantics.
    @Test
    fun displaysAlbumNameLowercased() {
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "Abbey Road",
                songs = emptyList(),
                currentSongId = null,
                onSongClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("abbey road").assertIsDisplayed()
    }

    @Test
    fun displaysSongTitles() {
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "Thriller",
                songs =
                    listOf(
                        testSong(1, "Beat It"),
                        testSong(2, "Billie Jean"),
                    ),
                currentSongId = null,
                onSongClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("Beat It").assertIsDisplayed()
        composeTestRule.onNodeWithText("Billie Jean").assertIsDisplayed()
    }

    @Test
    fun clickingSong_passesCorrectIndex() {
        var clickedIndex: Int? = null
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "Abbey Road",
                songs =
                    listOf(
                        testSong(1, "Come Together"),
                        testSong(2, "Something"),
                    ),
                currentSongId = null,
                onSongClick = { _, index -> clickedIndex = index },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("Something").performClick()
        assertEquals(1, clickedIndex)
    }

    // #96: the scanner now stores a decoded trackNumber, so the row renders it directly with no
    // `% 1000` workaround -- a disc-2 opener shows "01", not "2001".
    @Test
    fun rendersDecodedTrackNumberForLaterDisc() {
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "The Wall",
                songs = listOf(testSong(1, "Hey You", disc = 2, trackNumber = 1)),
                currentSongId = null,
                onSongClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("01").assertIsDisplayed()
    }

    @Test
    fun clickingBack_invokesNavigateBack() {
        var navigatedBack = false
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "Abbey Road",
                songs = emptyList(),
                currentSongId = null,
                onSongClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = { navigatedBack = true },
            )
        }

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(navigatedBack)
    }

    private fun testSong(
        id: Long,
        title: String,
        disc: Int = 1,
        trackNumber: Int = id.toInt(),
    ) = Song(
        id = id,
        title = title,
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = 1,
        duration = 200_000,
        trackNumber = trackNumber,
        disc = disc,
        year = 2024,
        dateAdded = 1000L,
        contentUri = null,
        albumArtUri = null,
    )
}
