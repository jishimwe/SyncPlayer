package com.jpishimwe.syncplayer.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Sync
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.ListItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.data.sync.AuthState
import com.jpishimwe.syncplayer.data.sync.SyncStatus
import com.jpishimwe.syncplayer.ui.components.clearOfMiniPlayer

private val SyncSpinnerSize = 24.dp

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreenContent(
    uiState: SettingsUiState,
    onNavigateBack: () -> Unit,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
    onSyncNow: () -> Unit,
    snackbarMessage: String?,
    onSnackbarDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    onOpenMergedArtists: () -> Unit = {},
    isPlayerVisible: Boolean = false,
) {
    val snackbarHostState = remember { SnackbarHostState() }
    Scaffold(
        modifier = modifier,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.settings_title)) },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = stringResource(R.string.cd_back),
                        )
                    }
                },
            )
        },
        snackbarHost = { SnackbarHost(snackbarHostState) },
    ) { padding ->
        LaunchedEffect(snackbarMessage) {
            snackbarMessage?.let {
                snackbarHostState.showSnackbar(it)
                onSnackbarDismiss()
            }
        }
        when (uiState) {
            is SettingsUiState.Loading -> {
                // Nothing to show while loading
            }

            is SettingsUiState.Loaded -> {
                LazyColumn(contentPadding = padding.clearOfMiniPlayer(isPlayerVisible)) {
                    item {
                        AccountRow(
                            authState = uiState.authState,
                            onSignIn = onSignIn,
                            onSignOut = onSignOut,
                        )
                    }
                    item { HorizontalDivider() }
                    item {
                        // Sync section — only meaningful once there is an account to sync with.
                        if (uiState.authState is AuthState.SignedIn) {
                            SyncStatusCard(
                                syncStatus = uiState.syncStatus,
                                lastSyncTime = uiState.lastSyncTime,
                                onSyncNow = onSyncNow,
                            )
                            HorizontalDivider()
                        }
                    }
                    item { MergedArtistsRow(uiState.mergedNameCount, onOpenMergedArtists) }
                }
            }
        }
    }
}

@Composable
private fun AccountRow(
    authState: AuthState,
    onSignIn: () -> Unit,
    onSignOut: () -> Unit,
) {
    when (authState) {
        is AuthState.SignedOut -> {
            ListItem(
                headlineContent = {
                    Text(stringResource(R.string.settings_sign_in_headline))
                },
                supportingContent = {
                    Text(stringResource(R.string.settings_sign_in_supporting))
                },
                trailingContent = {
                    Button(onClick = onSignIn) {
                        Text(stringResource(R.string.settings_sign_in_button))
                    }
                },
            )
        }

        is AuthState.SignedIn -> {
            var showSignOutConfirm by rememberSaveable { mutableStateOf(false) }

            ListItem(
                headlineContent = {
                    Text(authState.displayName ?: stringResource(R.string.settings_signed_in))
                },
                supportingContent = { Text(authState.email ?: authState.userId) },
                trailingContent = {
                    Button(onClick = { showSignOutConfirm = true }) {
                        Text(stringResource(R.string.settings_sign_out_button))
                    }
                },
            )

            if (showSignOutConfirm) {
                AlertDialog(
                    onDismissRequest = { showSignOutConfirm = false },
                    title = { Text(stringResource(R.string.settings_sign_out_confirm_title)) },
                    text = { Text(stringResource(R.string.settings_sign_out_confirm_message)) },
                    confirmButton = {
                        TextButton(
                            onClick = {
                                showSignOutConfirm = false
                                onSignOut()
                            },
                        ) {
                            Text(stringResource(R.string.settings_sign_out_confirm_button))
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { showSignOutConfirm = false }) {
                            Text(stringResource(R.string.cancel))
                        }
                    },
                )
            }
        }
    }
}

/**
 * The trailing control is a three-way branch, and the order matters: SYNCING shows progress
 * instead of an action, ERROR offers Retry, and everything else -- crucially including IDLE --
 * offers Sync now.
 *
 * It used to render the button *only* while `Syncing`, which meant a signed-in user at rest had
 * no way to start a sync at all, and the one moment the control did appear was the one moment
 * pressing it would start a second one. Issue #44.
 */
@Composable
private fun SyncStatusCard(
    syncStatus: SyncStatus,
    lastSyncTime: Long?,
    onSyncNow: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.settings_sync_section)) },
        supportingContent = { SyncStatusLabel(syncStatus, lastSyncTime) },
        trailingContent = {
            when (syncStatus) {
                SyncStatus.Syncing -> {
                    CircularProgressIndicator(modifier = Modifier.size(SyncSpinnerSize))
                }

                is SyncStatus.Error -> {
                    TextButton(onClick = onSyncNow) {
                        Text(stringResource(R.string.settings_retry))
                    }
                }

                else -> {
                    IconButton(onClick = onSyncNow) {
                        Icon(
                            imageVector = Icons.Default.Sync,
                            contentDescription = stringResource(R.string.settings_sync_now),
                        )
                    }
                }
            }
        },
    )
}

@Composable
private fun MergedArtistsRow(
    nameCount: Int?,
    onClick: () -> Unit,
) {
    ListItem(
        headlineContent = { Text(stringResource(R.string.merged_artists_title)) },
        supportingContent = {
            Text(
                when (nameCount) {
                    // Not counted yet: an empty line, so the row does not grow a moment later.
                    null -> ""
                    0 -> stringResource(R.string.merged_artists_none)
                    else ->
                        pluralStringResource(R.plurals.merged_artists_count, nameCount, nameCount)
                },
            )
        },
        trailingContent = {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
            )
        },
        modifier = Modifier.clickable(onClick = onClick),
    )
}

@Composable
private fun SyncStatusLabel(
    syncStatus: SyncStatus,
    lastSyncTime: Long?,
) {
    // SimpleDateFormat parses its pattern string in the constructor, so allocating one on every
    // recomposition is wasted work. One per composition instance is safe -- it never leaves this
    // composable (#63).
    val syncTimeFormat =
        remember {
            java.text.SimpleDateFormat("MMM d, h:mm a", java.util.Locale.getDefault())
        }
    when (syncStatus) {
        SyncStatus.Idle ->
            if (lastSyncTime != null) {
                Text(
                    stringResource(
                        R.string.settings_last_sync,
                        formatSyncTime(syncTimeFormat, lastSyncTime),
                    ),
                )
            } else {
                Text(stringResource(R.string.settings_no_sync_history))
            }

        SyncStatus.Syncing -> Text(stringResource(R.string.settings_syncing))

        is SyncStatus.Success -> {
            val at = formatSyncTime(syncTimeFormat, syncStatus.syncedAt)
            Text(stringResource(R.string.settings_last_sync, at))
        }

        is SyncStatus.Error -> Text(syncStatus.message)
    }
}

private fun formatSyncTime(
    format: java.text.SimpleDateFormat,
    timestamp: Long,
): String = format.format(java.util.Date(timestamp))
