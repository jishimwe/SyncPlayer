package com.jpishimwe.syncplayer.ui.songdetails

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The details panel (#215): what it shows, what it leaves out, and which song a star rates. */
class SongDetailsSheetTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private var state by mutableStateOf<SongDetailsUiState>(SongDetailsUiState.Hidden)
    private val events = mutableListOf<SongDetailsEvent>()

    private val song =
        Song(
            id = 7L,
            title = "Lyla",
            artist = "Oasis",
            albumArtist = "Oasis",
            album = "Hits",
            albumId = 1L,
            duration = 185_000L,
            trackNumber = 3,
            year = 2005,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
            displayName = "03 Lyla.mp3",
            playCount = 12,
            rating = 2,
            lastPlayed = 1_766_000_000_000L,
        )

    private fun show(
        shown: SongDetailsUiState,
        fontScale: Float = 1f,
    ) {
        state = shown
        composeTestRule.setContent {
            WithFontScale(fontScale) {
                SongDetailsSheetContent(uiState = state, onEvent = { events += it })
            }
        }
    }

    @Composable
    private fun WithFontScale(
        fontScale: Float,
        content: @Composable () -> Unit,
    ) {
        val density = Density(LocalDensity.current.density, fontScale)
        CompositionLocalProvider(LocalDensity provides density) {
            SyncPlayerTheme(darkTheme = true, content = content)
        }
    }

    private fun assertReachable(text: String) {
        composeTestRule.onNodeWithText(text).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun hidden_drawsNothing() {
        show(SongDetailsUiState.Hidden)

        composeTestRule.onNodeWithText("PLAY COUNT").assertDoesNotExist()
    }

    @Test
    fun showsTheRatingAndEveryDetail() {
        show(SongDetailsUiState.Loaded(song))

        listOf("Lyla", "FAIR", "Hits", "Oasis", "2005", "3", "3:05", "12", "03 Lyla.mp3")
            .forEach(::assertReachable)
        assertReachable("LAST PLAYED")
    }

    @Test
    fun atDoubleFontScale_theLastDetailAndTheStarsAreReachable() {
        show(SongDetailsUiState.Loaded(song), fontScale = 2f)

        assertReachable("03 Lyla.mp3")
        composeTestRule
            .onNodeWithContentDescription("Rate 5 out of 5")
            .performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun missingValues_areWordedOrLeftOut_neverZero() {
        show(
            SongDetailsUiState.Loaded(
                song.copy(
                    artist = "<unknown>",
                    album = "",
                    duration = 0L,
                    trackNumber = 0,
                    year = 0,
                    displayName = "",
                    playCount = 0,
                    lastPlayed = 0L,
                ),
            ),
        )

        assertReachable("Unknown artist")
        assertReachable("Never played")
        listOf("<unknown>", "0", "0:00", "ALBUM", "YEAR", "TRACK NUMBER", "LENGTH", "FILE NAME")
            .forEach { composeTestRule.onNodeWithText(it).assertDoesNotExist() }
        composeTestRule.onNodeWithText("LAST PLAYED").assertDoesNotExist()
    }

    @Test
    fun aStar_ratesTheSongShown_andTheSetStarClearsIt() {
        show(SongDetailsUiState.Loaded(song))

        composeTestRule
            .onNodeWithContentDescription("Rate 4 out of 5")
            .performScrollTo()
            .performClick()
        composeTestRule
            .onNodeWithContentDescription("Rate 2 out of 5")
            .performScrollTo()
            .performClick()

        assertEquals(
            listOf(
                SongDetailsEvent.SetRating(7L, Rating.GREAT),
                SongDetailsEvent.SetRating(7L, Rating.NONE),
            ),
            events,
        )
    }

    @Test
    fun theOpenPanel_followsTheRatingAsItChanges() {
        show(SongDetailsUiState.Loaded(song))
        assertReachable("FAIR")

        composeTestRule.runOnIdle {
            state = SongDetailsUiState.Loaded(song.copy(rating = Rating.GREAT.value))
        }

        assertReachable("GREAT · IN FAVES")
    }

    @Test
    fun aSongThatIsGone_saysSo() {
        show(SongDetailsUiState.Missing)

        assertReachable("This song is no longer in your library.")
    }
}
