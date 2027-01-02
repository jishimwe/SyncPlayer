package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.MergedArtist
import com.jpishimwe.syncplayer.model.MergedName
import com.jpishimwe.syncplayer.ui.components.MiniPlayerHeight
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** Settings > Merged artists (#154), with merges and without. */
class MergedArtistsScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private val undone = mutableListOf<MergedName>()
    private var backs = 0

    private fun show(artists: List<MergedArtist>) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                MergedArtistsScreenContent(
                    uiState = MergedArtistsUiState.Loaded(artists),
                    onUndo = { undone += it },
                    onNavigateBack = { backs++ },
                    isPlayerVisible = true,
                )
            }
        }
    }

    @Test
    fun merges_areListedUnderTheirArtist_andEachCanBeUndone() {
        val feat = MergedName("Jay-Z feat. Nas", 0, 3)
        show(
            listOf(
                MergedArtist(
                    "(G)I-DLE",
                    null,
                    listOf(MergedName("Korean", 1, 6)),
                ),
                MergedArtist("Jay-Z", null, listOf(MergedName("JZ", 2, 9), feat)),
            ),
        )
        composeTestRule.onNodeWithText("(G)I-DLE").assertIsDisplayed()
        // No-break spaces around the dot, so never typed into a test.
        val separator = composeTestRule.activity.getString(R.string.song_separator)
        val list = composeTestRule.onNode(hasScrollToNodeAction())
        list.performScrollToNode(hasText("1 album${separator}6 songs"))
        composeTestRule.onNodeWithText("1 album${separator}6 songs").assertIsDisplayed()

        list.performScrollToNode(hasText("3 songs"))
        composeTestRule.onNodeWithText("3 songs").assertIsDisplayed()
        list.performScrollToNode(hasContentDescription("Undo the merge of Jay-Z feat. Nas"))
        composeTestRule
            .onNodeWithContentDescription("Undo the merge of Jay-Z feat. Nas")
            .assertIsDisplayed()
            .performClick()

        composeTestRule.runOnIdle { assertEquals(listOf(feat), undone) }
    }

    /** The mini player floats over the page, so the end of the list has to stop above it. */
    @Test
    fun theLastUndo_scrollsClearOfTheMiniPlayer() {
        show((1..15).map { MergedArtist("Artist $it", null, listOf(MergedName("Name $it", 1, 1))) })

        // A help line, then an artist and a name for each merge.
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToIndex(30)

        val undo = composeTestRule.onNodeWithContentDescription("Undo the merge of Name 15")
        val screen = composeTestRule.onRoot().getUnclippedBoundsInRoot()
        undo.assertIsDisplayed()
        assertTrue(undo.getUnclippedBoundsInRoot().bottom <= screen.bottom - MiniPlayerHeight)
        undo.performClick()
        composeTestRule.runOnIdle { assertEquals(listOf("Name 15"), undone.map { it.name }) }
    }

    @Test
    fun noMerges_saysHowToMakeOne() {
        show(emptyList())

        composeTestRule.onNodeWithText("No merged artists").performScrollTo().assertIsDisplayed()
        composeTestRule
            .onNodeWithText(
                "To merge two names, open an artist and choose Merge with another artist.",
            ).performScrollTo()
            .assertIsDisplayed()
    }

    @Test
    fun back_leavesThePage() {
        show(emptyList())

        composeTestRule.onNodeWithContentDescription("Back").performClick()

        composeTestRule.runOnIdle { assertEquals(1, backs) }
    }
}
