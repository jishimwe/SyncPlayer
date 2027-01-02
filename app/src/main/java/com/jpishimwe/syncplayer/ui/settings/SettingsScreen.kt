package com.jpishimwe.syncplayer.ui.settings

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.credentials.CredentialManager
import androidx.credentials.GetCredentialRequest
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    onOpenMergedArtists: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
    playerViewModel: PlayerViewModel = activityViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    val playerState by playerViewModel.uiState.collectAsStateWithLifecycle()
    val snackbarMessage by viewModel.snackbarMessage.collectAsStateWithLifecycle()

    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // CredentialManager instance survives recomposition
    val credentialManager = remember { CredentialManager.create(context) }
    val clientId = stringResource(R.string.default_web_client_id)

    SettingsScreenContent(
        onNavigateBack = onNavigateBack,
        modifier = modifier,
        uiState = uiState,
        onSignIn = {
            scope.launch {
                signInEvent {
                    val request =
                        GetCredentialRequest
                            .Builder()
                            .addCredentialOption(
                                GetGoogleIdOption
                                    .Builder()
                                    .setFilterByAuthorizedAccounts(
                                        false,
                                    ).setServerClientId(clientId)
                                    .build(),
                            ).build()

                    val result = credentialManager.getCredential(context, request)
                    GoogleIdTokenCredential.createFrom(result.credential.data).idToken
                }?.let(viewModel::onEvent)
            }
        },
        onSignOut = { viewModel.onEvent(SettingsEvent.SignOut) },
        onOpenMergedArtists = onOpenMergedArtists,
        isPlayerVisible = playerState.currentSong != null,
        onSyncNow = { viewModel.onEvent(SettingsEvent.SyncNow) },
        snackbarMessage = snackbarMessage,
        onSnackbarDismiss = { viewModel.onEvent(SettingsEvent.ClearSnackbar) },
    )
}
