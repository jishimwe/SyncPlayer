package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.MergedArtistRepository
import com.jpishimwe.syncplayer.model.MergedArtist
import com.jpishimwe.syncplayer.model.MergedName
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface MergedArtistsUiState {
    data object Loading : MergedArtistsUiState

    data class Loaded(
        val artists: List<MergedArtist>,
    ) : MergedArtistsUiState
}

sealed interface MergedArtistsEvent {
    data class Undo(
        val name: MergedName,
    ) : MergedArtistsEvent
}

/** Settings > Merged artists (#154). */
@HiltViewModel
class MergedArtistsViewModel
    @Inject
    constructor(
        private val repository: MergedArtistRepository,
    ) : ViewModel() {
        val uiState: StateFlow<MergedArtistsUiState> =
            repository
                .getMergedArtists()
                .map { MergedArtistsUiState.Loaded(it) }
                .stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(5_000L),
                    MergedArtistsUiState.Loading,
                )

        fun onEvent(event: MergedArtistsEvent) {
            when (event) {
                is MergedArtistsEvent.Undo ->
                    viewModelScope.launch { repository.undo(event.name.name) }
            }
        }
    }
