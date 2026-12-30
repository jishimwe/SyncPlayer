package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.SyncChange
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class SyncChangeDuringSyncTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    @Test
    fun `an edit during upload stays pending and a second run cannot overlap`() =
        runTest {
            val device = HygieneSyncHarness()
            val local = hygieneSong(1).copy(rating = 1)
            device.songs.songs = listOf(local)
            device.changes.record(SyncChange.SONG_RATING, "1")
            val uploading = CompletableDeferred<Unit>()
            val resume = CompletableDeferred<Unit>()
            device.syncRepository.beforeSongPush = {
                uploading.complete(Unit)
                resume.await()
            }
            val first = async { device.orchestrator.sync() }
            uploading.await()

            device.songs.songs = listOf(local.copy(rating = 5))
            device.changes.record(SyncChange.SONG_RATING, "1")
            assertEquals(SyncOutcome.SKIPPED_TOO_SOON, device.orchestrator.sync())
            resume.complete(Unit)
            assertEquals(SyncOutcome.SUCCESS, first.await())
            assertTrue(device.changes.hasPending())
            assertEquals(1, device.syncRepository.pushSongCallCount)

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())
            assertEquals(
                listOf(1, 5),
                device.syncRepository.pushedSongs.map { it.second["rating"] },
            )
            assertFalse(device.changes.hasPending())
        }

    @Test
    fun `a cancelled history upload can be retried with a new play`() =
        runTest {
            val server = FakeSyncRepository().apply { mergePushesIntoRemote = true }
            val device = HygieneSyncHarness(server)
            val other = HygieneSyncHarness(server)
            val local = hygieneSong(1)
            device.songs.songs = listOf(local)
            other.songs.songs = listOf(local.copy(id = 2))
            device.history.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 1))
            val uploaded = CompletableDeferred<Unit>()
            server.afterHistoryPush = {
                uploaded.complete(Unit)
                CompletableDeferred<Unit>().await()
            }
            val first = async { device.orchestrator.sync() }
            uploaded.await()
            device.history.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 2))
            first.cancelAndJoin()
            assertTrue(device.orchestrator.syncStatus.value is SyncStatus.Idle)
            assertEquals(2, device.history.pendingForSync().size)

            server.afterHistoryPush = {}
            other.orchestrator.sync()
            device.orchestrator.sync()
            assertEquals(listOf(1L, 2L), server.remoteHistory.map { it.playedAt }.sorted())
            assertTrue(device.history.pendingForSync().isEmpty())
        }

    @Test
    fun `a newer playlist edit keeps its note when the older revision is confirmed`() =
        runTest {
            val device = HygieneSyncHarness()
            val playlist =
                PlaylistEntity(
                    id = 1,
                    name = "First",
                    createdAt = 0,
                    remoteId = "shared",
                    lastModified = 1,
                )
            device.playlists.playlists = listOf(playlist)
            device.edits.record(1, "rename", "First")
            device.syncRepository.beforePlaylistPush = {
                device.playlists.playlists =
                    listOf(playlist.copy(name = "Second", lastModified = 2))
                device.edits.record(1, "rename", "Second")
            }
            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())
            assertEquals(listOf("Second"), device.notes.forPlaylist(1).map { it.value })
            assertTrue(device.changes.hasPending())
        }
}
