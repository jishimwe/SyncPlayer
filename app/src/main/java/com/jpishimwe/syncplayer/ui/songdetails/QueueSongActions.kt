package com.jpishimwe.syncplayer.ui.songdetails

import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.jpishimwe.syncplayer.ui.rating.RatedSignal
import com.jpishimwe.syncplayer.ui.rating.SelectionRatingEvent
import com.jpishimwe.syncplayer.ui.rating.SelectionRatingViewModel
import com.jpishimwe.syncplayer.ui.shared.activityViewModel

/**
 * What the queue sheet needs for details and rating (#215). One value, because the sheet is opened
 * from two places -- the mini player and Now Playing -- and both must offer the same.
 */
data class QueueSongActions(
    val onShowDetails: (songId: Long) -> Unit = {},
    val onRate: (songIds: List<Long>) -> Unit = {},
    val ratedSignal: RatedSignal? = null,
    val onUndoRating: () -> Unit = {},
    val onRatedMessageGone: () -> Unit = {},
    /** The sheet is its own window, so while it is open it has to host the rating message. */
    val onOpenChanged: (open: Boolean) -> Unit = {},
)

@Composable
fun rememberQueueSongActions(
    detailsViewModel: SongDetailsViewModel = activityViewModel(),
    ratingViewModel: SelectionRatingViewModel = activityViewModel(),
): QueueSongActions {
    val signal by ratingViewModel.ratedSignal.collectAsStateWithLifecycle()
    return remember(detailsViewModel, ratingViewModel, signal) {
        QueueSongActions(
            onShowDetails = { detailsViewModel.onEvent(SongDetailsEvent.Show(it)) },
            onRate = { ratingViewModel.onEvent(SelectionRatingEvent.PickRating(it)) },
            ratedSignal = signal,
            onUndoRating = { ratingViewModel.onEvent(SelectionRatingEvent.Undo) },
            onRatedMessageGone = { ratingViewModel.onEvent(SelectionRatingEvent.MessageGone) },
            onOpenChanged = { ratingViewModel.onEvent(SelectionRatingEvent.QueueOpenChanged(it)) },
        )
    }
}
