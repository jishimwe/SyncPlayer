package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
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

    private fun setContent(
        song: Song = this.song,
        isPlaying: Boolean = false,
        showAlbumFallback: Boolean = true,
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                SongItem(
                    song = song,
                    onClick = {},
                    isPlaying = isPlaying,
                    showAlbumFallback = showAlbumFallback,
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

    // ── rating ──────────────────────────────────────────────────────────────────

    @Test
    fun rated_rendersRatingWithContentDescription() {
        setContent()
        composeTestRule.onNodeWithText("4").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Rating: 4 out of 5").assertIsDisplayed()
    }

    @Test
    fun unrated_rendersNoRatingSegment() {
        setContent(song = song.copy(rating = 0))
        composeTestRule.onNodeWithContentDescription("Rating: 0 out of 5").assertDoesNotExist()
    }

    // ── subtitle album/rating (33) ──────────────────────────────────────────────

    @Test
    fun unrated_rendersAlbumInSubtitle() {
        setContent(song = song.copy(rating = 0))
        composeTestRule.onNodeWithText("Queen · A Night at the Opera").assertIsDisplayed()
    }

    @Test
    fun rated_rendersRatingAndNotAlbum() {
        setContent()
        composeTestRule.onNodeWithText("Queen · A Night at the Opera").assertDoesNotExist()
    }

    // ---- album fallback suppression (40) -----------------------------------
    //
    // Album detail already names the album in its header, so every row repeating it is
    // noise rather than the signal 33 intended. showAlbumFallback = false falls back to
    // the artist alone -- exactly what an unrated row rendered before Wave 6.

    @Test
    fun unrated_withAlbumFallbackSuppressed_rendersArtistAlone() {
        setContent(song = song.copy(rating = 0), showAlbumFallback = false)
        composeTestRule.onNodeWithText("Queen").assertIsDisplayed()
        composeTestRule.onNodeWithText("Queen · A Night at the Opera").assertDoesNotExist()
    }

    // ── numeral column (13e) ────────────────────────────────────────────────────

    @Test
    fun played_rendersPlayCount() {
        setContent()
        composeTestRule.onNodeWithText("142").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Played 142 times").assertIsDisplayed()
    }

    @Test
    fun neverPlayed_rendersBlankInsteadOfZero() {
        setContent(song = song.copy(playCount = 0))
        composeTestRule.onNodeWithText("0").assertDoesNotExist()
        composeTestRule.onNodeWithContentDescription("Played 0 times").assertDoesNotExist()
    }

    @Test
    fun rendersDuration() {
        setContent()
        composeTestRule.onNodeWithText("5:55").assertIsDisplayed()
    }

    // DEBT-4: the numeral column reserves both lines whether or not a play count exists, so
    // the duration keeps its baseline. Two stacked rows — one played, one never — must put
    // their durations exactly one row-height apart, i.e. at the same offset within each row.
    @Test
    fun duration_holdsSameBaseline_withOrWithoutPlayCount() {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                Column {
                    SongItem(song = song.copy(playCount = 142), onClick = {})
                    SongItem(song = song.copy(playCount = 0), onClick = {})
                }
            }
        }

        val durations = composeTestRule.onAllNodesWithText("5:55")
        val playedTop = durations[0].getUnclippedBoundsInRoot().top
        val neverPlayedTop = durations[1].getUnclippedBoundsInRoot().top

        // SongItemHeight is 64.dp; the second row's duration sits one full row below the first.
        assertEquals(64f, (neverPlayedTop - playedTop).value, 0.5f)
    }

    // ── subtitle truncation (13d) ───────────────────────────────────────────────
    //
    // The reason the subtitle is a Row rather than one formatted string: a single Text
    // ellipsises from the right, which would cut the state segments off exactly the row
    // where they matter. A long artist must truncate while the rating and "now playing"
    // survive intact.

    @Test
    fun longArtist_keepsRatingAndNowPlayingIntact() {
        setContent(
            song = song.copy(artist = "Nick Cave and the Bad Seeds"),
            isPlaying = true,
        )
        composeTestRule.onNodeWithText("now playing").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Rating: 4 out of 5").assertIsDisplayed()
    }
}
