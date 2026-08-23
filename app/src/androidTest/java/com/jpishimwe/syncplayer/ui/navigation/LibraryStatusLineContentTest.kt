package com.jpishimwe.syncplayer.ui.navigation

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class LibraryStatusLineContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    private fun setContent(status: LibraryStatus) {
        composeTestRule.setContent {
            LibraryStatusLineContent(
                status = status,
                searchActive = false,
                onSearchActiveChanged = {},
                onSettingsClicked = {},
            )
        }
    }

    // ── the six rows of task 11b's state table ──────────────────────────────────

    @Test
    fun signedOut_showsNotSignedIn() {
        setContent(LibraryStatus.SignedOut)
        composeTestRule.onNodeWithText("NOT SIGNED IN").assertIsDisplayed()
    }

    @Test
    fun idleNoLastSyncTime_showsNeverSynced() {
        setContent(LibraryStatus.NeverSynced)
        composeTestRule.onNodeWithText("NEVER SYNCED").assertIsDisplayed()
    }

    @Test
    fun idleWithLastSyncTime_showsSynced() {
        // Unreachable after task 10, kept as a floor — same rendering as Success.
        setContent(LibraryStatus.Synced(syncedAtMillis = System.currentTimeMillis() - 60_000L))
        composeTestRule.onNodeWithText("SYNCED 1m").assertIsDisplayed()
    }

    @Test
    fun syncing_showsSyncingLabel() {
        setContent(LibraryStatus.Syncing)
        composeTestRule.onNodeWithText("SYNCING…").assertIsDisplayed()
    }

    @Test
    fun success_showsSyncedWithRelativeTime() {
        setContent(LibraryStatus.Synced(syncedAtMillis = System.currentTimeMillis() - 5 * 60_000L))
        composeTestRule.onNodeWithText("SYNCED 5m").assertIsDisplayed()
    }

    @Test
    fun error_showsSyncFailed() {
        setContent(LibraryStatus.SyncFailed)
        composeTestRule.onNodeWithText("SYNC FAILED").assertIsDisplayed()
    }

    // ── the line taps through to Settings ────────────────────────────────────────

    @Test
    fun statusLine_isClickable() {
        var clicked = false
        composeTestRule.setContent {
            LibraryStatusLineContent(
                status = LibraryStatus.Syncing,
                searchActive = false,
                onSearchActiveChanged = {},
                onSettingsClicked = { clicked = true },
            )
        }
        composeTestRule.onNodeWithText("SYNCING…").performClick()
        assertTrue(clicked)
    }
}
