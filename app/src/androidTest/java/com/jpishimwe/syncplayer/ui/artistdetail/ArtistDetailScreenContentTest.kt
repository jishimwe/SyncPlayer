package com.jpishimwe.syncplayer.ui.artistdetail

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class ArtistDetailScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // Direction I+H sets the artist name lowercase, at the pivot's own scale -- the same
    // transform CustomTabRow applies to its labels and AlbumSeamHeader applies to the album name.
    // That is a real text change, so it reaches semantics.
    @Test
    fun displaysArtistNameLowercased() {
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs = emptyList(),
                albums = emptyList(),
                currentSongId = null,
                currentAlbumKey = null,
                onSongClick = { _, _ -> },
                onAlbumClick = {},
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("queen").assertIsDisplayed()
    }

    // Albums lead by default now (the direction's own argument: this screen is about a body of
    // work). Songs is reached via initialFacet here rather than a click-through, matching how the
    // facet switch is meant to be driven by state, not simulated the way a click would.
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
                currentAlbumKey = null,
                onSongClick = { _, _ -> },
                onAlbumClick = {},
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
                initialFacet = ArtistSubTab.Songs,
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
                currentAlbumKey = null,
                onSongClick = { _, index -> clickedIndex = index },
                onAlbumClick = {},
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
                initialFacet = ArtistSubTab.Songs,
            )
        }

        composeTestRule.onNodeWithText("Radio Ga Ga").performClick()
        assertEquals(1, clickedIndex)
    }

    // Albums facet, the new default: clicking an album row must still report the right album.
    @Test
    fun clickingAlbum_passesItsAlbumKey() {
        var clicked: AlbumKey? = null
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs = emptyList(),
                albums =
                    listOf(
                        testAlbum(10, "A Night at the Opera"),
                        testAlbum(11, "News of the World"),
                    ),
                currentSongId = null,
                currentAlbumKey = null,
                onSongClick = { _, _ -> },
                onAlbumClick = { clicked = it },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("News of the World").performClick()
        assertEquals(AlbumKey("News of the World", "Queen"), clicked)
    }

    // The songs facet's "Go to album" overflow action shares the same onAlbumClick callback as an
    // album row (ArtistDetailScreen wires both to onNavigateToAlbumDetail). DEF-1 left that call
    // dead because NavGraph never passed the lambda; this asserts the Content-level wiring so a
    // future no-op default can't hide again.
    @Test
    fun goToAlbumMenuAction_passesTheSongsAlbumKey() {
        var clicked: AlbumKey? = null
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs = listOf(testSong(1, "Bohemian Rhapsody")),
                albums = emptyList(),
                currentSongId = null,
                currentAlbumKey = null,
                onSongClick = { _, _ -> },
                onAlbumClick = { clicked = it },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
                initialFacet = ArtistSubTab.Songs,
            )
        }

        composeTestRule.onNodeWithContentDescription("More options").performClick()
        composeTestRule.onNodeWithText("Go to album").performClick()
        assertEquals(AlbumKey("Greatest Hits", "Queen"), clicked)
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
                currentAlbumKey = null,
                onSongClick = { _, _ -> },
                onAlbumClick = {},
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

    private fun testAlbum(
        id: Long,
        name: String,
    ) = Album(
        id = id,
        name = name,
        artist = "Queen",
        songCount = 1,
        albumArtUri = null,
    )

    @Test
    fun menu_offersMergingWithAnotherArtist() {
        var merges = 0
        composeTestRule.setContent {
            ArtistDetailScreenContent(
                artist = null,
                artistName = "Queen",
                songs = emptyList(),
                albums = emptyList(),
                currentSongId = null,
                currentAlbumKey = null,
                onSongClick = { _, _ -> },
                onAlbumClick = {},
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateBack = {},
                onMergeArtist = { merges++ },
            )
        }

        composeTestRule.onNodeWithContentDescription("Options for Queen").performClick()
        composeTestRule.onNodeWithText("Merge with another artist").performClick()

        composeTestRule.runOnIdle { assertEquals(1, merges) }
        composeTestRule.onNodeWithText("Merge with another artist").assertDoesNotExist()
    }
}
