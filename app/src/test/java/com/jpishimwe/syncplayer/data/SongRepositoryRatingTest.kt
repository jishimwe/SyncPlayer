package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.SongRatingDao
import com.jpishimwe.syncplayer.data.sync.FakeTransactionRunner
import com.jpishimwe.syncplayer.model.Rating
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** Rating a selection and undoing it (#215), above the DAO. The SQL is in SongRatingDaoTest. */
class SongRepositoryRatingTest {
    private val ratingDao = mockk<SongRatingDao>(relaxed = true)
    private val repository =
        SongRepositoryImpl(
            songDao = mockk(relaxed = true),
            librarySummaryDao = mockk(relaxed = true),
            mediaStoreScanner = mockk(relaxed = true),
            listeningHistoryDao = mockk(relaxed = true),
            reconciler = mockk(relaxed = true),
            artistAliasDao = mockk(relaxed = true),
            songOverrideDao = mockk(relaxed = true),
            songRatingDao = ratingDao,
            transactions = FakeTransactionRunner(),
            changes = mockk(relaxed = true),
            stateEdits = mockk(relaxed = true),
        )

    @Test
    fun `setRatings returns the old ratings under the clock it wrote`() =
        runTest {
            val writtenAt = slot<Long>()
            coEvery { ratingDao.rateAll(listOf(1L, 2L), 4, capture(writtenAt)) } returns
                mapOf(1L to 0, 2L to 5)

            val batch = repository.setRatings(listOf(1L, 2L), Rating.GREAT)

            assertEquals(mapOf(1L to Rating.NONE, 2L to Rating.EXCELLENT), batch.previous)
            assertEquals(Rating.GREAT, batch.rating)
            assertEquals(writtenAt.captured, batch.ratedAt)
        }

    @Test
    fun `restoreRatings is newer than the batch even when the clock has stepped back`() =
        runTest {
            val ratedAt = Long.MAX_VALUE / 2
            val old = mapOf(1L to Rating.FAIR, 2L to Rating.NONE)
            val batch = RatingBatch(old, Rating.GREAT, ratedAt)

            repository.restoreRatings(batch)

            coVerify { ratingDao.restoreAll(mapOf(1L to 2, 2L to 0), 4, ratedAt + 1) }
        }
}
