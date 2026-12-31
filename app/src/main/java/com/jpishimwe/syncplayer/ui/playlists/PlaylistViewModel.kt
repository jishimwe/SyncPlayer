package com.jpishimwe.syncplayer.ui.playlists

import android.content.ContentResolver
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.PlaylistRepository
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.data.m3u.M3uParser
import com.jpishimwe.syncplayer.data.m3u.M3uSafUtils
import com.jpishimwe.syncplayer.data.m3u.M3uSongResolver
import com.jpishimwe.syncplayer.di.IoDispatcher
import com.jpishimwe.syncplayer.model.Song
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.CoroutineDispatcher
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
import kotlinx.coroutines.withContext
import javax.inject.Inject

@HiltViewModel
class PlaylistViewModel
    @Inject
    constructor(
        private val playlistRepository: PlaylistRepository,
        private val songRepository: SongRepository,
        private val contentResolver: ContentResolver,
        private val m3uSongResolver: M3uSongResolver,
        @IoDispatcher private val ioDispatcher: CoroutineDispatcher,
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
                    viewModelScope.launch { handleImport(event.uri) }
                }

                is PlaylistEvent.ExportM3u -> {
                    viewModelScope.launch { handleExport(event.playlistId, event.uri) }
                }

                is PlaylistEvent.DismissM3uResult -> {
                    _m3uResult.value = null
                }
            }
        }

        private suspend fun handleImport(uri: Uri) {
            val name = deriveNameFromUri(uri) ?: "Imported Playlist"
            val baseDir = M3uSafUtils.deriveBaseDirectory(uri)
            val entries =
                withContext(ioDispatcher) {
                    runCatching {
                        contentResolver.openInputStream(uri)?.use { M3uParser.parse(it) }
                    }.getOrNull()
                }
            if (entries == null) {
                _m3uResult.value = M3uResult.Failed("Couldn't read the M3U file")
                return
            }
            if (entries.isEmpty()) {
                _m3uResult.value = M3uResult.Failed("The M3U file is empty")
                return
            }
            val resolverResult = m3uSongResolver.resolve(entries, baseDir)
            if (resolverResult.resolved.isEmpty()) {
                _m3uResult.value =
                    M3uResult.Imported(
                        playlistName = name,
                        resolvedCount = 0,
                        unresolvedCount = resolverResult.unresolved.size,
                    )
                return
            }
            val songIds = resolverResult.resolved.map { it.second }
            playlistRepository.importM3uPlaylist(name, songIds)
            _m3uResult.value =
                M3uResult.Imported(
                    playlistName = name,
                    resolvedCount = resolverResult.resolved.size,
                    unresolvedCount = resolverResult.unresolved.size,
                )
        }

        private suspend fun handleExport(
            playlistId: Long,
            uri: Uri,
        ) {
            val songIds = playlistRepository.getSongIdsForPlaylist(playlistId)
            if (songIds.isEmpty()) {
                _m3uResult.value = M3uResult.Failed("Playlist is empty")
                return
            }
            val baseDir = M3uSafUtils.deriveBaseDirectory(uri)
            val entries = m3uSongResolver.getEntriesForSongIds(songIds, baseDir)
            val success =
                withContext(ioDispatcher) {
                    runCatching {
                        contentResolver.openOutputStream(uri)?.use { out ->
                            M3uParser.write(out, entries)
                            true
                        } ?: false
                    }.getOrDefault(false)
                }
            _m3uResult.value =
                if (success) {
                    M3uResult.Exported(songCount = entries.size)
                } else {
                    M3uResult.Failed("Couldn't write the M3U file")
                }
        }

        private fun deriveNameFromUri(uri: Uri): String? {
            val displayName =
                runCatching {
                    contentResolver
                        .query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { cursor ->
                            if (cursor.moveToFirst()) cursor.getString(0) else null
                        }
                }.getOrNull() ?: return null
            return displayName.substringBeforeLast('.').takeIf { it.isNotBlank() } ?: displayName
        }
    }
