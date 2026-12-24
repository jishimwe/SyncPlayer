package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** #233: an edit made while a push is running is sent by the next sync. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncChangeDuringSyncTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()

        private const val LAST_SYNC = 1000L
    }

    private val server = FakeSyncRepository()
    private val device = HygieneSyncHarness(server, lastSync = LAST_SYNC)

    /** Modified since [LAST_SYNC], so the first sync has something to push. */
    private val dirtySong = hygieneSong(1, lastModified = 2000L)
    private val idleSong = hygieneSong(2)
    private val playlist =
        PlaylistEntity(id = 7, name = "Before", createdAt = 1L, lastModified = 2000L)

    /** Syncs with [change] made during the push, then syncs again. */
    private suspend fun syncTwice(change: () -> Unit) {
        server.duringPush = change
        assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())
        assertTrue(device.orchestrator.hasPendingChanges())
        assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())
    }

    private fun rateIdleSong(at: Long) {
        device.songs.songs =
            device.songs.songs.map {
                if (it.id == idleSong.id) it.copy(rating = 5, lastModified = at) else it
            }
    }

    private fun lastPushOf(fingerprint: String) =
        server.pushedSongs.lastOrNull { it.first == fingerprint }?.second

    @Test
    fun `a rating is sent by the next sync`() =
        runTest {
            device.songs.songs = listOf(dirtySong, idleSong)

            syncTwice { rateIdleSong(System.currentTimeMillis()) }

            assertEquals(5, lastPushOf(rawFingerprint(idleSong))?.get("rating"))
        }

    @Test
    fun `a rating whose clock was read just before the sync began is sent by the next sync`() =
        runTest {
            // Some writers take the time first and commit later, so the clock can be older
            // than the start of the sync that missed the row.
            device.songs.songs = listOf(dirtySong, idleSong)

            syncTwice { rateIdleSong(System.currentTimeMillis() - 3_000L) }

            assertEquals(5, lastPushOf(rawFingerprint(idleSong))?.get("rating"))
        }

    @Test
    fun `a play is sent by the next sync`() =
        runTest {
            device.songs.songs = listOf(dirtySong)
            val playedAt = System.currentTimeMillis()

            syncTwice {
                device.history.history =
                    listOf(ListeningHistoryEntity(id = 1, songId = 1L, playedAt = playedAt))
            }

            assertEquals(listOf(playedAt), server.pushedHistoryEvents.map { it.playedAt })
        }

    @Test
    fun `a playlist rename is sent by the next sync`() =
        runTest {
            device.playlists.playlists = listOf(playlist.copy(remoteId = "remote-1"))

            syncTwice { rename(System.currentTimeMillis()) }

            assertEquals(listOf("Before", "After"), server.pushedPlaylists.map { it.name })
        }

    @Test
    fun `a rename during the playlist's first push is kept and sent by the next sync`() =
        runTest {
            device.playlists.playlists = listOf(playlist)

            syncTwice { rename(System.currentTimeMillis()) }

            assertEquals(listOf("Before", "After"), server.pushedPlaylists.map { it.name })
            val stored = device.playlists.playlists.single()
            assertEquals("After", stored.name)
            assertEquals(server.pushPlaylistRemoteId, stored.remoteId)
        }

    @Test
    fun `a song added to a playlist is sent by the next sync`() =
        runTest {
            device.songs.songs = listOf(hygieneSong(1), idleSong)
            device.songs.playlistMembers = mapOf(7L to listOf(1L))
            device.playlists.playlists = listOf(playlist.copy(remoteId = "remote-1"))

            syncTwice {
                device.songs.playlistMembers = mapOf(7L to listOf(1L, 2L))
                touch(System.currentTimeMillis())
            }

            assertEquals(
                listOf(listOf(1L), listOf(1L, 2L)),
                server.pushedPlaylistSongs.map { songs -> songs.map { it.id } },
            )
        }

    private fun rename(at: Long) {
        device.playlists.playlists =
            device.playlists.playlists.map { it.copy(name = "After", lastModified = at) }
    }

    private fun touch(at: Long) {
        device.playlists.playlists =
            device.playlists.playlists.map { it.copy(lastModified = at) }
    }
}
