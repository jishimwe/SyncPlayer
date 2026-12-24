package com.jpishimwe.syncplayer.ui.songdetails

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface SongDetailsUiState {
    /** No panel. Also the moment between asking for a song and its row arriving. */
    data object Hidden : SongDetailsUiState

    data class Loaded(
        val song: Song,
    ) : SongDetailsUiState

    /** The song has no row any more -- a queue can outlive the files it was built from. */
    data object Missing : SongDetailsUiState
}

sealed interface SongDetailsEvent {
    data class Show(
        val songId: Long,
    ) : SongDetailsEvent

    data object Dismiss : SongDetailsEvent

    /** Names its song, so a rating can only land on the one the panel was showing. */
    data class SetRating(
        val songId: Long,
        val rating: Rating,
    ) : SongDetailsEvent
}

/**
 * The song details panel (#215). Activity-scoped and keyed on a song id, so the panel outlives the
 * row it was opened from -- lowering a rating in Faves removes that row at once -- and a rotation.
 *
 * Reads the live row rather than taking a [Song]: the queue holds copies that go stale. The id is
 * deliberately not saved past process death: the queue sheet comes back later than this would, and
 * would then open on top of the panel it is supposed to be under.
 */
@HiltViewModel
class SongDetailsViewModel
    @Inject
    constructor(
        private val songRepository: SongRepository,
    ) : ViewModel() {
        private val shownSongId = MutableStateFlow<Long?>(null)

        @OptIn(ExperimentalCoroutinesApi::class)
        val uiState: StateFlow<SongDetailsUiState> =
            shownSongId
                .flatMapLatest { id ->
                    if (id == null) {
                        flowOf(SongDetailsUiState.Hidden)
                    } else {
                        songRepository.getSongById(id).map { song ->
                            if (song == null) {
                                SongDetailsUiState.Missing
                            } else {
                                SongDetailsUiState.Loaded(song)
                            }
                        }
                    }
                }.stateIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(5_000L),
                    initialValue = SongDetailsUiState.Hidden,
                )

        fun onEvent(event: SongDetailsEvent) {
            when (event) {
                is SongDetailsEvent.Show -> shownSongId.value = event.songId
                SongDetailsEvent.Dismiss -> shownSongId.value = null
                is SongDetailsEvent.SetRating ->
                    viewModelScope.launch {
                        songRepository.setRating(event.songId, event.rating)
                    }
            }
        }
    }
