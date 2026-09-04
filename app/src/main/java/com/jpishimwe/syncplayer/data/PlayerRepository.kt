package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import kotlinx.coroutines.flow.StateFlow

interface PlayerRepository {
    val playbackState: StateFlow<PlayerUiState>

    suspend fun initialize()

    fun play()

    fun pause()

    fun skipToNext()

    fun skipToPrevious()

    fun seekTo(positionMs: Long)

    fun toggleShuffle()

    /** Sets shuffle mode explicitly, so a "shuffle" action can play an ordered list and let the
     *  player own the ordering (rather than pre-shuffling the list and leaving the toggle off). */
    fun setShuffle(enabled: Boolean)

    fun toggleRepeat()

    suspend fun playSongs(
        songs: List<Song>,
        startIndex: Int = 0,
    )

    suspend fun addToQueue(song: Song)

    suspend fun addSongsToQueue(songs: List<Song>)

    suspend fun playNext(song: Song)

    suspend fun removeFromQueue(queueItemId: String)

    /** Re-inserts [song] as a new queue slot at [index] (clamped). Used to undo a removal. */
    suspend fun insertIntoQueue(
        song: Song,
        index: Int,
    )

    suspend fun reorderQueue(
        queueItemId: String,
        newPosition: Int,
    )

    fun seekToQueueItem(index: Int)

    suspend fun clearQueue()

    suspend fun restoreSavedState(
        queueIndex: Int,
        positionMs: Long,
        repeatMode: RepeatMode,
        shuffleEnabled: Boolean,
    )
}
