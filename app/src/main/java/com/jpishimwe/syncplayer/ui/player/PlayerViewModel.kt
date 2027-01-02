package com.jpishimwe.syncplayer.ui.player

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.PlayerRepository
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flatMapLatest
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlayerViewModel
    @Inject
    constructor(
        private val playerRepository: PlayerRepository,
        private val songRepository: SongRepository,
    ) : ViewModel() {
        private companion object {
            // Media3's own maxSeekToPreviousPosition isn't reachable through the MediaController from
            // here, so the "restart current track vs. step to previous" threshold lives here: past
            // this far into the track, skip-previous restarts it; before it, it steps back a track.
            const val RESTART_TRACK_THRESHOLD_MS = 3_000L
        }

        private val currentPlaylistId = MutableStateFlow<Long?>(null)

        val uiState: StateFlow<PlayerUiState> =
            combine(playerRepository.playbackState, currentPlaylistId) { state, playlistId ->
                // A playlist that played to its end is not paused: its row starts it again, where
                // resuming would only replay its last song.
                val ended = state.playbackState == PlaybackState.ENDED
                state.copy(currentPlaylistId = playlistId.takeUnless { ended })
            }.stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000),
                initialValue = PlayerUiState(),
            )

        // Undo state for a swiped-out queue slot. The holder is the ViewModel's, not the sheet's,
        // so it survives the sheet closing; the signal drives the Undo snackbar.
        private var lastRemovedQueueItem: RemovedQueueItem? = null
        private var queueRemovalCounter = 0L
        private val _queueRemovalSignal = MutableStateFlow<QueueRemovalSignal?>(null)
        val queueRemovalSignal: StateFlow<QueueRemovalSignal?> = _queueRemovalSignal.asStateFlow()

        fun consumeQueueRemovalSignal() {
            _queueRemovalSignal.value = null
        }

        private data class RemovedQueueItem(
            val song: Song,
            val index: Int,
        )

        init {
            viewModelScope.launch {
                playerRepository.initialize()
            }
        }

        fun onEvent(event: PlayerEvent) {
            when (event) {
                PlayerEvent.PlayPause -> {
                    togglePlayback()
                }

                PlayerEvent.SkipToNext -> {
                    playerRepository.skipToNext()
                }

                PlayerEvent.SkipToPrevious -> {
                    if (playerRepository.playbackState.value.currentPosition >
                        RESTART_TRACK_THRESHOLD_MS
                    ) {
                        playerRepository.seekTo(0)
                    } else {
                        playerRepository.skipToPrevious()
                    }
                }

                is PlayerEvent.SeekTo -> {
                    playerRepository.seekTo(event.positionMs)
                }

                is PlayerEvent.SeekToQueueItem -> {
                    playerRepository.seekToQueueItem(event.index)
                }

                PlayerEvent.ToggleShuffle -> {
                    playerRepository.toggleShuffle()
                }

                PlayerEvent.ToggleRepeat -> {
                    playerRepository.toggleRepeat()
                }

                is PlayerEvent.PlaySongs -> {
                    if (event.songs.isNotEmpty()) {
                        currentPlaylistId.value = event.playlistId
                        viewModelScope.launch {
                            playerRepository.playSongs(event.songs, event.startIndex)
                        }
                    }
                }

                is PlayerEvent.ShuffleSongs -> {
                    if (event.songs.isNotEmpty()) {
                        currentPlaylistId.value = event.playlistId
                        // Start on a random track — Media3 shuffle only reorders auto-advance, not
                        // the current item, so a fixed index 0 would make "shuffle" always open on
                        // the same song. The whole list is still handed to the player; shuffle mode
                        // owns the ordering from there and the toggle reflects it.
                        val startIndex = event.songs.indices.random()
                        viewModelScope.launch {
                            playerRepository.playSongs(event.songs, startIndex)
                            playerRepository.setShuffle(true)
                        }
                    }
                }

                is PlayerEvent.AddToQueue -> {
                    viewModelScope.launch {
                        playerRepository.addToQueue(event.song)
                    }
                }

                is PlayerEvent.AddSongsToQueue -> {
                    viewModelScope.launch {
                        playerRepository.addSongsToQueue(event.songs)
                    }
                }

                is PlayerEvent.PlayNext -> {
                    viewModelScope.launch { playerRepository.playNext(event.song) }
                }

                is PlayerEvent.PlayNextSongs -> {
                    // Each playNext() inserts right after the current track, so inserting the
                    // block back to front leaves it in its own order. One coroutine, in sequence:
                    // separate launches could interleave at the repository's suspension points.
                    viewModelScope.launch {
                        event.songs.asReversed().forEach { playerRepository.playNext(it) }
                    }
                }

                is PlayerEvent.RemoveQueueItems -> {
                    // A batch has no Undo -- a selection is deliberate -- and a stale single-item
                    // Undo must not offer to re-insert something from before it.
                    lastRemovedQueueItem = null
                    _queueRemovalSignal.value = null
                    viewModelScope.launch {
                        playerRepository.removeFromQueue(event.queueItemIds)
                        // Select all, Remove leaves nothing for a playlist row to resume.
                        if (playerRepository.playbackState.value.queue
                                .isEmpty()
                        ) {
                            currentPlaylistId.value = null
                        }
                    }
                }

                is PlayerEvent.MoveQueueItemsNext -> {
                    val state = playerRepository.playbackState.value
                    val moves =
                        planMoveAfterCurrent(
                            queueIds = state.queue.map { it.id },
                            currentIndex = state.currentQueueIndex,
                            selectedIds = event.queueItemIds,
                        )
                    viewModelScope.launch {
                        moves.forEach {
                            playerRepository.reorderQueue(
                                it.queueItemId,
                                it.toPosition,
                            )
                        }
                    }
                }

                is PlayerEvent.RemoveFromQueue -> {
                    val queue = playerRepository.playbackState.value.queue
                    val index = queue.indexOfFirst { it.id == event.queueItemId }
                    queue.getOrNull(index)?.let { removed ->
                        lastRemovedQueueItem = RemovedQueueItem(removed.song, index)
                        _queueRemovalSignal.value =
                            QueueRemovalSignal(queueRemovalCounter++, removed.song.title)
                    }
                    viewModelScope.launch {
                        playerRepository.removeFromQueue(event.queueItemId)
                    }
                }

                PlayerEvent.UndoQueueRemoval -> {
                    val removed = lastRemovedQueueItem ?: return
                    lastRemovedQueueItem = null
                    _queueRemovalSignal.value = null
                    viewModelScope.launch {
                        playerRepository.insertIntoQueue(removed.song, removed.index)
                    }
                }

                is PlayerEvent.ReorderQueue -> {
                    viewModelScope.launch {
                        playerRepository.reorderQueue(event.queueItemId, event.newPosition)
                    }
                }

                is PlayerEvent.SetRating -> {
                    viewModelScope.launch {
                        val songId = uiState.value.currentSong?.id ?: return@launch
                        songRepository.setRating(songId, event.rating)
                    }
                }

                is PlayerEvent.ClearQueue -> {
                    // The current song plays on, but it is no longer the playlist playing: its row
                    // must start it again rather than pause what is left.
                    currentPlaylistId.value = null
                    viewModelScope.launch {
                        playerRepository.clearQueue()
                    }
                }
            }
        }

        @OptIn(ExperimentalCoroutinesApi::class)
        val currentSongRating: StateFlow<Rating> =
            playerRepository.playbackState
                .map { it.currentSong?.id }
                .distinctUntilChanged()
                .flatMapLatest { songId ->
                    if (songId == null) {
                        flowOf(Rating.NONE)
                    } else {
                        songRepository.getRating(songId)
                    }
                }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000L), Rating.NONE)

        private fun togglePlayback() {
            if (uiState.value.playbackState == PlaybackState.PLAYING) {
                playerRepository.pause()
            } else {
                playerRepository.play()
            }
        }

        // #134 / G4: this is the Activity-scoped owner of PlayerRepository (an activityViewModel(),
        // so onCleared() fires when the Activity is actually finishing -- not on a configuration
        // change, since the ViewModelStore survives rotation). Releasing here, rather than never,
        // is what stops the position tick and the MediaController from outliving the Activity.
        override fun onCleared() {
            super.onCleared()
            playerRepository.release()
        }
    }
