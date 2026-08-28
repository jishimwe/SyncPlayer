package com.jpishimwe.syncplayer.ui.playlists

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import com.jpishimwe.syncplayer.model.Song
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/**
 * There is no other test of playlist detail -- neither unit nor instrumented -- so every case here
 * is pure addition; no floor is at risk from a changed assertion. Songs carry no album art, so the
 * ground stays the name-as-ground field and the collage never composes: nothing here can see the
 * mosaic, which is deliberate (its ground is cleared from the semantics tree and its motion is
 * invisible by construction). The pure collage layer is what gets tested exhaustively, in
 * PlaylistCollageTest.
 */
class PlaylistDetailScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // The seam header sets the playlist name lowercase at the pivot's own scale -- a real text
    // change, so it reaches semantics. The name-ground watermark carries the same string but is
    // cleared from the tree, so there is exactly one match.
    @Test
    fun displaysPlaylistNameLowercased() {
        composeTestRule.setContent {
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs = emptyList(),
                allSongs = emptyList(),
                onSongClick = {},
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("road trip").assertIsDisplayed()
    }

    @Test
    fun emptyPlaylist_showsMessageAndAddAction() {
        composeTestRule.setContent {
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs = emptyList(),
                allSongs = emptyList(),
                onSongClick = {},
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("Nothing here yet").assertIsDisplayed()
        composeTestRule
            .onNodeWithContentDescription("Add songs to this playlist")
            .assertIsDisplayed()
    }

    @Test
    fun displaysSongTitles() {
        composeTestRule.setContent {
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs =
                    listOf(
                        testSong(1, "Bohemian Rhapsody"),
                        testSong(2, "We Will Rock You"),
                    ),
                allSongs = emptyList(),
                onSongClick = {},
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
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
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs =
                    listOf(
                        testSong(1, "Bohemian Rhapsody"),
                        testSong(2, "Radio Ga Ga"),
                    ),
                allSongs = emptyList(),
                onSongClick = { index -> clickedIndex = index },
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("Radio Ga Ga").performClick()
        assertEquals(1, clickedIndex)
    }

    // The row stays the Reorderable SongItem, drag handle and all -- the seam rebuild is around
    // the list, not through it.
    @Test
    fun songRow_keepsItsReorderHandle() {
        composeTestRule.setContent {
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs = listOf(testSong(1, "Bohemian Rhapsody")),
                allSongs = emptyList(),
                onSongClick = {},
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
                onNavigateBack = {},
            )
        }

        composeTestRule
            .onNodeWithContentDescription("Reorder Bohemian Rhapsody")
            .assertIsDisplayed()
    }

    @Test
    fun clickingAddSongs_opensThePicker() {
        composeTestRule.setContent {
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs = emptyList(),
                allSongs = listOf(testSong(1, "Bohemian Rhapsody")),
                onSongClick = {},
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
                onNavigateBack = {},
            )
        }

        composeTestRule
            .onNodeWithContentDescription("Add songs to Road Trip")
            .performClick()
        composeTestRule.waitForIdle()
        // The picker is a ModalBottomSheet in its own window; assert its Confirm control exists
        // rather than its on-screen bounds, which depend on the sheet's entry animation.
        composeTestRule.onNodeWithText("Confirm").assertExists()
    }

    @Test
    fun clickingBack_invokesNavigateBack() {
        var navigatedBack = false
        composeTestRule.setContent {
            PlaylistDetailScreenContent(
                playlistId = 1L,
                playlistName = "Road Trip",
                playlistSongs = emptyList(),
                allSongs = emptyList(),
                onSongClick = {},
                onShuffleClick = {},
                onPlayAllClick = {},
                onRemoveSong = {},
                onRemoveSongs = {},
                onReorderSongs = {},
                onAddSongs = {},
                onNavigateBack = { navigatedBack = true },
            )
        }

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assert(navigatedBack)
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
