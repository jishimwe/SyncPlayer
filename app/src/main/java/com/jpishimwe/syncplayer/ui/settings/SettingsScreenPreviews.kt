package com.jpishimwe.syncplayer.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.ui.tooling.preview.Preview
import com.jpishimwe.syncplayer.data.sync.AuthState
import com.jpishimwe.syncplayer.data.sync.SyncStatus
import com.jpishimwe.syncplayer.ui.theme.SyncPlayerTheme

// ── Preview data ───────────────────────────────────────────────────────────────

private val previewSignedIn =
    AuthState.SignedIn(
        userId = "uid-1",
        displayName = "Jane Listener",
        email = "jane@example.com",
        photoUrl = null,
    )

// A fixed epoch millis so the "last synced" label renders deterministically.
private const val PREVIEW_LAST_SYNC = 1_725_000_000_000L

/** Day one: no account yet, so only the sign-in row shows and the sync section is hidden. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Signed out")
@Composable
private fun SettingsSignedOutPreview() {
    SyncPlayerTheme(darkTheme = true) {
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
}

/** Signed in and at rest -- the sync row offers "Sync now" and shows the last sync time. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Signed in, idle")
@Composable
private fun SettingsSignedInIdlePreview() {
    SyncPlayerTheme(darkTheme = true) {
        SettingsScreenContent(
            uiState =
                SettingsUiState.Loaded(
                    authState = previewSignedIn,
                    syncStatus = SyncStatus.Idle,
                    lastSyncTime = PREVIEW_LAST_SYNC,
                ),
            onNavigateBack = {},
            onSignIn = {},
            onSignOut = {},
            onSyncNow = {},
            snackbarMessage = null,
            onSnackbarDismiss = {},
        )
    }
}

/** A sync in flight -- the trailing control is a spinner, not an action. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Syncing")
@Composable
private fun SettingsSyncingPreview() {
    SyncPlayerTheme(darkTheme = true) {
        SettingsScreenContent(
            uiState =
                SettingsUiState.Loaded(
                    authState = previewSignedIn,
                    syncStatus = SyncStatus.Syncing,
                    lastSyncTime = PREVIEW_LAST_SYNC,
                ),
            onNavigateBack = {},
            onSignIn = {},
            onSignOut = {},
            onSyncNow = {},
            snackbarMessage = null,
            onSnackbarDismiss = {},
        )
    }
}

/** The last sync failed -- the message shows in the supporting line and the action becomes Retry. */
@Preview(showBackground = true, backgroundColor = 0xFF111113, name = "Sync error")
@Composable
private fun SettingsSyncErrorPreview() {
    SyncPlayerTheme(darkTheme = true) {
        SettingsScreenContent(
            uiState =
                SettingsUiState.Loaded(
                    authState = previewSignedIn,
                    syncStatus = SyncStatus.Error("Network unreachable"),
                    lastSyncTime = PREVIEW_LAST_SYNC,
                ),
            onNavigateBack = {},
            onSignIn = {},
            onSignOut = {},
            onSyncNow = {},
            snackbarMessage = null,
            onSnackbarDismiss = {},
        )
    }
}
