package com.jpishimwe.syncplayer.data.sync

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.auth.GoogleAuthProvider
import com.jpishimwe.syncplayer.data.local.HistorySyncDao
import com.jpishimwe.syncplayer.di.ApplicationScope
import com.jpishimwe.syncplayer.util.logD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class AuthRepositoryImpl
    @Inject
    constructor(
        private val firebaseAuth: FirebaseAuth,
        private val history: HistorySyncDao,
        @param:ApplicationScope private val externalScope: CoroutineScope,
    ) : AuthRepository {
        override val authState: StateFlow<AuthState> =
            callbackFlow {
                val listener =
                    FirebaseAuth.AuthStateListener { auth ->
                        val user = auth.currentUser
                        val state =
                            if (user == null) {
                                logD("AuthState: SignedOut")
                                AuthState.SignedOut
                            } else {
                                logD("AuthState: SignedIn uid=${user.uid} email=${user.email}")
                                AuthState.SignedIn(
                                    userId = user.uid,
                                    displayName = user.displayName,
                                    email = user.email,
                                    photoUrl = user.photoUrl?.toString(),
                                )
                            }
                        trySend(state)
                    }
                firebaseAuth.addAuthStateListener(listener)
                awaitClose { firebaseAuth.removeAuthStateListener(listener) }
            }.map { state ->
                history.hideOtherAccounts(currentUserId)
                state
            }.stateIn(externalScope, SharingStarted.Eagerly, currentStateFromAuth())

        override val currentUserId: String?
            get() = firebaseAuth.currentUser?.uid

        override suspend fun signInWithToken(idToken: String) {
            logD("signInWithToken: attempting sign-in")
            val credential = GoogleAuthProvider.getCredential(idToken, null)
            firebaseAuth.signInWithCredential(credential).await()
            history.hideOtherAccounts(currentUserId)
            logD("signInWithToken: success, uid=${firebaseAuth.currentUser?.uid}")
        }

        override suspend fun signOut() {
            firebaseAuth.signOut()
            history.hideOtherAccounts(null)
        }

        private fun currentStateFromAuth(): AuthState {
            val user = firebaseAuth.currentUser ?: return AuthState.SignedOut
            return AuthState.SignedIn(
                user.uid,
                user.displayName,
                user.email,
                user.photoUrl?.toString(),
            )
        }
    }
