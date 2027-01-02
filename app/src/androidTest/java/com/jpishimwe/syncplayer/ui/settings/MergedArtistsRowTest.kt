package com.jpishimwe.syncplayer.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.ui.components.MiniPlayerHeight
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

/** The row in Settings that opens the Merged artists page (#154). */
class MergedArtistsRowTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun showMergedNames(
        count: Int?,
        onOpen: () -> Unit = {},
    ) {
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState = SettingsUiState.Loaded(mergedNameCount = count),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
                onOpenMergedArtists = onOpen,
            )
        }
    }

    /** Merges are made without an account too. */
    @Test
    fun signedOut_mergedArtistsRow_countsTheNames_andOpensThePage() {
        var opened = false
        showMergedNames(count = 2, onOpen = { opened = true })

        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Merged artists"))
        composeTestRule.onNodeWithText("2 names").assertIsDisplayed()
        composeTestRule.onNodeWithText("Merged artists").assertIsDisplayed().performClick()
        assertTrue(opened)
    }

    @Test
    fun noMerges_mergedArtistsRowSaysNone() {
        showMergedNames(count = 0)

        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Merged artists"))
        composeTestRule.onNodeWithText("None").assertIsDisplayed()
    }

    @Test
    fun notCountedYet_mergedArtistsRowDoesNotClaimNone() {
        showMergedNames(count = null)

        composeTestRule
            .onNode(hasScrollToNodeAction())
            .performScrollToNode(hasText("Merged artists"))
        composeTestRule.onNodeWithText("None").assertDoesNotExist()
    }

    /** As high as a phone on its side. The mini player floats over the end of the list. */
    @Test
    fun onALowScreen_theRowScrollsClearOfTheMiniPlayer() {
        composeTestRule.setContent {
            Box {
                SettingsScreenContent(
                    uiState = SettingsUiState.Loaded(mergedNameCount = 2),
                    onNavigateBack = {},
                    onSignIn = {},
                    onSignOut = {},
                    onSyncNow = {},
                    snackbarMessage = null,
                    onSnackbarDismiss = {},
                    isPlayerVisible = true,
                    modifier = Modifier.height(300.dp).testTag("screen"),
                )
            }
        }

        // The account, a line, the sync rows (none when signed out), then this row.
        composeTestRule.onNode(hasScrollToNodeAction()).performScrollToIndex(3)

        val screen = composeTestRule.onNodeWithTag("screen").getUnclippedBoundsInRoot()
        val row = composeTestRule.onNodeWithText("2 names").assertIsDisplayed()
        assertTrue(row.getUnclippedBoundsInRoot().bottom <= screen.bottom - MiniPlayerHeight)
    }
}
