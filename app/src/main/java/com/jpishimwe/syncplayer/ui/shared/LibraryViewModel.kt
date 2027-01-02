package com.jpishimwe.syncplayer.ui.shared

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.ArtistImageRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.di.DefaultDispatcher
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.navigation.LibraryTab
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import com.jpishimwe.syncplayer.util.logW
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filter
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.shareIn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import javax.inject.Inject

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

        // Shared by the song list and the artists' play counts, so the library is read once.
        private val wholeLibraryFlow =
            wholeLibraryFlow(songRepository, _sortOrder, defaultDispatcher)
                .shareIn(
                    scope = viewModelScope,
                    started = SharingStarted.WhileSubscribed(replayExpirationMillis = 0),
                    replay = 1,
                )

        private val songMatchesFlow =
            librarySongMatchesFlow(
                songRepository = songRepository,
                queryFlow = queryFor(LibraryTab.SONGS),
                sortOrderFlow = _sortOrder,
                defaultDispatcher = defaultDispatcher,
            )

        private val albumsFlow =
            libraryAlbumsFlow(
                songRepository = songRepository,
                queryFlow = queryFor(LibraryTab.ALBUMS),
                sortOrderFlow = _albumSortOrder,
                defaultDispatcher = defaultDispatcher,
            )

        private val artistsFlow =
            libraryArtistsFlow(
                songRepository = songRepository,
                queryFlow = queryFor(LibraryTab.ARTISTS),
                sortOrderFlow = _artistSortOrder,
                wholeLibraryFlow = wholeLibraryFlow,
                defaultDispatcher = defaultDispatcher,
            )

        val uiState: StateFlow<LibraryUiState> =
            combine(
                wholeLibraryFlow,
                songMatchesFlow,
                albumsFlow,
                artistsFlow,
                refreshError,
            ) { library, songMatches, albums, artists, error ->
                // The library, not the matches: a filter that matches nothing is not a failed load.
                if (error != null && library.songs.isEmpty()) {
                    return@combine LibraryUiState.Error(error)
                } else {
                    LibraryUiState.Loaded(
                        songs = songMatches ?: library.songs,
                        albums = albums,
                        artists = artists,
                        allSongs = library.songs,
                        songsByArtist = library.songsByArtist,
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
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    logE(LogTag.LIBRARY, "Library refresh failed", e)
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
                    val artists =
                        songRepository
                            .getAllArtists()
                            .filter { it.isNotEmpty() }
                            .first()
                    // Every artist: the repository answers from its cache, and paces its requests
                    var failure: Exception? = null
                    for (artist in artists) {
                        try {
                            artistImageRepository.getArtistImageUrl(artist.name)
                        } catch (e: CancellationException) {
                            throw e
                        } catch (e: Exception) {
                            // Skip failed fetches — don't abort remaining artists
                            failure = e
                        }
                    }
                    failure?.let { logW(LogTag.IMAGES, "Some artist pictures were skipped", it) }
                }
        }
    }
