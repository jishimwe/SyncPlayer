package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

class FakePlayerRepository : PlayerRepository {
    private val _playbackState = MutableStateFlow(PlayerUiState())
    override val playbackState: StateFlow<PlayerUiState> = _playbackState.asStateFlow()

    private val _playingPlaylistId = MutableStateFlow<Long?>(null)
    override val playingPlaylistId: StateFlow<Long?> = _playingPlaylistId.asStateFlow()

    // Recorded calls for assertions
    var lastSeekPosition: Long? = null
    var playCallCount = 0
    var pauseCallCount = 0
    var skipNextCallCount = 0
    var skipPreviousCallCount = 0
    var lastPlayedSongs: List<Song>? = null
    var lastPlayedStartIndex: Int? = null
    var lastQueuedSong: Song? = null
    var lastQueuedSongs: List<Song>? = null
    var addSongsToQueueCallCount = 0
    var lastPlayNextSong: Song? = null
    var lastRemovedId: String? = null
    val removedBatches = mutableListOf<Set<String>>()
    var insertIntoQueueCallCount = 0
    var lastInsertedSong: Song? = null
    var lastInsertedIndex: Int? = null
    var lastReorderedId: String? = null
    var lastReorderPosition: Int? = null
    var shuffleToggleCount = 0
    var lastSetShuffle: Boolean? = null
    var repeatToggleCount = 0
    var lastSeekToQueueItemIndex: Int? = null
    var clearQueueCallCount = 0
    var initializeCallCount = 0
    var releaseCallCount = 0

    override suspend fun initialize() {
        initializeCallCount++
    }

    override fun release() {
        releaseCallCount++
    }

    override fun play() {
        playCallCount++
    }

    override fun pause() {
        pauseCallCount++
    }

    override fun skipToNext() {
        skipNextCallCount++
    }

    override fun skipToPrevious() {
        skipPreviousCallCount++
    }

    override fun seekTo(positionMs: Long) {
        lastSeekPosition = positionMs
    }

    override fun toggleShuffle() {
        shuffleToggleCount++
    }

    override fun setShuffle(enabled: Boolean) {
        lastSetShuffle = enabled
    }

    override fun toggleRepeat() {
        repeatToggleCount++
    }

    override suspend fun playSongs(
        songs: List<Song>,
        startIndex: Int,
        playlistId: Long?,
    ) {
        lastPlayedSongs = songs
        lastPlayedStartIndex = startIndex
        _playbackState.update { state ->
            state.copy(
                queue = songs.mapIndexed { i, song -> QueueItem(song, i, "played-$i") },
                isSessionReady = true,
            )
        }
        _playingPlaylistId.value = playlistId
    }

    override suspend fun addToQueue(song: Song) {
        lastQueuedSong = song
    }

    override suspend fun addSongsToQueue(songs: List<Song>) {
        addSongsToQueueCallCount++
        lastQueuedSongs = songs
    }

    override suspend fun playNext(song: Song) {
        lastPlayNextSong = song
    }

    override suspend fun removeFromQueue(queueItemId: String) {
        lastRemovedId = queueItemId
        _playbackState.update { state ->
            state.copy(queue = state.queue.filterNot { it.id == queueItemId })
        }
    }

    override suspend fun removeFromQueue(queueItemIds: Set<String>) {
        removedBatches.add(queueItemIds)
        _playbackState.update { state ->
            state.copy(queue = state.queue.filterNot { it.id in queueItemIds })
        }
    }

    override suspend fun insertIntoQueue(
        song: Song,
        index: Int,
    ) {
        insertIntoQueueCallCount++
        lastInsertedSong = song
        lastInsertedIndex = index
        _playbackState.update { state ->
            val list = state.queue.toMutableList()
            val at = index.coerceIn(0, list.size)
            list.add(at, QueueItem(song = song, index = at, id = "restored-${song.id}-$at"))
            state.copy(queue = list)
        }
    }

    override suspend fun reorderQueue(
        queueItemId: String,
        newPosition: Int,
    ) {
        lastReorderedId = queueItemId
        lastReorderPosition = newPosition
    }

    override fun seekToQueueItem(index: Int) {
        lastSeekToQueueItemIndex = index
    }

    override suspend fun clearQueue() {
        clearQueueCallCount++
        _playingPlaylistId.value = null
    }

    // Test helpers
    fun emitState(state: PlayerUiState) {
        _playbackState.value = state
    }
}
