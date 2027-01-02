package com.jpishimwe.syncplayer.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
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
}
