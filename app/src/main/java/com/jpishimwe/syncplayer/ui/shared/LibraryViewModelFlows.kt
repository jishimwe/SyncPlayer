package com.jpishimwe.syncplayer.ui.shared

import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.util.localeAwareComparator
import com.jpishimwe.syncplayer.util.sortedByLocale
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.emitAll
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOf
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

/** Every song whatever is typed in a filter, with its artist grouping worked out once. */
internal class WholeLibrary(
    val songs: List<Song>,
) {
    val songsByArtist: Map<String, List<Song>> = songs.groupedByArtist()
}

/**
 * The whole library in the Songs tab's order, whatever its filter says.
 *
 * Cold, like the three below: nothing is queried until the ViewModel's `uiState` has a subscriber.
 */
internal fun wholeLibraryFlow(
    songRepository: SongRepository,
    sortOrderFlow: Flow<SortOrder>,
    defaultDispatcher: CoroutineDispatcher,
): Flow<WholeLibrary> =
    combine(flow { emitAll(songRepository.getAllSongs()) }, sortOrderFlow) { songs, sortOrder ->
        WholeLibrary(songs.sortedFor(sortOrder))
        // Collator-based sorts must not run on the Main.immediate dispatcher
        // that stateIn(viewModelScope) collects on (issue #87).
    }.flowOn(defaultDispatcher)

/** The songs matching the Songs tab's filter, sorted, or null when nothing is typed there. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun librarySongMatchesFlow(
    songRepository: SongRepository,
    queryFlow: Flow<String>,
    sortOrderFlow: Flow<SortOrder>,
    defaultDispatcher: CoroutineDispatcher,
): Flow<List<Song>?> =
    combine(queryFlow.debounceTyping(), sortOrderFlow) { query, sortOrder ->
        Pair(query, sortOrder)
    }.flatMapLatest { (query, sortOrder) ->
        if (query.isBlank()) {
            flowOf(null)
        } else {
            songRepository
                .searchSongs(query)
                .map { it.sortedFor(sortOrder) }
                .flowOn(defaultDispatcher)
        }
    }

private fun List<Song>.sortedFor(sortOrder: SortOrder): List<Song> =
    when (sortOrder) {
        SortOrder.BY_TITLE -> sortedByLocale { it.title }
        SortOrder.BY_ARTIST -> sortedByLocale { it.artist }
        SortOrder.BY_ALBUM -> sortedByLocale { it.album }
        SortOrder.BY_DURATION -> sortedBy { it.duration }
        SortOrder.BY_DATE_ADDED -> sortedByDescending { it.dateAdded }
        SortOrder.BY_PLAY_COUNT -> sortedByDescending { it.playCount }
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
    wholeLibraryFlow: Flow<WholeLibrary>,
    defaultDispatcher: CoroutineDispatcher,
): Flow<List<Artist>> =
    combine(queryFlow.debounceTyping(), sortOrderFlow) { query, sortOrder ->
        Pair(query, sortOrder)
    }.flatMapLatest { (query, sortOrder) ->
        val artistsFlow =
            if (query.isBlank()) {
                songRepository.getAllArtists()
            } else {
                songRepository
                    .searchArtists(
                        query,
                    )
            }
        when (sortOrder) {
            SortOrder.BY_ARTIST ->
                artistsFlow.map { artists -> artists.sortedByLocale { it.name } }
            SortOrder.BY_PLAY_COUNT -> {
                val playsFlow = wholeLibraryFlow.map { it.songs.playsByArtist() }
                combine(artistsFlow, playsFlow.distinctUntilChanged()) { artists, plays ->
                    artists.sortedByPlays(plays)
                }
            }
            else -> artistsFlow
        }.flowOn(defaultDispatcher)
    }

/**
 * Total plays per album artist, so over the songs `artist_summaries` counts for the tile (#325).
 * A guest's songs are not in it, although the tile's Play includes them.
 */
private fun List<Song>.playsByArtist(): Map<String, Long> =
    groupingBy { it.albumArtist }.fold(0L) { plays, song -> plays + song.playCount }

/** Most played first. Ties go by name. */
private fun List<Artist>.sortedByPlays(plays: Map<String, Long>): List<Artist> =
    sortedWith(
        compareByDescending<Artist> { plays[it.name] ?: 0L }
            .thenBy(localeAwareComparator()) { it.name },
    )
