package com.jpishimwe.syncplayer.ui.albumdetail

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.jpishimwe.syncplayer.model.Song
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class AlbumDetailScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * Bring [text] into the tracklist's viewport before asserting on it.
     *
     * The tracklist is a `LazyColumn` sitting under a tall album hero, so how much of an album is
     * on screen at once is a property of the *device*, not of the screen. On a tall phone a short
     * multi-disc album fits whole; on the CI emulator's shorter viewport the rows further down are
     * never composed, and a bare `onNodeWithText` then fails with "not displayed" or finds no node
     * at all -- which is how the two multi-disc cases below failed on every CI run from the day
     * they landed while passing by luck on a 3088px-tall handset.
     *
     * The list is reached by its scroll action rather than by a test tag, so this stays entirely
     * inside the test and no production tag exists purely to be scrolled.
     */
    private fun scrollTracklistTo(text: String) {
        composeTestRule.onNode(hasScrollToIndexAction()).performScrollToNode(hasText(text))
    }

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

    // #123. Unlike a restyle, this one IS visible to the suite: the disc break is a Text, so it
    // reaches the semantics tree where an icon never would. Both halves of the acceptance are
    // asserted here -- the header appears across a disc boundary, and a single-disc album grows
    // no header at all.
    @Test
    fun multiDiscAlbum_showsADiscHeaderPerDisc() {
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "Mr. Morale & The Big Steppers",
                songs =
                    listOf(
                        testSong(1, "We Cry Together", disc = 1, trackNumber = 8),
                        testSong(2, "Purple Hearts", disc = 1, trackNumber = 9),
                        testSong(3, "Count Me Out", disc = 2, trackNumber = 1),
                        testSong(4, "The Heart Part 5", disc = 3, trackNumber = 1),
                    ),
                currentSongId = null,
                onSongClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        // Scrolled to one at a time rather than asserted in place: the claim is that a header
        // exists per disc and is really drawn, not that three discs happen to share one screen.
        scrollTracklistTo("DISC 1")
        composeTestRule.onNodeWithText("DISC 1").assertIsDisplayed()
        scrollTracklistTo("DISC 2")
        composeTestRule.onNodeWithText("DISC 2").assertIsDisplayed()
        scrollTracklistTo("DISC 3")
        composeTestRule.onNodeWithText("DISC 3").assertIsDisplayed()
    }

    @Test
    fun singleDiscAlbum_showsNoDiscHeader() {
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "DAMN.",
                songs =
                    listOf(
                        testSong(1, "BLOOD.", disc = 1, trackNumber = 1),
                        testSong(2, "DNA.", disc = 1, trackNumber = 2),
                    ),
                currentSongId = null,
                onSongClick = { _, _ -> },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        composeTestRule.onNodeWithText("DISC 1").assertDoesNotExist()
    }

    // The run-headed branch hands out absolute indices into `songs`, so a tap after a disc
    // boundary has to play the song it is drawn beside. Getting this wrong plays the wrong track,
    // which is why it is asserted rather than left to the flat branch's own coverage.
    @Test
    fun clickingSongAfterADiscBoundary_passesCorrectIndex() {
        var clickedIndex = -1
        composeTestRule.setContent {
            AlbumDetailScreenContent(
                albumName = "Mr. Morale & The Big Steppers",
                songs =
                    listOf(
                        testSong(1, "We Cry Together", disc = 1, trackNumber = 8),
                        testSong(2, "Purple Hearts", disc = 1, trackNumber = 9),
                        testSong(3, "Count Me Out", disc = 2, trackNumber = 1),
                        testSong(4, "Crown", disc = 2, trackNumber = 2),
                    ),
                currentSongId = null,
                onSongClick = { _, index -> clickedIndex = index },
                onPlayNext = {},
                onAddToQueue = {},
                onNavigateToArtist = {},
                onNavigateBack = {},
            )
        }

        scrollTracklistTo("Crown")
        composeTestRule.onNodeWithText("Crown").performClick()
        assertEquals(3, clickedIndex)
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
