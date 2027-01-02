package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.MergedArtistRepository
import com.jpishimwe.syncplayer.data.SongRepositoryImpl
import com.jpishimwe.syncplayer.data.local.AliasStateDao
import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncChangeDao
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Undoing a merge works on the facts in `alias_state`, not on the table shown, which leaves some of
 * them out (#154). The edits and the projection are the real ones, over tables in memory.
 */
class AliasUndoTest {
    private val facts = mutableListOf<AliasStateRow>()
    private val display = FakeArtistAliasDao()
    private val changes = mockk<SyncChangeDao>(relaxed = true)
    private val states =
        mockk<AliasStateDao> {
            coEvery { put(any()) } answers {
                val row = firstArg<AliasStateRow>()
                facts.removeAll {
                    it.account == row.account &&
                        it.writer == row.writer &&
                        it.variant == row.variant
                }
                facts += row
            }
            coEvery { visible(any()) } answers { facts.toList() }
            coEvery { authored(any(), any(), any()) } answers {
                facts.find {
                    it.account == firstArg<String>() &&
                        it.writer == secondArg<String>() &&
                        it.variant == thirdArg<String>()
                }
            }
            coEvery { clearDisplay() } answers { display.aliases.clear() }
        }
    private val db =
        mockk<SyncPlayerDatabase> {
            every { aliasStateDao() } returns states
            every { artistAliasDao() } returns display
            every { syncChangeDao() } returns changes
            every { historySyncDao() } returns mockk { coEvery { device() } returns null }
        }
    private val projection = AliasStateProjection(db)
    private val repository =
        SongRepositoryImpl(
            songDao = mockk(relaxed = true),
            librarySummaryDao = mockk(relaxed = true),
            mediaStoreScanner = mockk(relaxed = true),
            listeningHistoryDao = mockk(relaxed = true),
            reconciler = mockk(relaxed = true),
            artistAliasDao = display,
            songOverrideDao = mockk(relaxed = true),
            songRatingDao = mockk(relaxed = true),
            transactions = FakeTransactionRunner(),
            changes = changes,
            stateEdits = mockk(relaxed = true),
            aliasEdits =
                AliasStateEdits(
                    db,
                    FakeTransactionRunner(),
                    projection,
                    mockk { every { currentUserId } returns null },
                ),
        )
    private val merged = MergedArtistRepository(repository, mockk(), Dispatchers.Unconfined)

    private val shown
        get() =
            display.aliases
                .filter { it.deletedAt == 0L }
                .associate { it.variant to it.canonical }

    /** A merge as a pull from another device stores it. */
    private suspend fun pulled(
        variant: String,
        canonical: String,
        at: Long = System.currentTimeMillis() + 60_000,
    ) {
        facts += AliasStateRow("", "other-device", variant, canonical, at, deleted = false)
        projection.refresh(null)
    }

    @Test
    fun `a merge hidden by a newer opposite one is undone too, so it cannot come back`() =
        runTest {
            repository.mergeArtist("A", "B")
            pulled("B", "A")
            assertEquals(mapOf("B" to "A"), shown)

            merged.undo("A")
            assertEquals(mapOf("B" to "A"), shown)
            merged.undo("B")

            assertEquals(emptyMap<String, String>(), shown)
        }

    @Test
    fun `every spelling is undone at once, each with its own change to send`() =
        runTest {
            repository.mergeArtist("OrelSan", "X")
            pulled("Orelsan", "X")
            repository.mergeArtist("Other", "X")

            repository.unmergeArtist("ORELSAN")

            assertEquals(mapOf("Other" to "X"), shown)
            coVerify(exactly = 2) { changes.record(SyncChange.ARTIST_ALIAS, "OrelSan") }
            coVerify(exactly = 1) { changes.record(SyncChange.ARTIST_ALIAS, "Orelsan") }
        }

    @Test
    fun `a name that is not merged, or no longer, writes nothing`() =
        runTest {
            repository.mergeArtist("A", "B")
            repository.unmergeArtist("A")
            val before = facts.toList()

            repository.unmergeArtist("A")
            repository.unmergeArtist("B")
            repository.unmergeArtist("Never")

            assertEquals(before, facts)
            coVerify(exactly = 2) { changes.record(any(), any()) }
        }
}
