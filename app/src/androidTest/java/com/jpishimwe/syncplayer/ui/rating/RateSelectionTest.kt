package com.jpishimwe.syncplayer.ui.rating

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithContentDescription
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.SongBatchActions
import com.jpishimwe.syncplayer.ui.components.SongSelectionBar
import com.jpishimwe.syncplayer.ui.playlists.PlaylistDetailScreenContent
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** Rate in select mode, the bar that has to make room for it, and the star picker (#215). */
class RateSelectionTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val songs = listOf(song(1L), song(2L), song(3L))
    private val rated = mutableListOf<List<Long>>()
    private val shownDetails = mutableListOf<Long>()
    private val queued = mutableListOf<List<Song>>()

    private fun setPlaylist() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                PlaylistDetailScreenContent(
                    playlistId = 1L,
                    playlistName = "Road Trip",
                    playlistSongs = songs,
                    allSongs = emptyList(),
                    onSongClick = {},
                    onShuffleClick = {},
                    onPlayAllClick = {},
                    onRemoveSong = {},
                    onRemoveSongs = {},
                    onReorderSongs = {},
                    onAddSongs = {},
                    onNavigateBack = {},
                    batchActions = SongBatchActions(onRate = { rated += it }),
                    onShowDetails = { shownDetails += it },
                )
            }
        }
    }

    @Test
    fun playlist_ratesTheTickedSongs_andLeavesSelectMode() {
        setPlaylist()
        // On a small screen the second row starts out where select mode puts its bar.
        composeTestRule.onNode(hasScrollToIndexAction()).performTouchInput { swipeUp() }

        composeTestRule.onNodeWithText("Song 1").performTouchInput { longClick() }
        composeTestRule.onNodeWithText("Song 2").performClick()
        composeTestRule.onNodeWithText("Rate").assertIsDisplayed().performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(listOf(1L, 2L)), rated) }
        composeTestRule.onNodeWithText("Select all").assertDoesNotExist()
    }

    @Test
    fun playlist_rowMenu_opensDetailsForThatSong() {
        setPlaylist()

        composeTestRule.onAllNodesWithContentDescription("More options").onFirst().performClick()
        composeTestRule.onNodeWithText("Details").performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(1L), shownDetails) }
    }

    private fun setBar(
        width: Dp,
        fontScale: Float,
    ) {
        composeTestRule.setContent {
            val density = Density(LocalDensity.current.density, fontScale)
            CompositionLocalProvider(LocalDensity provides density) {
                SyncPlayerTheme(darkTheme = true) {
                    Box(Modifier.requiredWidth(width)) {
                        SongSelectionBar(
                            actions =
                                SongBatchActions(
                                    onAddToQueue = { queued += it },
                                    onRate = { rated += it },
                                    onRemove = {},
                                ),
                            selected = { songs },
                            onDone = {},
                        )
                    }
                }
            }
        }
    }

    @Test
    fun narrowBarWithLargeText_keepsRate_andOffersTheRestBehindMore() {
        setBar(width = 320.dp, fontScale = 2f)

        composeTestRule.onNodeWithText("Rate").assertIsDisplayed()
        composeTestRule.onNodeWithText("Add to queue").assertDoesNotExist()

        composeTestRule.onNodeWithText("More").performClick()
        composeTestRule.onNodeWithText("Add to queue").performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(songs), queued) }
    }

    @Test
    fun wideBar_showsAllSixVerbs_withoutMore() {
        setBar(width = 900.dp, fontScale = 1f)

        listOf("Play", "Play next", "Add to queue", "Add to playlist", "Rate", "Remove")
            .forEach { composeTestRule.onNodeWithText(it).assertExists() }
        composeTestRule.onNodeWithText("More").assertDoesNotExist()
    }

    @Test
    fun picker_namesTheCount_andOneTapRates() {
        val picked = mutableListOf<Rating>()
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                RateSongsContent(songCount = 3, onRate = { picked += it })
            }
        }

        composeTestRule.onNodeWithText("Rate 3 songs").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Rate 4 out of 5").performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(Rating.GREAT), picked) }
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
