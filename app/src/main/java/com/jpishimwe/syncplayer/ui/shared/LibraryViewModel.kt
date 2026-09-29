package com.jpishimwe.syncplayer.ui.shared

import androidx.annotation.StringRes
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.di.DefaultDispatcher
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.util.sortedByLocale
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

// Task 28c: BY_TITLE/BY_ALBUM used to read as nouns ("Songs", "Albums"), so the strip's active
// sort chip could read "SORT: SONGS". The other four already read correctly.
enum class SortOrder(
    @StringRes val labelRes: Int,
) {
    BY_TITLE(R.string.sort_order_title),
    BY_ARTIST(R.string.sort_order_artist),
    BY_ALBUM(R.string.sort_order_album),
    BY_DURATION(R.string.sort_order_duration),
    BY_DATE_ADDED(R.string.sort_order_date_added),
    BY_PLAY_COUNT(R.string.sort_order_play_count),
}

/**
 * Unfiltered library totals — the `N` in the library strip's `n of N`. [LibraryUiState.Loaded]
 * only ever holds the filtered list, so these come from dedicated `COUNT(*)` queries (task 14c)
 * rather than being derivable from it.
 */
data class LibraryCounts(
    val songCount: Int,
    val albumCount: Int,
    val artistCount: Int,
)

sealed interface LibraryUiState {
    data object Loading : LibraryUiState

    data class Loaded(
        val songs: List<Song>,
        val albums: List<Album>,
        val artists: List<Artist>,
    ) : LibraryUiState {
        /**
         * [songs] grouped by artist name. The Artists tab's tile menu needs one artist's songs
         * per tile; scanning [songs] with `filter` inside each tile was O(artists × songs) and
         * re-ran on every recomposition. Grouped once per [Loaded] instance (lazily, on first
         * tile), then a map lookup. Built from the already-filtered [songs] so an active search
         * query narrows an artist's "Play all" exactly as it did before (GRID-6, issue #42).
         */
        val songsByArtist: Map<String, List<Song>> by lazy { songs.groupBy { it.artist } }
    }

    data class Error(
        val message: String,
    ) : LibraryUiState
}

@HiltViewModel
class LibraryViewModel
    @Inject
    constructor(
        private val songRepository: SongRepository,
        private val artistImageRepository: ArtistImageRepository,
        private val dataStore: DataStore<Preferences>,
        private val libraryScanGate: LibraryScanGate,
        @DefaultDispatcher private val defaultDispatcher: CoroutineDispatcher,
    ) : ViewModel() {
        private companion object {
            val PREF_SELECTED_TAB = intPreferencesKey("library_selected_tab")
        }

        // Null until the DataStore read below lands -- see [selectedTab].
        private val _selectedTab = MutableStateFlow<LibraryTab?>(null)

        init {
            fetchMissingArtistImages()
            viewModelScope.launch {
                val savedOrdinal = dataStore.data.first()[PREF_SELECTED_TAB]
                _selectedTab.value =
                    savedOrdinal
                        ?.let { LibraryTab.entries.getOrElse(it) { LibraryTab.SONGS } }
                        ?: LibraryTab.SONGS
            }
        }

        private val _isRefreshing = MutableStateFlow(false)

        // Per-tab filter query, matching the per-tab sort orders below. A single shared query flow
        // let a filter typed on Songs also narrow Albums/Artists/Faves while appearing to be each
        // tab's own field (issue #67 part 3). Absent key ⇒ empty query for that tab.
        private val _searchQueries = MutableStateFlow<Map<LibraryTab, String>>(emptyMap())
        private val _sortOrder = MutableStateFlow(SortOrder.BY_TITLE)
        private val _albumSortOrder = MutableStateFlow(SortOrder.BY_ALBUM)
        private val _artistSortOrder = MutableStateFlow(SortOrder.BY_ARTIST)
        private val refreshError = MutableStateFlow<String?>(null)

        /**
         * The persisted library tab, restored from DataStore — `null` while that read is still in
         * flight. The nullability is load-bearing, not defensive: `NavGraph` waits for a real value
         * before it starts persisting what its pager settles on, so nothing can write a default
         * back over the tab being restored (#126).
         */
        val selectedTab: StateFlow<LibraryTab?> = _selectedTab.asStateFlow()
        val isRefreshing: StateFlow<Boolean> = _isRefreshing.asStateFlow()
        val searchQueries: StateFlow<Map<LibraryTab, String>> = _searchQueries.asStateFlow()
        val sortOrder: StateFlow<SortOrder> = _sortOrder.asStateFlow()
        val albumSortOrder: StateFlow<SortOrder> = _albumSortOrder.asStateFlow()
        val artistSortOrder: StateFlow<SortOrder> = _artistSortOrder.asStateFlow()

        /** The live filter query for [tab], defaulting to blank when the tab has never been typed in. */
        private fun queryFor(tab: LibraryTab) =
            _searchQueries.map { it[tab].orEmpty() }.distinctUntilChanged()

        @OptIn(ExperimentalCoroutinesApi::class)
        private val songsFlow =
            combine(queryFor(LibraryTab.SONGS), _sortOrder) { query, sortOrder ->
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

        @OptIn(ExperimentalCoroutinesApi::class)
        private val albumsFlow =
            combine(queryFor(LibraryTab.ALBUMS), _albumSortOrder) { query, sortOrder ->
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

        @OptIn(ExperimentalCoroutinesApi::class)
        private val artistsFlow =
            combine(queryFor(LibraryTab.ARTISTS), _artistSortOrder) { query, sortOrder ->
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

        val uiState: StateFlow<LibraryUiState> =
            combine(
                songsFlow,
                albumsFlow,
                artistsFlow,
                refreshError,
            ) { songs, albums, artists, error ->
                if (error != null && songs.isEmpty()) {
                    return@combine LibraryUiState.Error(error)
                } else {
                    LibraryUiState.Loaded(
                        songs,
                        albums,
                        artists,
                    )
                }
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = LibraryUiState.Loading,
            )

        /** Unfiltered totals for the library strip — independent of [_searchQueries] by design. */
        val totalCounts: StateFlow<LibraryCounts> =
            combine(
                songRepository.getSongCount(),
                songRepository.getAlbumCount(),
                songRepository.getArtistCount(),
            ) { songCount, albumCount, artistCount ->
                LibraryCounts(songCount, albumCount, artistCount)
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5_000),
                initialValue = LibraryCounts(0, 0, 0),
            )

        /**
         * Records [tab] as the tab to reopen on. Callers are free to fire this on every pager
         * settle: an unchanged tab returns without touching DataStore, so simply arriving on Home
         * no longer costs a disk write (#130).
         */
        fun selectTab(tab: LibraryTab) {
            if (_selectedTab.value == tab) return
            _selectedTab.value = tab
            viewModelScope.launch {
                dataStore.edit { it[PREF_SELECTED_TAB] = tab.ordinal }
            }
        }

        fun refreshLibrary() {
            viewModelScope.launch {
                _isRefreshing.value = true
                refreshError.value = null
                try {
                    songRepository.refreshLibrary()
                    // Stamped on the success path only (A11) — stamping first and swallowing a
                    // thrown exception (the pre-#94 behaviour) could block rescans for 24h across
                    // restarts on e.g. a revoked permission or an unmounted card.
                    libraryScanGate.markScanned(System.currentTimeMillis())
                } catch (e: Exception) {
                    refreshError.value = e.message ?: "Unknown error"
                } finally {
                    _isRefreshing.value = false
                }
            }
        }

        fun onAppResumed() {
            viewModelScope.launch {
                val now = System.currentTimeMillis()
                if (libraryScanGate.isDue(now, LibraryScanGate.SCAN_GATE_INTERVAL_MS)) {
                    refreshLibrary()
                }
            }
        }

        fun getSongsByAlbum(key: AlbumKey): Flow<List<Song>> = songRepository.getSongsByAlbum(key)

        fun getSongsByArtist(artist: String): Flow<List<Song>> =
            songRepository.getSongsByArtist(artist)

        fun getAlbumsByArtist(artist: String): Flow<List<Album>> =
            songRepository.getAlbumsByArtist(artist)

        fun getArtistByName(artistName: String): Flow<Artist?> =
            songRepository.getArtistByName(artistName)

        fun onSearchQueryChanged(
            tab: LibraryTab,
            query: String,
        ) {
            _searchQueries.update { it + (tab to query) }
        }

        fun onSortOrder(order: SortOrder) {
            _sortOrder.value = order
        }

        fun onAlbumSortOrder(order: SortOrder) {
            _albumSortOrder.value = order
        }

        fun onArtistSortOrder(order: SortOrder) {
            _artistSortOrder.value = order
        }

        private var fetchArtistImagesJob: Job? = null

        fun fetchMissingArtistImages() {
            fetchArtistImagesJob?.cancel()
            fetchArtistImagesJob =
                viewModelScope.launch {
                    // Wait until artists are actually loaded (non-empty after scan)
                    val artists =
                        songRepository
                            .getAllArtists()
                            .filter { it.isNotEmpty() }
                            .first()
                    // Call repo for every artist — it returns immediately for cached entries
                    for (artist in artists) {
                        try {
                            artistImageRepository.getArtistImageUrl(artist.name)
                        } catch (_: Exception) {
                            // Skip failed fetches — don't abort remaining artists
                        }
                        delay(1_000) // throttle: 1 req/sec to respect Deezer rate limits
                    }
                }
        }
    }
