package com.jpishimwe.syncplayer.ui.settings

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.MergedArtistRepository
import com.jpishimwe.syncplayer.data.sync.AuthRepository
import com.jpishimwe.syncplayer.data.sync.SyncOrchestrator
import com.jpishimwe.syncplayer.data.sync.SyncScheduler
import com.jpishimwe.syncplayer.data.sync.SyncStatus
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class SettingsViewModel
    @Inject
    constructor(
        private val authRepository: AuthRepository,
        private val syncOrchestrator: SyncOrchestrator,
        private val syncScheduler: SyncScheduler,
        mergedArtistRepository: MergedArtistRepository,
    ) : ViewModel() {
        private val _snackbarMessage = MutableStateFlow<String?>(null)
        val snackbarMessage: StateFlow<String?> = _snackbarMessage.asStateFlow()

        // Null first: counting reads the whole library, and the account rows must not wait for it.
        private val mergedNameCount: Flow<Int?> =
            flow {
                emit(null)
                emitAll(
                    mergedArtistRepository.getMergedArtists().map { artists ->
                        artists.sumOf { it.names.size }
                    },
                )
            }

        val uiState: StateFlow<SettingsUiState> =
            combine(
                authRepository.authState,
                syncOrchestrator.syncStatus,
                mergedNameCount,
            ) { authState, syncStatus, mergedNameCount ->
                SettingsUiState.Loaded(
                    authState = authState,
                    syncStatus = syncStatus,
                    lastSyncTime = (syncStatus as? SyncStatus.Success)?.syncedAt,
                    mergedNameCount = mergedNameCount,
                )
            }.stateIn(
                viewModelScope,
                SharingStarted.WhileSubscribed(5_000L),
                SettingsUiState.Loading,
            )

        fun onEvent(event: SettingsEvent) {
            when (event) {
                is SettingsEvent.SignInWithToken -> {
                    viewModelScope.launch {
                        try {
                            authRepository.signInWithToken(event.idToken)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            logE(LogTag.AUTH, "Sign-in failed", e)
                            onEvent(SettingsEvent.SignInError(e.message ?: "Unknown error"))
                        }
                    }
                }

                is SettingsEvent.SignInError -> {
                    _snackbarMessage.value = event.message
                }

                SettingsEvent.SignOut -> {
                    viewModelScope.launch { authRepository.signOut() }
                }

                SettingsEvent.SyncNow -> {
                    viewModelScope.launch { syncScheduler.syncNow(force = true) }
                }

                SettingsEvent.ClearSnackbar -> {
                    _snackbarMessage.value = null
                }
            }
        }
    }
