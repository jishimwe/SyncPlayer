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
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen(
    onNavigateBack: () -> Unit,
    modifier: Modifier = Modifier,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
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
                try {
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
                    val googleIdToken =
                        GoogleIdTokenCredential
                            .createFrom(
                                result.credential.data,
                            ).idToken

                    viewModel.onEvent(SettingsEvent.SignInWithToken(googleIdToken))
                } catch (e: GetCredentialCancellationException) {
                    // User dismissed the Credential Manager sheet — a silent no-op, not a failure.
                } catch (e: GetCredentialException) {
                    logE(LogTag.AUTH, "Sign-in failed", e)
                    viewModel.onEvent(SettingsEvent.SignInError(e.message ?: "Sign-in failed"))
                } catch (e: GoogleIdTokenParsingException) {
                    // Not a GetCredentialException, so it would otherwise crash the app.
                    logE(LogTag.AUTH, "Sign-in answer could not be read", e)
                    viewModel.onEvent(SettingsEvent.SignInError(e.message ?: "Sign-in failed"))
                }
                // CancellationException is deliberately not caught: it must propagate so a
                // cancelled sign-in coroutine unwinds normally rather than raising a fake error.
            }
        },
        onSignOut = { viewModel.onEvent(SettingsEvent.SignOut) },
        onSyncNow = { viewModel.onEvent(SettingsEvent.SyncNow) },
        snackbarMessage = snackbarMessage,
        onSnackbarDismiss = { viewModel.onEvent(SettingsEvent.ClearSnackbar) },
    )
}
