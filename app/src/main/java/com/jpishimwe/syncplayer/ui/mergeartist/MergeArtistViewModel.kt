package com.jpishimwe.syncplayer.ui.mergeartist

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.MergedArtistRepository
import com.jpishimwe.syncplayer.data.NameSpellings
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.di.DefaultDispatcher
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.util.sortedByLocale
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

sealed interface MergeArtistUiState {
    data object Closed : MergeArtistUiState

    /** Step 1: which artist is [opened] the same as? */
    data class Picking(
        val opened: String,
        val artists: List<Artist>,
        val isSearching: Boolean,
    ) : MergeArtistUiState

    /** Step 2: both names, the picked one first, and what the two hold together. */
    data class Choosing(
        val names: List<Artist>,
        val kept: String,
        val albumCount: Int,
        val songCount: Int,
    ) : MergeArtistUiState
}

sealed interface MergeArtistEvent {
    /** [artistName] is the name the page shows, which is not always the one it was opened with. */
    data class Open(
        val artistName: String,
    ) : MergeArtistEvent

    data class Search(
        val query: String,
    ) : MergeArtistEvent

    data class Pick(
        val artistName: String,
    ) : MergeArtistEvent

    data class Keep(
        val artistName: String,
    ) : MergeArtistEvent

    data object Merge : MergeArtistEvent

    data object Cancel : MergeArtistEvent

    data object Undo : MergeArtistEvent

    /** The message has gone, and the chance to undo from it with it. Settings still has it. */
    data object MessageGone : MergeArtistEvent
}

/** "Merged into [kept]", with Undo. [id] makes two equal merges in a row two messages. */
data class MergedSignal(
    val id: Long,
    val variant: String,
    val kept: String,
)

/**
 * Joining two names of one artist (#154): pick the other artist, choose the name that stays, merge,
 * undo. Activity-scoped, so the sheet survives rotation and the message outlives the artist page.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@HiltViewModel
class MergeArtistViewModel
    @Inject
    constructor(
        private val songRepository: SongRepository,
        private val mergedArtistRepository: MergedArtistRepository,
        @param:DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        private data class Request(
            val opened: String,
            val picked: String? = null,
            val kept: String? = null,
        )

        private val request = MutableStateFlow<Request?>(null)

        // Apart from uiState, which is computed on another thread: a text field must get its own
        // text back at once.
        private val _query = MutableStateFlow("")
        val query: StateFlow<String> = _query.asStateFlow()

        private val _mergedSignal = MutableStateFlow<MergedSignal?>(null)
        val mergedSignal: StateFlow<MergedSignal?> = _mergedSignal.asStateFlow()

        private var signalCounter = 0L

        val uiState: StateFlow<MergeArtistUiState> =
            request
                .map { it?.opened }
                .distinctUntilChanged()
                .flatMapLatest { opened ->
                    if (opened == null) flowOf(MergeArtistUiState.Closed) else openState(opened)
                }.stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(5_000L),
                    MergeArtistUiState.Closed,
                )

        fun onEvent(event: MergeArtistEvent) {
            when (event) {
                is MergeArtistEvent.Open -> {
                    _query.value = ""
                    request.value = Request(event.artistName)
                }
                is MergeArtistEvent.Search -> _query.value = event.query
                is MergeArtistEvent.Pick ->
                    request.update {
                        it?.copy(picked = event.artistName, kept = event.artistName)
                    }
                is MergeArtistEvent.Keep -> request.update { it?.copy(kept = event.artistName) }
                MergeArtistEvent.Merge -> merge()
                MergeArtistEvent.Cancel -> request.value = null
                MergeArtistEvent.Undo -> undo()
                MergeArtistEvent.MessageGone -> _mergedSignal.value = null
            }
        }

        private fun openState(opened: String): Flow<MergeArtistUiState> =
            combine(
                songRepository.getAllArtists(),
                songRepository.getAllAlbums(),
                songRepository.getSongsByArtist(opened),
                request.filterNotNull(),
                _query,
            ) { artists, albums, songs, request, query ->
                val others = artists.filter { !isSameName(it.name, opened) }
                val picked = others.find { it.name == request.picked }
                if (picked == null) {
                    picking(opened, others, query)
                } else {
                    val openedArtist =
                        artists.find { it.name == opened }
                            ?: Artist(opened, songs.size, albumCount = 0, artUri = null)
                    choosing(picked, openedArtist, request.kept ?: picked.name, albums, songs)
                }
            }.flowOn(defaultDispatcher)

        private fun picking(
            opened: String,
            others: List<Artist>,
            query: String,
        ): MergeArtistUiState.Picking {
            val text = query.trim()
            return MergeArtistUiState.Picking(
                opened = opened,
                artists =
                    others
                        .filter { it.name.contains(text, ignoreCase = true) }
                        .sortedByLocale { it.name },
                isSearching = text.isNotEmpty(),
            )
        }

        private fun choosing(
            picked: Artist,
            opened: Artist,
            kept: String,
            albums: List<Album>,
            openedSongs: List<Song>,
        ): MergeArtistUiState.Choosing {
            // A name that is no album artist ("X feat. Y") may only be on the picked artist's own
            // albums, whose songs are counted there already.
            val openedCount =
                if (opened.albumCount == 0) {
                    openedSongs.count { it.albumArtist != picked.name }
                } else {
                    opened.songCount
                }
            return MergeArtistUiState.Choosing(
                names = listOf(picked, opened),
                kept = kept,
                // One title on both sides is one album once they are one artist.
                albumCount =
                    albums
                        .filter { it.artist == picked.name || it.artist == opened.name }
                        .distinctBy { NameSpellings.fold(it.name) }
                        .size,
                songCount = picked.songCount + openedCount,
            )
        }

        private fun merge() {
            val choice = request.value ?: return
            val picked = choice.picked ?: return
            val kept = choice.kept ?: return
            val variant = if (kept == picked) choice.opened else picked
            request.value = null
            _mergedSignal.value = null
            viewModelScope.launch {
                songRepository.mergeArtist(variant = variant, canonical = kept)
                _mergedSignal.value = MergedSignal(signalCounter++, variant, kept)
            }
        }

        private fun undo() {
            val merged = _mergedSignal.value ?: return
            _mergedSignal.value = null
            viewModelScope.launch { mergedArtistRepository.undo(merged.variant) }
        }

        private fun isSameName(
            one: String,
            other: String,
        ) = NameSpellings.fold(one) == NameSpellings.fold(other)
    }
