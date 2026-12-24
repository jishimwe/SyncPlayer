package com.jpishimwe.syncplayer.ui.player

import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song

data class PlayerUiState(
    val currentSong: Song? = null,
    val playbackState: PlaybackState = PlaybackState.IDLE,
    val currentPosition: Long = 0L,
    val duration: Long = 0L,
    val queue: List<QueueItem> = emptyList(),
    val currentQueueIndex: Int = -1,
    // The slots a skip would actually land on -- NOT currentQueueIndex +/- 1. The queue is built
    // in timeline order while Media3 shuffle reorders only auto-advance, so arithmetic on the
    // current index names the wrong track the moment shuffle is on. -1 where there is no such
    // item. See PlayerRepositoryImpl.neighbourIndices.
    val nextQueueIndex: Int = -1,
    val previousQueueIndex: Int = -1,
    // Tracks still to play after this one, in PLAY order -- so it agrees with nextQueueIndex
    // above rather than with arithmetic on the timeline. Under repeat-all the queue never ends,
    // and this is then everything but the track playing now. See PlayerRepositoryImpl.
    val upNextCount: Int = 0,
    val isShuffleEnabled: Boolean = false,
    val repeatMode: RepeatMode = RepeatMode.OFF,
    val playbackError: PlaybackError? = null,
    val currentPlaylistId: Long? = null,
    // False until the repository has adopted or restored a session. Tells "no song yet" from
    // "no song".
    val isSessionReady: Boolean = false,
)

/**
 * A one-shot marker that a queue slot was just removed, carried to the queue sheet so it can offer
 * an Undo snackbar. [id] increments on every removal so a second removal of a same-titled track
 * still re-triggers the snackbar's [androidx.compose.runtime.LaunchedEffect].
 */
data class QueueRemovalSignal(
    val id: Long,
    val title: String,
)
