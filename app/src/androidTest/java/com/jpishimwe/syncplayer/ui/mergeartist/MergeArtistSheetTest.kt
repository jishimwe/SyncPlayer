package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.activity.ComponentActivity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test

/** The two steps of "Merge with another artist", and its message (#154). */
class MergeArtistSheetTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val events = mutableListOf<MergeArtistEvent>()
    private var uiState by mutableStateOf<MergeArtistUiState>(MergeArtistUiState.Closed)
    private val artists = (1..30).map { Artist("Artist $it", it, 1, artUri = null) }
    private val choosing =
        MergeArtistUiState.Choosing(
            names = listOf(Artist("Latin", 26, 10, null), Artist("Korean", 6, 1, null)),
            kept = "Latin",
            albumCount = 11,
            songCount = 32,
        )

    /** No-break spaces around the dot, so never typed into a test. */
    private val separator get() = composeTestRule.activity.getString(R.string.song_separator)

    private fun show(
        state: MergeArtistUiState,
        query: String = "",
    ) {
        uiState = state
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                MergeArtistSheetContent(
                    uiState = uiState,
                    query = query,
                    onEvent = { events += it },
                )
            }
        }
    }

    @Test
    fun closed_drawsNothing() {
        show(MergeArtistUiState.Closed)

        composeTestRule.onNodeWithContentDescription("Cancel").assertDoesNotExist()
    }

    @Test
    fun picker_reachesAndPicksAnArtistFarDown() {
        show(MergeArtistUiState.Picking("Korean", artists, isSearching = false))
        composeTestRule.onNodeWithText("Merge Korean with").assertIsDisplayed()

        val list = composeTestRule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("Artist 30"))
        composeTestRule
            .onNodeWithText("Artist 30")
            .assertIsDisplayed()
            .assert(hasText("1 album${separator}30 songs"))
            .performClick()

        composeTestRule.runOnIdle {
            assertEquals(listOf(MergeArtistEvent.Pick("Artist 30")), events)
        }
    }

    @Test
    fun picker_sendsWhatIsTyped() {
        show(MergeArtistUiState.Picking("Korean", artists, isSearching = false))

        composeTestRule
            .onNode(hasSetTextAction())
            .assert(hasText("Search artists"))
            .performTextInput("lat")

        composeTestRule.runOnIdle {
            assertEquals(listOf(MergeArtistEvent.Search("lat")), events)
        }
    }

    /** A content description would be read instead of the text. */
    @Test
    fun searchField_readsOutWhatWasTyped() {
        show(MergeArtistUiState.Picking("Korean", artists, isSearching = true), query = "lat")

        composeTestRule
            .onNode(hasSetTextAction())
            .assertTextEquals("lat")
            .assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
    }

    @Test
    fun picker_saysWhenNothingMatches() {
        show(MergeArtistUiState.Picking("Korean", emptyList(), isSearching = true))

        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("No artists match that search"))
        composeTestRule.onNodeWithText("No artists match that search").assertIsDisplayed()
    }

    @Test
    fun cancel_isABigEnoughTarget_andCancels() {
        show(MergeArtistUiState.Picking("Korean", artists, isSearching = false))

        composeTestRule
            .onNode(hasContentDescription("Cancel"))
            .assertHeightIsAtLeast(48.dp)
            .performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(MergeArtistEvent.Cancel), events) }
    }

    @Test
    fun secondStep_marksTheKeptName_andOffersTheOther() {
        show(choosing)

        composeTestRule.onNodeWithText("Latin").performScrollTo().assertIsSelected()
        composeTestRule
            .onNodeWithText("TOGETHER: 11 ALBUMS${separator}32 SONGS")
            .performScrollTo()
            .assertIsDisplayed()
        composeTestRule
            .onNodeWithText("Korean")
            .performScrollTo()
            .assertIsDisplayed()
            .assertIsNotSelected()
            .performClick()

        composeTestRule.runOnIdle {
            assertEquals(listOf(MergeArtistEvent.Keep("Korean")), events)
        }
    }

    @Test
    fun secondStep_followsTheFirstInTheSameSheet_andNamesWhatItWillDo() {
        show(MergeArtistUiState.Picking("Korean", artists, isSearching = false))
        composeTestRule.runOnIdle { uiState = choosing.copy(kept = "Korean") }

        composeTestRule.onNodeWithText("Merge Korean with").assertDoesNotExist()
        composeTestRule
            .onNodeWithText("Merge as Korean")
            .performScrollTo()
            .assertIsDisplayed()
            .performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(MergeArtistEvent.Merge), events) }
    }

    @Test
    fun message_namesTheKeptArtist_andUndoes() {
        var undone = 0
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                MergedSnackbarContent(
                    signal = MergedSignal(id = 1, variant = "Korean", kept = "Latin"),
                    onUndo = { undone++ },
                    onMessageGone = {},
                )
            }
        }

        composeTestRule.onNodeWithText("Merged into Latin").assertIsDisplayed()
        composeTestRule.onNodeWithContentDescription("Undo").performClick()

        composeTestRule.waitUntil { undone == 1 }
    }
}
