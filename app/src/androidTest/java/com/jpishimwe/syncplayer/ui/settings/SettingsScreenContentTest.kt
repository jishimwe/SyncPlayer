package com.jpishimwe.syncplayer.ui.settings

import androidx.activity.ComponentActivity
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollToNode
import com.jpishimwe.syncplayer.data.sync.AuthState
import com.jpishimwe.syncplayer.data.sync.SyncStatus
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test

class SettingsScreenContentTest {
    @get:Rule
    val composeTestRule = createAndroidComposeRule<ComponentActivity>()

    // ── signed out ────────────────────────────────────────────────────────────

    @Test
    fun signedOut_showsSignInButton() {
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState = SettingsUiState.Loaded(authState = AuthState.SignedOut),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Sign in").assertIsDisplayed()
    }

    @Test
    fun signedOut_clickSignIn_invokesCallback() {
        var signInCalled = false
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState = SettingsUiState.Loaded(authState = AuthState.SignedOut),
                onNavigateBack = {},
                onSignIn = { signInCalled = true },
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Sign in").performClick()
        assertTrue(signInCalled)
    }

    // ── signed in ─────────────────────────────────────────────────────────────

    @Test
    fun signedIn_showsUserEmailAndSignOutButton() {
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState =
                            AuthState.SignedIn(
                                userId = "uid-1",
                                displayName = "Alice",
                                email = "alice@example.com",
                                photoUrl = null,
                            ),
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("alice@example.com").assertIsDisplayed()
        composeTestRule.onNodeWithText("Sign out").assertIsDisplayed()
    }

    @Test
    fun signedIn_clickSignOut_showsConfirmationDialog() {
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState = AuthState.SignedIn("uid-1", "Alice", "alice@example.com", null),
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Sign out").performClick()
        composeTestRule.onNodeWithText("Sign out?").assertIsDisplayed()
    }

    @Test
    fun signedIn_confirmSignOut_invokesCallback() {
        var signOutCalled = false
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState = AuthState.SignedIn("uid-1", "Alice", "alice@example.com", null),
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = { signOutCalled = true },
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Sign out").performClick()
        // The row button and the dialog's confirm button share the label; disambiguate by ancestor.
        composeTestRule
            .onNode(hasText("Sign out") and hasAnyAncestor(isDialog()))
            .performClick()
        assertTrue(signOutCalled)
    }

    @Test
    fun signedIn_dismissSignOut_doesNotInvokeCallback() {
        var signOutCalled = false
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState = AuthState.SignedIn("uid-1", "Alice", "alice@example.com", null),
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = { signOutCalled = true },
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Sign out").performClick()
        composeTestRule.onNodeWithText("Cancel").performClick()
        assertFalse(signOutCalled)
    }

    // ── sync status ───────────────────────────────────────────────────────────

    @Test
    fun syncError_showsRetryButton() {
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState = AuthState.SignedIn("uid-1", null, null, null),
                        syncStatus = SyncStatus.Error("Network unavailable"),
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Retry").assertIsDisplayed()
    }

    @Test
    fun syncError_clickRetry_invokesOnSyncNow() {
        var syncNowCalled = false
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState = AuthState.SignedIn("uid-1", null, null, null),
                        syncStatus = SyncStatus.Error("Timeout"),
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = { syncNowCalled = true },
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Retry").performClick()
        assertTrue(syncNowCalled)
    }

    @Test
    fun syncing_showsSyncIcon() {
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState = AuthState.SignedIn("uid-1", null, null, null),
                        syncStatus = SyncStatus.Syncing,
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithText("Syncing...").assertIsDisplayed()
    }

    @Test
    fun syncSectionNotShown_whenSignedOut() {
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState = SettingsUiState.Loaded(authState = AuthState.SignedOut),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        // "Sync" section label should not be visible when signed out
        composeTestRule.onNodeWithText("Sync").assertDoesNotExist()
    }

    // ── regressions ───────────────────────────────────────────────────────────

    /**
     * Issue #44. The trailing control used to render only while `Syncing`, so a signed-in user at
     * rest — the state they are in essentially all the time — had no way to start a sync at all.
     * None of the tests above covered it, which is how it shipped.
     */
    @Test
    fun syncIdle_showsSyncNowButton() {
        var syncNowCalled = false
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState =
                    SettingsUiState.Loaded(
                        authState = AuthState.SignedIn("uid-1", null, null, null),
                        syncStatus = SyncStatus.Idle,
                    ),
                onNavigateBack = {},
                onSignIn = {},
                onSignOut = {},
                onSyncNow = { syncNowCalled = true },
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("Sync now").performClick()
        assertTrue(syncNowCalled)
    }

    /** Issue #43. Settings was a back-stack destination with no way out but the system gesture. */
    @Test
    fun clickBack_invokesOnNavigateBack() {
        var backCalled = false
        composeTestRule.setContent {
            SettingsScreenContent(
                uiState = SettingsUiState.Loaded(authState = AuthState.SignedOut),
                onNavigateBack = { backCalled = true },
                onSignIn = {},
                onSignOut = {},
                onSyncNow = {},
                snackbarMessage = null,
                onSnackbarDismiss = {},
            )
        }

        composeTestRule.onNodeWithContentDescription("Back").performClick()
        assertTrue(backCalled)
    }

    // ── merged artists (#154) ─────────────────────────────────────────────────

    private fun showMergedNames(
        count: Int,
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
        composeTestRule.onNodeWithText("Merged artists").performClick()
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
}
