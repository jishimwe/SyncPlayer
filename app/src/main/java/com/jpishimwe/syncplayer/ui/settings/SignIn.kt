package com.jpishimwe.syncplayer.ui.settings

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialException
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE

/**
 * What a sign-in attempt tells the ViewModel. [idToken] shows the account picker and reads its answer.
 * Null when the user dismissed the sheet, which is not a failure.
 *
 * CancellationException is deliberately not caught: it must propagate so a cancelled sign-in
 * coroutine unwinds normally rather than raising a fake error.
 */
internal suspend fun signInEvent(idToken: suspend () -> String): SettingsEvent? =
    try {
        SettingsEvent.SignInWithToken(idToken())
    } catch (e: GetCredentialCancellationException) {
        null
    } catch (e: GetCredentialException) {
        signInFailed("Sign-in failed", e)
    } catch (e: GoogleIdTokenParsingException) {
        // Not a GetCredentialException, so it would otherwise crash the app.
        signInFailed("Sign-in answer could not be read", e)
    }

private fun signInFailed(
    logLine: String,
    e: Exception,
): SettingsEvent {
    logE(LogTag.AUTH, logLine, e)
    return SettingsEvent.SignInError(e.message ?: "Sign-in failed")
}
