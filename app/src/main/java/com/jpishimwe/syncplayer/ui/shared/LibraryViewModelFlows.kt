package com.jpishimwe.syncplayer.ui.shared

import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.util.sortedByLocale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.withIndex

// The per-tab list flows behind LibraryViewModel.uiState, split out of LibraryViewModel.kt
// (issue #135). The ViewModel owns the query and sort-order state and hands each tab's to its flow.

private const val SEARCH_DEBOUNCE_MS = 200L

/**
 * Waits for typing to pause before passing a query on (#182). A blank query (the box was cleared)
 * and the query already there on subscription go straight through.
 */
@OptIn(FlowPreview::class)
private fun Flow<String>.debounceTyping(): Flow<String> =
    withIndex()
        .debounce { (index, query) ->
            if (index == 0 || query.isBlank()) 0L else SEARCH_DEBOUNCE_MS
        }.map { it.value }
        // Typing and undoing within the wait must not restart the same search.
        .distinctUntilChanged()

/**
 * The Songs tab's list: every song, or the matches when the query is not blank, sorted.
 *
 * Cold, like the two below: nothing is queried until the ViewModel's `uiState` has a subscriber.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun librarySongsFlow(
    songRepository: SongRepository,
    queryFlow: Flow<String>,
    sortOrderFlow: Flow<SortOrder>,
    defaultDispatcher: CoroutineDispatcher,
): Flow<List<Song>> =
    combine(queryFlow.debounceTyping(), sortOrderFlow) { query, sortOrder ->
        Pair(query, sortOrder)
    }.flatMapLatest { (query, sortOrder) ->
        val flow =
            if (query.isBlank()) {
                songRepository.getAllSongs()
            } else {
                songRepository.searchSongs(query)
            }
        flow
            .map { songs ->
                when (sortOrder) {
                    SortOrder.BY_TITLE -> songs.sortedByLocale { it.title }
                    SortOrder.BY_ARTIST -> songs.sortedByLocale { it.artist }
                    SortOrder.BY_ALBUM -> songs.sortedByLocale { it.album }
                    SortOrder.BY_DURATION -> songs.sortedBy { it.duration }
                    SortOrder.BY_DATE_ADDED -> songs.sortedByDescending { it.dateAdded }
                    SortOrder.BY_PLAY_COUNT -> songs.sortedByDescending { it.playCount }
                }
                // Collator-based sort above must not run on the Main.immediate dispatcher
                // that stateIn(viewModelScope) collects on (issue #87).
            }.flowOn(defaultDispatcher)
    }

/** The Albums tab's list. A sort order albums do not offer leaves the repository's order. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun libraryAlbumsFlow(
    songRepository: SongRepository,
    queryFlow: Flow<String>,
    sortOrderFlow: Flow<SortOrder>,
    defaultDispatcher: CoroutineDispatcher,
): Flow<List<Album>> =
    combine(queryFlow.debounceTyping(), sortOrderFlow) { query, sortOrder ->
        Pair(query, sortOrder)
    }.flatMapLatest { (query, sortOrder) ->
        val flow =
            if (query.isBlank()) {
                songRepository.getAllAlbums()
            } else {
                songRepository
                    .searchAlbums(
                        query,
                    )
            }
        flow
            .map { albums ->
                when (sortOrder) {
                    SortOrder.BY_ALBUM -> albums.sortedByLocale { it.name }
                    SortOrder.BY_ARTIST -> albums.sortedByLocale { it.artist }
                    else -> albums
                }
            }.flowOn(defaultDispatcher)
    }

/** The Artists tab's list. A sort order artists do not offer leaves the repository's order. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun libraryArtistsFlow(
    songRepository: SongRepository,
    queryFlow: Flow<String>,
    sortOrderFlow: Flow<SortOrder>,
    defaultDispatcher: CoroutineDispatcher,
): Flow<List<Artist>> =
    combine(queryFlow.debounceTyping(), sortOrderFlow) { query, sortOrder ->
        Pair(query, sortOrder)
    }.flatMapLatest { (query, sortOrder) ->
        val flow =
            if (query.isBlank()) {
                songRepository.getAllArtists()
            } else {
                songRepository
                    .searchArtists(
                        query,
                    )
            }
        flow
            .map { artists ->
                when (sortOrder) {
                    SortOrder.BY_ARTIST -> artists.sortedByLocale { it.name }
                    SortOrder.BY_PLAY_COUNT -> artists.sortedByDescending { it.songCount }
                    else -> artists
                }
            }.flowOn(defaultDispatcher)
    }
