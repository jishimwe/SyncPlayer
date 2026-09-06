package com.jpishimwe.syncplayer.ui.components

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import com.jpishimwe.syncplayer.ui.shared.SortOrder
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.util.Locale

class LibraryStripTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun sortLabel(order: SortOrder) = composeTestRule.activity.getString(order.labelRes)

    private fun setContent(
        query: String = "",
        filteredCount: Int = 0,
        totalCount: Int = 100,
        selectedSort: SortOrder = SortOrder.BY_TITLE,
        onQueryChange: (String) -> Unit = {},
        onSortClick: (SortOrder) -> Unit = {},
        onShuffle: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SyncPlayerTheme(darkTheme = true) {
                LibraryStrip(
                    query = query,
                    onQueryChange = onQueryChange,
                    filteredCount = filteredCount,
                    totalCount = totalCount,
                    selectedSort = selectedSort,
                    onSortClick = onSortClick,
                    onShuffle = onShuffle,
                )
            }
        }
    }

    // ── filter field ─────────────────────────────────────────────────────────────

    @Test
    fun typingInFilterField_emitsQueryChange() {
        var lastQuery: String? = null
        setContent(onQueryChange = { lastQuery = it })

        composeTestRule.onNodeWithTag(LIBRARY_STRIP_FILTER_FIELD_TEST_TAG).performTextInput("beat")

        assertEquals("beat", lastQuery)
    }

    // ── n of N count (14e) ──────────────────────────────────────────────────────

    @Test
    fun emptyQuery_hidesCount() {
        setContent(query = "", filteredCount = 12, totalCount = 100)
        composeTestRule.onNodeWithText("12 of 100").assertDoesNotExist()
    }

    @Test
    fun nonEmptyQuery_showsCount() {
        setContent(query = "beat", filteredCount = 12, totalCount = 100)
        composeTestRule.onNodeWithText("12 of 100").assertIsDisplayed()
    }

    // ── clear (×) control (IX-02, #52) ──────────────────────────────────────────

    @Test
    fun emptyQuery_hidesClearControl() {
        setContent(query = "")
        composeTestRule.onNodeWithContentDescription("Clear").assertDoesNotExist()
    }

    @Test
    fun nonEmptyQuery_showsClearControl() {
        setContent(query = "beat")
        composeTestRule.onNodeWithContentDescription("Clear").assertIsDisplayed()
    }

    @Test
    fun tappingClearControl_emitsEmptyQuery() {
        var lastQuery: String? = null
        setContent(query = "beat", onQueryChange = { lastQuery = it })

        composeTestRule.onNodeWithContentDescription("Clear").performClick()

        assertEquals("", lastQuery)
    }

    @Test
    fun clearControl_touchTargetIsAtLeast48dp() {
        setContent(query = "beat")

        val bounds =
            composeTestRule
                .onNodeWithContentDescription("Clear")
                .getUnclippedBoundsInRoot()

        assertTrue("width was ${bounds.width}", bounds.width >= 48.dp)
        assertTrue("height was ${bounds.height}", bounds.height >= 48.dp)
    }

    // ── sort label (14g) ────────────────────────────────────────────────────────

    @Test
    fun sortLabel_reflectsSelectedSortOrder() {
        setContent(selectedSort = SortOrder.BY_PLAY_COUNT)
        composeTestRule
            .onNodeWithText(sortLabel(SortOrder.BY_PLAY_COUNT).uppercase(Locale.ROOT))
            .assertIsDisplayed()
    }

    @Test
    fun tappingSortOption_invokesOnSortClick() {
        var selected: SortOrder? = null
        setContent(selectedSort = SortOrder.BY_TITLE, onSortClick = { selected = it })

        composeTestRule
            .onNodeWithText(
                sortLabel(SortOrder.BY_TITLE).uppercase(Locale.ROOT),
            ).performClick()
        composeTestRule.waitForIdle()
        composeTestRule.onNodeWithText(sortLabel(SortOrder.BY_ARTIST)).performClick()

        assertEquals(SortOrder.BY_ARTIST, selected)
    }

    // ── shuffle ─────────────────────────────────────────────────────────────────

    @Test
    fun tappingShuffle_invokesOnShuffle() {
        var shuffled = false
        setContent(onShuffle = { shuffled = true })

        composeTestRule.onNodeWithContentDescription("Shuffle").performClick()

        assertTrue(shuffled)
    }
}
