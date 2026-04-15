package com.jpishimwe.syncplayer.ui.artistdetail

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

class ArtistDetailScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    @Test
    fun displaysArtistNameInToolbar() {
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs = emptyList(),
                albums = emptyList(),
                currentSongId = null,
                currentAlbumId = null,
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("Queen").assertIsDisplayed()
    }

    @Test
    fun displaysSongTitles() {
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs =
                    listOf(
                        testSong(1, "Bohemian Rhapsody"),
                        testSong(2, "We Will Rock You"),
                    ),
                albums = emptyList(),
                currentSongId = null,
                currentAlbumId = null,
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("Bohemian Rhapsody").assertIsDisplayed()
        composeTestRule.onNodeWithText("We Will Rock You").assertIsDisplayed()
    }

    @Test
    fun clickingSong_passesCorrectIndex() {
        var clickedIndex: Int? = null
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs =
                    listOf(
                        testSong(1, "Bohemian Rhapsody"),
                        testSong(2, "Radio Ga Ga"),
                    ),
                albums = emptyList(),
                currentSongId = null,
                currentAlbumId = null,
                onSongClick = { _, index -> clickedIndex = index },
                onAlbumClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("Radio Ga Ga").performClick()
        assertEquals(1, clickedIndex)
    }

    @Test
    fun clickingBack_invokesNavigateBack() {
        var navigatedBack = false
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs = emptyList(),
                albums = emptyList(),
                currentSongId = null,
                currentAlbumId = null,
                onSongClick = { _, _ -> },
                onAlbumClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = { navigatedBack = true },
            )
        }

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(navigatedBack)
    }

    private fun testSong(
        id: Long,
        title: String,
    ) = Song(
        id = id,
        title = title,
        artist = "Queen",
        albumArtist = "Queen",
        album = "Greatest Hits",
        albumId = 1,
        duration = 200_000,
        trackNumber = id.toInt(),
        year = 2024,
        dateAdded = 1000L,
        contentUri = null,
        albumArtUri = null,
    )
}
