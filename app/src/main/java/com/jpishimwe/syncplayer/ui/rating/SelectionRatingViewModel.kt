package com.jpishimwe.syncplayer.ui.rating

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.jpishimwe.syncplayer.data.RatingBatch
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.model.Rating
import dagger.hilt.android.lifecycle.HiltViewModel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import javax.inject.Inject

/** "Rated N songs", with Undo. [id] makes two equal batches in a row two messages. */
data class RatedSignal(
    val id: Long,
    val songCount: Int,
)

sealed interface SelectionRatingEvent {
    /** Select mode's Rate: opens the star picker for these songs, each counted once. */
    data class PickRating(
        val songIds: List<Long>,
    ) : SelectionRatingEvent

    data object DismissPicker : SelectionRatingEvent

    data class Rate(
        val rating: Rating,
    ) : SelectionRatingEvent

    data object Undo : SelectionRatingEvent

    /** The message has gone, and the chance to undo with it. */
    data object MessageGone : SelectionRatingEvent

    /** The queue sheet covers the app's own snackbar, so while it is open it shows the message. */
    data class QueueOpenChanged(
        val open: Boolean,
    ) : SelectionRatingEvent
}

/**
 * Rating a whole selection (#215): the songs waiting for a star, the write, and its Undo.
 * Activity-scoped, so it serves every list and the queue, and survives rotation. It never touches
 * the player.
 */
@HiltViewModel
class SelectionRatingViewModel
    @Inject
    constructor(
        private val songRepository: SongRepository,
    ) : ViewModel() {
        private val _pendingSongIds = MutableStateFlow<List<Long>?>(null)
        val pendingSongIds: StateFlow<List<Long>?> = _pendingSongIds.asStateFlow()

        private val _ratedSignal = MutableStateFlow<RatedSignal?>(null)
        val ratedSignal: StateFlow<RatedSignal?> = _ratedSignal.asStateFlow()

        private val _isQueueOpen = MutableStateFlow(false)
        val isQueueOpen: StateFlow<Boolean> = _isQueueOpen.asStateFlow()

        private var lastBatch: RatingBatch? = null
        private var signalCounter = 0L

        fun onEvent(event: SelectionRatingEvent) {
            when (event) {
                is SelectionRatingEvent.PickRating ->
                    _pendingSongIds.value = event.songIds.distinct().ifEmpty { null }
                SelectionRatingEvent.DismissPicker -> _pendingSongIds.value = null
                is SelectionRatingEvent.Rate -> rate(event.rating)
                SelectionRatingEvent.Undo -> undo()
                SelectionRatingEvent.MessageGone -> forgetLastBatch()
                is SelectionRatingEvent.QueueOpenChanged -> _isQueueOpen.value = event.open
            }
        }

        private fun rate(rating: Rating) {
            val songIds = _pendingSongIds.value ?: return
            _pendingSongIds.value = null
            // Before the write, not after: an Undo tapped while this one is running would put the
            // earlier batch's ratings back over it.
            forgetLastBatch()
            viewModelScope.launch {
                val batch = songRepository.setRatings(songIds, rating)
                if (batch.previous.isEmpty()) return@launch
                lastBatch = batch
                _ratedSignal.value = RatedSignal(signalCounter++, batch.previous.size)
            }
        }

        private fun undo() {
            val batch = lastBatch ?: return
            forgetLastBatch()
            viewModelScope.launch { songRepository.restoreRatings(batch) }
        }

        private fun forgetLastBatch() {
            lastBatch = null
            _ratedSignal.value = null
        }
    }
