package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException

/** SY-3: a pull reads everything first, then applies it all in one transaction. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncAtomicPullTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val song = hygieneSong(1)
    private val key = rawFingerprint(song)

    private fun serverWithEveryKindOfData() =
        FakeSyncRepository().apply {
            remoteSongs = mapOf(key to FirestoreSongMetadata(playCount = 9, lastModified = 500L))
            remoteHistory = listOf(FirestoreHistoryEvent(key, 100L))
        }

    @Test
    fun `a failed network read part-way applies nothing locally`() =
        runTest {
            val server = serverWithEveryKindOfData()
            server.throwOnPullHistory = IOException("connection dropped")
            val device = HygieneSyncHarness(server)
            device.songs.songs = listOf(song)

            val outcome = device.orchestrator.sync()

            assertEquals(SyncOutcome.FAILED, outcome)
            // Songs were fetched before the history read failed; none of it was written.
            assertEquals(0, device.songs.applySyncDeltaCallCount)
            assertEquals(
                0,
                device.songs.songs
                    .single()
                    .playCount,
            )
            assertTrue(device.history.history.isEmpty())
            assertEquals(0, device.transactions.runCount)
        }

    @Test
    fun `every local write of a pull happens inside one transaction`() =
        runTest {
            val device = HygieneSyncHarness(serverWithEveryKindOfData())
            device.songs.songs = listOf(song)
            val outside = mutableListOf<String>()
            device.songs.onWrite = { if (!device.transactions.active) outside += "song" }
            device.history.onWrite = { if (!device.transactions.active) outside += "history" }

            device.orchestrator.sync()

            assertEquals(
                9,
                device.songs.songs
                    .single()
                    .playCount,
            )
            assertEquals(1, device.history.history.size)
            assertEquals(emptyList<String>(), outside)
            // Pull writes and the separate upload snapshot.
            assertEquals(2, device.transactions.runCount)
        }
}
