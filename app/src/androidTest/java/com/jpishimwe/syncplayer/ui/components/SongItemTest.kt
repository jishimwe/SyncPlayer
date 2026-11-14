package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

class SongItemTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val song =
        Song(
            id = 1L,
            title = "Bohemian Rhapsody",
            artist = "Queen",
            albumArtist = "Queen",
            album = "A Night at the Opera",
            albumId = 1L,
            duration = 355_000L,
            trackNumber = 11,
            year = 1975,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
            playCount = 142,
            rating = Rating.GREAT.value,
            lastPlayed = 0L,
            lastModified = 0L,
        )

    // song_separator is NBSP·NBSP (non-breaking, so aapt2 cannot trim it), never plain spaces:
    // build the expected subtitle from the resource itself.
    private val artistAndAlbum: String
        get() {
            val separator = composeTestRule.activity.getString(R.string.song_separator)
            return "Queen${separator}A Night at the Opera"
        }

    private fun setContent(
        song: Song = this.song,
        isPlaying: Boolean = false,
        showArtist: Boolean = true,
        showAlbum: Boolean = true,
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                SongItem(
                    song = song,
                    onClick = {},
                    isPlaying = isPlaying,
                    showArtist = showArtist,
                    showAlbum = showAlbum,
                )
            }
        }
    }

    // ── playing state ───────────────────────────────────────────────────────────

    @Test
    fun playing_appendsNowPlayingToSubtitle() {
        setContent(isPlaying = true)
        composeTestRule.onNodeWithText("now playing").assertIsDisplayed()
    }

    @Test
    fun playing_marksArtworkWithNowPlayingDescription() {
        setContent(isPlaying = true)
        composeTestRule.onNodeWithContentDescription("Now playing").assertIsDisplayed()
    }

    @Test
    fun notPlaying_hasNoNowPlayingText() {
        setContent(isPlaying = false)
        composeTestRule.onNodeWithText("now playing").assertDoesNotExist()
    }

    // ── subtitle: artist · album, no rating ─────────────────────────────────────

    @Test
    fun rendersArtistAndAlbum_whateverTheRating() {
        setContent()
        composeTestRule.onNodeWithText(artistAndAlbum).assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Rating: 4 out of 5").assertDoesNotExist()
    }

    @Test
    fun withAlbumSuppressed_rendersArtistAlone() {
        setContent(showAlbum = false)
        composeTestRule.onNodeWithText("Queen").assertIsDisplayed()
        composeTestRule.onNodeWithText(artistAndAlbum).assertDoesNotExist()
    }

    @Test
    fun withArtistSuppressed_rendersAlbumAlone() {
        setContent(showArtist = false)
        composeTestRule.onNodeWithText("A Night at the Opera").assertIsDisplayed()
    }

    @Test
    fun unknownArtist_rendersThePlaceholderNotMediaStoresText() {
        setContent(song = song.copy(artist = "<unknown>"))
        composeTestRule.onNodeWithText("Unknown artist", substring = true).assertIsDisplayed()
        composeTestRule.onNodeWithText("<unknown>", substring = true).assertDoesNotExist()
    }

    // ── the figure ──────────────────────────────────────────────────────────────

    @Test
    fun defaultFigure_isTheDurationAndNeverThePlayCount() {
        setContent()
        composeTestRule.onNodeWithText("5:55").assertIsDisplayed()
        composeTestRule.onNodeWithText("142").assertDoesNotExist()
    }

    @Test
    fun playsFigure_rendersTheCount() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                SongItem(song = song, onClick = {}, figure = RowFigure.Plays(song.playCount))
            }
        }
        composeTestRule.onNodeWithText("142×").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Played 142 times").assertIsDisplayed()
    }

    // The figure sits in a fixed column, so two rows put it at the same offset within each row.
    @Test
    fun figure_holdsSameBaseline_acrossRows() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                Column {
                    SongItem(song = song.copy(playCount = 142), onClick = {})
                    SongItem(song = song.copy(playCount = 0), onClick = {})
                }
            }
        }

        val durations = composeTestRule.onAllNodesWithText("5:55")
        val firstTop = durations[0].getUnclippedBoundsInRoot().top
        val secondTop = durations[1].getUnclippedBoundsInRoot().top

        // R1: 60dp rows; the second row's figure sits one full row below the first.
        assertEquals(60f, (secondTop - firstTop).value, 0.5f)
    }

    // ── subtitle truncation (13d) ───────────────────────────────────────────────
    //
    // The reason the subtitle is a Row rather than one formatted string: a single Text
    // ellipsises from the right, which would cut the state segments off exactly the row
    // where they matter. A long artist must truncate while "now playing" survives intact.

    @Test
    fun longArtist_keepsNowPlayingIntact() {
        setContent(
            song = song.copy(artist = "Nick Cave and the Bad Seeds"),
            isPlaying = true,
        )
        composeTestRule.onNodeWithText("now playing").assertIsDisplayed()
    }
}
