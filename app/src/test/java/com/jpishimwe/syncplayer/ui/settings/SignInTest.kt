package com.jpishimwe.syncplayer.ui.settings

import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.GetCredentialUnknownException
import com.google.android.libraries.identity.googleid.GoogleIdTokenParsingException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

class SignInTest {
    @Test
    fun `a token becomes a sign-in`() =
        runTest {
            assertEquals(SettingsEvent.SignInWithToken("token"), signInEvent { "token" })
        }

    @Test
    fun `an answer that cannot be read is an error and not a crash`() =
        runTest {
            val event = signInEvent { throw GoogleIdTokenParsingException(RuntimeException("bad")) }

            assertTrue(event is SettingsEvent.SignInError, event.toString())
        }

    @Test
    fun `a failed account picker is an error with its message`() =
        runTest {
            val event = signInEvent { throw GetCredentialUnknownException("no account") }

            assertEquals(SettingsEvent.SignInError("no account"), event)
        }

    @Test
    fun `dismissing the account picker says nothing`() =
        runTest {
            assertNull(signInEvent { throw GetCredentialCancellationException() })
        }

    @Test
    fun `a cancelled sign-in stays cancelled`() =
        runTest {
            val failure =
                runCatching { signInEvent { throw CancellationException("stopped") } }
                    .exceptionOrNull()

            assertTrue(failure is CancellationException, failure.toString())
        }
}
