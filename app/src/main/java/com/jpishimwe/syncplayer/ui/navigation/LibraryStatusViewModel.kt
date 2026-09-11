package com.jpishimwe.syncplayer.ui.navigation

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.sync.AuthRepository
import com.jpishimwe.syncplayer.data.sync.AuthState
import com.jpishimwe.syncplayer.data.sync.SyncOrchestrator
import com.jpishimwe.syncplayer.data.sync.SyncStatus
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import javax.inject.Inject

/** Sync-and-auth state surfaced in the library chrome, replacing the app name (task 11). */
sealed interface LibraryStatus {
    data object SignedOut : LibraryStatus

    data object NeverSynced : LibraryStatus

    data class Synced(
        val syncedAtMillis: Long,
    ) : LibraryStatus

    data object Syncing : LibraryStatus

    data object SyncFailed : LibraryStatus
}

/**
 * Maps auth + sync state to what the chrome shows, per the state table in task 11b.
 * `AuthState.SignedOut` always wins: `lastSyncTime` is a raw DataStore value with no account key,
 * so it survives sign-out and would otherwise render a stale "synced" time for a signed-out user.
 * The `Idle` + `lastSyncTime > 0` branch used to be unreachable once [SyncOrchestrator] seeded
 * `syncStatus` from storage on construction — but that seed now happens asynchronously
 * (`appScope.launch`, #94), so this branch is the load-bearing path until it lands.
 */
internal fun toLibraryStatus(
    authState: AuthState,
    syncStatus: SyncStatus,
    lastSyncTime: Long,
): LibraryStatus =
    when {
        authState is AuthState.SignedOut -> LibraryStatus.SignedOut
        syncStatus is SyncStatus.Syncing -> LibraryStatus.Syncing
        syncStatus is SyncStatus.Success -> LibraryStatus.Synced(syncStatus.syncedAt)
        syncStatus is SyncStatus.Error -> LibraryStatus.SyncFailed
        syncStatus is SyncStatus.Idle && lastSyncTime > 0L -> LibraryStatus.Synced(lastSyncTime)
        else -> LibraryStatus.NeverSynced
    }

@HiltViewModel
class LibraryStatusViewModel
    @Inject
    constructor(
        authRepository: AuthRepository,
        syncOrchestrator: SyncOrchestrator,
    ) : ViewModel() {
        val status: StateFlow<LibraryStatus> =
            combine(
                authRepository.authState,
                syncOrchestrator.syncStatus,
                syncOrchestrator.lastSyncTime,
            ) { authState, syncStatus, lastSyncTime ->
                toLibraryStatus(authState, syncStatus, lastSyncTime)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000L),
                initialValue = LibraryStatus.NeverSynced,
            )
    }
