package com.jpishimwe.syncplayer.ui.player

import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song

sealed interface PlayerEvent {
    data object PlayPause : PlayerEvent

    data object SkipToNext : PlayerEvent

    data object SkipToPrevious : PlayerEvent

    data class SeekTo(
        val positionMs: Long,
    ) : PlayerEvent

    data class SeekToQueueItem(
        val index: Int,
    ) : PlayerEvent

    data object ToggleShuffle : PlayerEvent

    data object ToggleRepeat : PlayerEvent

    data object ClearQueue : PlayerEvent

    /** [playlistId] is the playlist [songs] is played as, which marks it as the one playing. */
    data class PlaySongs(
        val songs: List<Song>,
        val startIndex: Int = 0,
        val playlistId: Long? = null,
    ) : PlayerEvent

    /**
     * Plays [songs] in order and turns shuffle mode on, so the player owns the shuffled ordering
     * and the shuffle toggle reflects it (and can un-shuffle). Replaces callers pre-shuffling the
     * list and leaving the toggle off.
     */
    data class ShuffleSongs(
        val songs: List<Song>,
        val playlistId: Long? = null,
    ) : PlayerEvent

    data class AddToQueue(
        val song: Song,
    ) : PlayerEvent

    data class AddSongsToQueue(
        val songs: List<Song>,
    ) : PlayerEvent

    data class PlayNext(
        val song: Song,
    ) : PlayerEvent

    /** Select mode's "Play next" on library songs: the block follows the current track in order. */
    data class PlayNextSongs(
        val songs: List<Song>,
    ) : PlayerEvent

    data class RemoveFromQueue(
        val queueItemId: String,
    ) : PlayerEvent

    /** The queue's select-mode Remove. One batch, no per-item Undo. */
    data class RemoveQueueItems(
        val queueItemIds: Set<String>,
    ) : PlayerEvent

    /** The queue's select-mode Play next: [queueItemIds] move after the current track as a block. */
    data class MoveQueueItemsNext(
        val queueItemIds: Set<String>,
    ) : PlayerEvent

    data object UndoQueueRemoval : PlayerEvent

    data class ReorderQueue(
        val queueItemId: String,
        val newPosition: Int,
    ) : PlayerEvent

    data class SetRating(
        val rating: Rating,
    ) : PlayerEvent
}
