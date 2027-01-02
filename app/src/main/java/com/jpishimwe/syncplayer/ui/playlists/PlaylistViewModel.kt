package com.jpishimwe.syncplayer.ui.playlists

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.PlaylistRepository
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlaylistViewModel
    @Inject
    constructor(
        private val playlistRepository: PlaylistRepository,
        private val songRepository: SongRepository,
        private val m3uTransfer: PlaylistM3uTransfer,
    ) : ViewModel() {
        @OptIn(ExperimentalCoroutinesApi::class)
        val uiState: StateFlow<PlaylistUiState> =
            playlistRepository
                .getAllPlaylists()
                .flatMapLatest { playlists ->
                    if (playlists.isEmpty()) {
                        flowOf(PlaylistUiState.Loaded(playlists))
                    } else {
                        val artFlows =
                            playlists.map { playlist ->
                                playlistRepository
                                    .getArtUrisForPlaylist(playlist.id)
                                    .map { uris -> playlist.id to uris }
                            }
                        combine(artFlows) { artPairs ->
                            PlaylistUiState.Loaded(
                                playlists = playlists,
                                playlistArtUris = artPairs.toMap(),
                            )
                        }
                    }
                }.stateIn(
                    viewModelScope,
                    SharingStarted.WhileSubscribed(5000),
                    PlaylistUiState.Loading,
                )

        private val _m3uResult = MutableStateFlow<M3uResult?>(null)
        val m3uResult: StateFlow<M3uResult?> = _m3uResult.asStateFlow()

        // Undo state for a removed playlist song. Held on the ViewModel so it outlives the row.
        private var lastRemovedPlaylistSong: RemovedPlaylistSong? = null
        private var songRemovalCounter = 0L
        private val _songRemovalSignal = MutableStateFlow<PlaylistSongRemovalSignal?>(null)
        val songRemovalSignal: StateFlow<PlaylistSongRemovalSignal?> =
            _songRemovalSignal.asStateFlow()

        fun consumeSongRemovalSignal() {
            _songRemovalSignal.value = null
        }

        private data class RemovedPlaylistSong(
            val playlistId: Long,
            val songId: Long,
            val position: Int,
        )

        fun getPlaylistOccurrences(playlistId: Long) =
            playlistRepository.getPlaylistOccurrences(playlistId)

        fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> =
            playlistRepository.getSongsForPlaylist(playlistId)

        fun getAllSongs(): Flow<List<Song>> = songRepository.getAllSongs()

        fun onEvent(event: PlaylistEvent) {
            when (event) {
                is PlaylistEvent.CreatePlaylist -> {
                    viewModelScope.launch {
                        val trimmed = event.name.trim()
                        if (trimmed.isNotBlank()) {
                            playlistRepository.createPlaylist(trimmed)
                        }
                    }
                }

                is PlaylistEvent.CreatePlaylistWithSongs -> {
                    viewModelScope.launch {
                        val trimmed = event.name.trim()
                        if (trimmed.isNotBlank()) {
                            playlistRepository.createPlaylistWithSongs(trimmed, event.songIds)
                        }
                    }
                }

                is PlaylistEvent.RenamePlaylist -> {
                    viewModelScope.launch {
                        val trimmed = event.newName.trim()
                        if (trimmed.isNotBlank()) {
                            playlistRepository.renamePlaylist(
                                playlistId = event.playlistId,
                                newName = trimmed,
                            )
                        }
                    }
                }

                is PlaylistEvent.DeletePlaylist -> {
                    viewModelScope.launch {
                        playlistRepository.deletePlaylist(event.playlistId)
                    }
                }

                is PlaylistEvent.AddSongsToPlaylist -> {
                    viewModelScope.launch {
                        event.songIds.forEach {
                            playlistRepository.addSongToPlaylist(
                                event.playlistId,
                                it,
                            )
                        }
                    }
                }

                is PlaylistEvent.RemoveSongsFromPlaylist -> {
                    viewModelScope.launch {
                        event.songIds.forEach {
                            playlistRepository.removeSongFromPlaylist(
                                event.playlistId,
                                it,
                            )
                        }
                    }
                }

                is PlaylistEvent.RemoveSongFromPlaylist -> {
                    viewModelScope.launch {
                        val songs =
                            playlistRepository.getSongsForPlaylist(event.playlistId).first()
                        val position = songs.indexOfFirst { it.id == event.songId }
                        val title = songs.getOrNull(position)?.title
                        playlistRepository.removeSongFromPlaylist(
                            event.playlistId,
                            event.songId,
                        )
                        if (position >= 0) {
                            lastRemovedPlaylistSong =
                                RemovedPlaylistSong(event.playlistId, event.songId, position)
                            _songRemovalSignal.value =
                                PlaylistSongRemovalSignal(songRemovalCounter++, title.orEmpty())
                        }
                    }
                }

                is PlaylistEvent.UndoSongRemoval -> {
                    val removed = lastRemovedPlaylistSong ?: return
                    lastRemovedPlaylistSong = null
                    _songRemovalSignal.value = null
                    viewModelScope.launch {
                        playlistRepository.addSongToPlaylistAtPosition(
                            removed.playlistId,
                            removed.songId,
                            removed.position,
                        )
                    }
                }

                is PlaylistEvent.ReorderSongs -> {
                    viewModelScope.launch {
                        if (event.occurrenceMove?.let {
                                playlistRepository.movePlaylistOccurrence(event.playlistId, it)
                            } == true
                        ) {
                            return@launch
                        }
                        playlistRepository.reorderSongs(
                            event.playlistId,
                            event.orderedSongIds,
                        )
                    }
                }

                is PlaylistEvent.ImportM3u -> {
                    viewModelScope.launch {
                        _m3uResult.value = m3uTransfer.import(event.uri)
                    }
                }

                is PlaylistEvent.ExportM3u -> {
                    viewModelScope.launch {
                        _m3uResult.value = m3uTransfer.export(event.playlistId, event.uri)
                    }
                }

                is PlaylistEvent.DismissM3uResult -> {
                    _m3uResult.value = null
                }
            }
        }
    }
