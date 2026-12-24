package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** SY-2: a play is one `(song, playedAt)` row locally and one document remotely. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncHistoryDedupeTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val song = hygieneSong(1)
    private val key = rawFingerprint(song)

    private fun play(
        playedAt: Long,
        id: Long = 0,
    ) = ListeningHistoryEntity(id = id, songId = 1L, playedAt = playedAt)

    private fun server() = FakeSyncRepository().apply { mergePushesIntoRemote = true }

    private fun HygieneSyncHarness.rows() = history.history.map { it.playedAt }.sorted()

    @Test
    fun `events the device already pushed are not stored twice when pulled back`() =
        runTest {
            // The server already holds this device's plays: an earlier push landed but the
            // sync died before it saved its cursor, so lastSync is still 0.
            val server = server()
            server.remoteHistory =
                listOf(FirestoreHistoryEvent(key, 100L), FirestoreHistoryEvent(key, 200L))
            val device = HygieneSyncHarness(server)
            device.songs.songs = listOf(song)
            device.history.history = listOf(play(100L, id = 1), play(200L, id = 2))

            device.orchestrator.sync()

            assertEquals(listOf(100L, 200L), device.rows())
            assertEquals(2, server.remoteHistory.size)
        }

    @Test
    fun `a play of one of two files with the same tags is not copied to the other`() =
        runTest {
            // A pull finds the last of the two rows, but the play belongs to the first.
            val server = server()
            server.remoteHistory = listOf(FirestoreHistoryEvent(key, 100L))
            val device = HygieneSyncHarness(server)
            device.songs.songs = listOf(song, song.copy(id = 2))
            device.history.history = listOf(play(100L, id = 1))

            device.orchestrator.sync()

            assertEquals(listOf(play(100L, id = 1)), device.history.history)
        }

    @Test
    fun `events pulled from another device are not pushed back`() =
        runTest {
            val server = server()
            server.remoteHistory =
                listOf(FirestoreHistoryEvent(key, 100L), FirestoreHistoryEvent(key, 200L))
            val device = HygieneSyncHarness(server)
            device.songs.songs = listOf(song)

            device.orchestrator.sync()

            assertEquals(listOf(100L, 200L), device.rows())
            assertTrue(server.pushedHistoryEvents.isEmpty())
        }

    @Test
    fun `two remote documents for one play become one local row`() =
        runTest {
            val server = FakeSyncRepository()
            server.remoteHistory =
                listOf(FirestoreHistoryEvent(key, 100L), FirestoreHistoryEvent(key, 100L))
            val device = HygieneSyncHarness(server)
            device.songs.songs = listOf(song)

            device.orchestrator.sync()

            assertEquals(listOf(100L), device.rows())
        }

    @Test
    fun `a sync removes duplicate rows already in the local table`() =
        runTest {
            val device = HygieneSyncHarness(server())
            device.songs.songs = listOf(song)
            device.history.history =
                listOf(play(100L, id = 1), play(100L, id = 2), play(300L, id = 3))

            device.orchestrator.sync()

            assertEquals(listOf(100L, 300L), device.rows())
        }

    @Test
    fun `pushing the same play twice leaves one document and one row`() =
        runTest {
            val server = server()
            val device = HygieneSyncHarness(server)
            device.songs.songs = listOf(song)
            val playedAt = System.currentTimeMillis()
            device.history.history = listOf(play(playedAt, id = 1))

            // The stored time sits a little before the sync's start, so the second sync sends the
            // play again (#233).
            device.orchestrator.sync()
            device.orchestrator.sync()

            assertEquals(2, server.pushHistoryCallCount)
            assertEquals(listOf(FirestoreHistoryEvent(key, playedAt)), server.remoteHistory)
            assertEquals(listOf(playedAt), device.rows())
        }

    @Test
    fun `a local play reaches the server once and a later device reads it once`() =
        runTest {
            val server = server()
            val deviceA = HygieneSyncHarness(server)
            deviceA.songs.songs = listOf(song)
            deviceA.history.history = listOf(play(100L, id = 1))
            deviceA.orchestrator.sync()

            val deviceB = HygieneSyncHarness(server)
            deviceB.songs.songs = listOf(song)
            deviceB.orchestrator.sync()

            assertEquals(1, server.remoteHistory.size)
            assertEquals(listOf(100L), deviceB.rows())
        }
}
