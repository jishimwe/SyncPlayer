package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.StateFlow

interface PlayerRepository {
    val playbackState: StateFlow<PlayerUiState>

    /**
     * The playlist the saved queue was started from, or null. It is saved with the queue, so it
     * outlives the process, and it goes when anything else replaces the queue, in the app or not.
     */
    val playingPlaylistId: Flow<Long?>

    suspend fun initialize()

    /**
     * Releases everything [initialize] built: cancels the internal coroutine scope (which stops
     * the position tick), removes the player listener, and releases the [MediaController][
     * androidx.media3.session.MediaController]. Call this from the owning [ViewModel][
     * androidx.lifecycle.ViewModel]'s `onCleared()` (#134 / G4) — without it the tick and the
     * controller outlive the Activity for the life of the process.
     *
     * Safe to call more than once, and safe to call even if [initialize] never ran. Because this
     * repository is a `@Singleton`, a later [initialize] call (a new Activity reusing the same
     * process) rebuilds a fresh scope and controller from scratch.
     */
    fun release()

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

    /** Plays [songs] as a new queue. [playlistId] is the playlist they are, if they are one. */
    suspend fun playSongs(
        songs: List<Song>,
        startIndex: Int = 0,
        playlistId: Long? = null,
    )

    suspend fun addToQueue(song: Song)

    suspend fun addSongsToQueue(songs: List<Song>)

    suspend fun playNext(song: Song)

    suspend fun removeFromQueue(queueItemId: String)

    /**
     * Removes every slot in [queueItemIds] as one change, with a single write of the saved queue.
     * If the playing slot is among them, the player picks what follows, as for a single removal: the
     * next slot that stays, or a stop at the first one when none follows or under Repeat One (#274).
     */
    suspend fun removeFromQueue(queueItemIds: Set<String>)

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
}
