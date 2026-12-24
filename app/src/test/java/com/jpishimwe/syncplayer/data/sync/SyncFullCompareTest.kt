package com.jpishimwe.syncplayer.data.sync

import androidx.datastore.preferences.core.booleanPreferencesKey
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/**
 * #233: a device that last synced before the fix compares everything once, so changes that were
 * missed long ago still go out -- and doing so damages nothing the cloud already holds.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncFullCompareTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()

        private const val LAST_SYNC = 1000L
        private const val MISSED_AT = 500L
    }

    private val server = FakeSyncRepository().apply { mergePushesIntoRemote = true }
    private val device =
        HygieneSyncHarness(server, lastSync = LAST_SYNC, fullCompareDone = false)
    private val song = hygieneSong(1)
    private val key = rawFingerprint(song)
    private val playlist =
        PlaylistEntity(
            id = 7,
            name = "Mix",
            createdAt = 1L,
            remoteId = "remote-1",
            lastModified = MISSED_AT,
        )

    private suspend fun fullCompareDone() =
        device.dataStore.data.first()[booleanPreferencesKey("full_compare_done")]

    /** A rating, a playlist edit and a play that an earlier sync skipped. */
    private fun missedChanges() {
        device.songs.songs = listOf(song.copy(rating = 4, lastModified = MISSED_AT))
        device.playlists.playlists = listOf(playlist)
        device.history.history =
            listOf(ListeningHistoryEntity(id = 1, songId = 1L, playedAt = MISSED_AT))
    }

    @Test
    fun `changes missed before the last sync are sent once`() =
        runTest {
            missedChanges()

            device.orchestrator.sync()
            device.orchestrator.sync()

            assertEquals(4, server.remoteSongs.getValue(key).rating)
            assertEquals(1, server.pushSongCallCount)
            assertEquals(1, server.pushPlaylistCallCount)
            assertEquals(listOf(MISSED_AT), server.pushedHistoryEvents.map { it.playedAt })
            assertEquals(true, fullCompareDone())
        }

    @Test
    fun `a failed sync moves neither the time nor the flag, and the comparison runs again`() =
        runTest {
            missedChanges()
            server.throwOnPush = RuntimeException("network error")

            assertEquals(SyncOutcome.FAILED, device.orchestrator.sync())

            assertEquals(LAST_SYNC, device.orchestrator.lastSyncTime.value)
            assertNull(fullCompareDone())

            server.throwOnPush = null
            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            assertEquals(4, server.remoteSongs.getValue(key).rating)
            assertEquals(1, server.pushPlaylistCallCount)
            assertEquals(1, server.remoteHistory.size)
            assertTrue(device.orchestrator.lastSyncTime.value > LAST_SYNC)
        }

    @Test
    fun `a playlist keeps the songs this device does not have`() =
        runTest {
            // The cloud copy names a song that is missing here, so this device's own list is short.
            // Sending it back would delete that song on every other device.
            val cloud =
                FirestorePlaylist(
                    name = "Mix",
                    createdAt = 1L,
                    lastModified = MISSED_AT,
                    deletedAt = 0L,
                    songs =
                        listOf(
                            FirestorePlaylistSong(key, 0),
                            FirestorePlaylistSong("only-on-the-phone", 1),
                        ),
                )
            server.remotePlaylists = mapOf("remote-1" to cloud)
            device.songs.songs = listOf(song)
            device.songs.playlistMembers = mapOf(7L to listOf(1L))
            device.playlists.playlists = listOf(playlist)

            device.orchestrator.sync()

            assertEquals(0, server.pushPlaylistCallCount)
        }

    @Test
    fun `a deleted playlist is sent as deleted and a newer cloud copy is left alone`() =
        runTest {
            server.remotePlaylists =
                mapOf(
                    "remote-1" to FirestorePlaylist(name = "Mix", lastModified = 100L),
                    "remote-2" to FirestorePlaylist(name = "Renamed", lastModified = 900L),
                )
            device.playlists.playlists =
                listOf(
                    playlist.copy(deletedAt = MISSED_AT),
                    playlist.copy(id = 8, name = "Older", remoteId = "remote-2"),
                )

            device.orchestrator.sync()

            assertEquals(listOf(MISSED_AT), server.pushedPlaylists.map { it.deletedAt })
            assertEquals(
                "Renamed",
                device.playlists.playlists
                    .single { it.id == 8L }
                    .name,
            )
        }

    @Test
    fun `an older row never moves the cloud's values or clocks back`() =
        runTest {
            val cloud =
                FirestoreSongMetadata(
                    playCount = 3,
                    rating = 4,
                    lastPlayed = 100L,
                    lastModified = 900L,
                    hiddenAt = 0L,
                    hiddenModifiedAt = 900L,
                )
            server.remoteSongs = mapOf(key to cloud)
            // Same counts and rating, older clocks: the case a plain push would send back.
            device.songs.songs =
                listOf(
                    song.copy(
                        playCount = 3,
                        rating = 4,
                        lastPlayed = 100L,
                        lastModified = 0L,
                        hiddenAt = MISSED_AT,
                        hiddenModifiedAt = MISSED_AT,
                    ),
                )

            device.orchestrator.sync()

            assertEquals(cloud, server.remoteSongs.getValue(key))
        }
}
