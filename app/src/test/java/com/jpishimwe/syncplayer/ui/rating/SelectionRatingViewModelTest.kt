package com.jpishimwe.syncplayer.ui.rating

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.model.Rating
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class SelectionRatingViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val repository =
        FakeSongRepository().apply {
            setRatingForSong(1L, Rating.NONE)
            setRatingForSong(2L, Rating.FAIR)
            setRatingForSong(3L, Rating.EXCELLENT)
        }
    private val viewModel = SelectionRatingViewModel(repository)

    private fun rate(
        songIds: List<Long>,
        rating: Rating,
    ) {
        viewModel.onEvent(SelectionRatingEvent.PickRating(songIds))
        viewModel.onEvent(SelectionRatingEvent.Rate(rating))
    }

    @Test
    fun `picking opens the picker with each song once, and nothing is written yet`() {
        viewModel.onEvent(SelectionRatingEvent.PickRating(listOf(2L, 1L, 2L)))

        assertEquals(listOf(2L, 1L), viewModel.pendingSongIds.value)
        assertEquals(0, repository.setRatingsCalls.size)
    }

    @Test
    fun `an empty selection opens nothing`() {
        viewModel.onEvent(SelectionRatingEvent.PickRating(emptyList()))

        assertNull(viewModel.pendingSongIds.value)
    }

    @Test
    fun `dismissing the picker rates nothing`() {
        viewModel.onEvent(SelectionRatingEvent.PickRating(listOf(1L)))
        viewModel.onEvent(SelectionRatingEvent.DismissPicker)
        viewModel.onEvent(SelectionRatingEvent.Rate(Rating.GOOD))

        assertNull(viewModel.pendingSongIds.value)
        assertEquals(0, repository.setRatingsCalls.size)
    }

    @Test
    fun `rating writes the whole selection once, closes the picker and counts the songs`() {
        rate(listOf(1L, 2L, 3L), Rating.GOOD)

        assertEquals(
            listOf(listOf(1L, 2L, 3L) to Rating.GOOD),
            repository.setRatingsCalls,
        )
        assertNull(viewModel.pendingSongIds.value)
        assertEquals(3, viewModel.ratedSignal.value?.songCount)
    }

    @Test
    fun `undo gives every song its own old rating back`() =
        runTest {
            rate(listOf(1L, 2L, 3L), Rating.GOOD)

            viewModel.onEvent(SelectionRatingEvent.Undo)

            assertEquals(Rating.NONE, repository.getRating(1L).first())
            assertEquals(Rating.FAIR, repository.getRating(2L).first())
            assertEquals(Rating.EXCELLENT, repository.getRating(3L).first())
            assertNull(viewModel.ratedSignal.value)
        }

    @Test
    fun `undo works once, and not after the message has gone`() {
        rate(listOf(1L), Rating.GOOD)
        viewModel.onEvent(SelectionRatingEvent.Undo)
        viewModel.onEvent(SelectionRatingEvent.Undo)
        assertEquals(1, repository.restoredBatches.size)

        rate(listOf(1L), Rating.GOOD)
        viewModel.onEvent(SelectionRatingEvent.MessageGone)
        viewModel.onEvent(SelectionRatingEvent.Undo)
        assertEquals(1, repository.restoredBatches.size)
    }

    @Test
    fun `an undo tapped while the next batch is being written cannot bring back older ratings`() {
        rate(listOf(1L), Rating.GOOD)
        val gate = CompletableDeferred<Unit>()
        repository.setRatingsGate = gate
        rate(listOf(1L), Rating.POOR)

        viewModel.onEvent(SelectionRatingEvent.Undo)
        gate.complete(Unit)

        assertEquals(0, repository.restoredBatches.size)
        assertEquals(1, viewModel.ratedSignal.value?.songCount)
    }

    @Test
    fun `two equal batches are two messages`() {
        rate(listOf(1L), Rating.GOOD)
        val first = viewModel.ratedSignal.value
        rate(listOf(1L), Rating.GOOD)

        assertNotEquals(first, viewModel.ratedSignal.value)
    }

    @Test
    fun `songs that no longer exist make no message`() {
        rate(listOf(99L), Rating.GOOD)

        assertNull(viewModel.ratedSignal.value)
    }

    @Test
    fun `the queue reports when it covers the app's own message`() {
        viewModel.onEvent(SelectionRatingEvent.QueueOpenChanged(true))
        assertEquals(true, viewModel.isQueueOpen.value)
        viewModel.onEvent(SelectionRatingEvent.QueueOpenChanged(false))
        assertEquals(false, viewModel.isQueueOpen.value)
    }
}
