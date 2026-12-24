package com.jpishimwe.syncplayer.ui.playlists

import androidx.activity.ComponentActivity
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.setValue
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
 * is pure addition; no floor is at risk from a changed assertion. Nothing here can see the mosaic,
 * which is deliberate (its ground is cleared from the semantics tree and its motion is invisible by
 * construction). Most songs carry no album art, so the ground is the name-as-ground field; the
 * cover-count tests only prove that the screen survives the count changing under it. The pure
 * collage layer is what gets tested exhaustively, in PlaylistCollageTest.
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

    // The cover count can change while the screen is open; every layout must hand over to every
    // other, the shared element included.
    @Test
    fun coverCountChanging_keepsTheScreenAlive() {
        var coverCount by mutableIntStateOf(4)
        setContentWithCovers { coverCount }

        listOf(3, 1, 0, 1, 2, 3, 4, 1, 4, 0).forEach { count ->
            composeTestRule.runOnIdle { coverCount = count }
            composeTestRule.onNodeWithText("Song 1").assertIsDisplayed()
        }
    }

    // Five covers leave one spare, so a flip is running shortly after the 4s hold. Shrinking the
    // cells under it must not write to a missing cell.
    @Test
    fun shrinkingToThreeCoversDuringAFlip_keepsTheScreenAlive() = shrinkDuringAFlip(to = 3)

    @Test
    fun shrinkingToOneCoverDuringAFlip_keepsTheScreenAlive() = shrinkDuringAFlip(to = 1)

    private fun shrinkDuringAFlip(to: Int) {
        var coverCount by mutableIntStateOf(5)
        composeTestRule.mainClock.autoAdvance = false
        setContentWithCovers { coverCount }

        composeTestRule.mainClock.advanceTimeBy(4_300)
        composeTestRule.runOnUiThread { coverCount = to }
        composeTestRule.mainClock.advanceTimeBy(6_000)
        composeTestRule.onNodeWithText("Song 1").assertIsDisplayed()
    }

    /** Five songs, the first [coverCount] of which have a cover of their own (none of them loads). */
    @OptIn(ExperimentalSharedTransitionApi::class)
    private fun setContentWithCovers(coverCount: () -> Int) {
        composeTestRule.setContent {
            val covers = coverCount()
            SharedTransitionLayout {
                AnimatedVisibility(visible = true) {
                    PlaylistDetailScreenContent(
                        playlistId = 1L,
                        playlistName = "Road Trip",
                        playlistSongs =
                            (1..5).map { i ->
                                testSong(
                                    id = i.toLong(),
                                    title = "Song $i",
                                    albumArtUri = if (i <= covers) "content://missing/$i" else null,
                                )
                            },
                        allSongs = emptyList(),
                        onSongClick = {},
                        onShuffleClick = {},
                        onPlayAllClick = {},
                        onRemoveSong = {},
                        onRemoveSongs = {},
                        onReorderSongs = {},
                        onAddSongs = {},
                        onNavigateBack = {},
                        sharedTransitionScope = this@SharedTransitionLayout,
                        animatedVisibilityScope = this@AnimatedVisibility,
                    )
                }
            }
        }
    }

    private fun testSong(
        id: Long,
        title: String,
        albumArtUri: String? = null,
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
        albumArtUri = albumArtUri,
    )
}
