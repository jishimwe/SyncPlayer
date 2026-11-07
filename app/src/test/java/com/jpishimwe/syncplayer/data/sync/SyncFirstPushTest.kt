package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/**
 * The server is a shared store here (`mergePushesIntoRemote`), so a push is visible to the
 * pull after it. That is what lets these cases fail on the old push-then-pull order (SY-1).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncFirstPushTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val song = hygieneSong(1)
    private val key = rawFingerprint(song)

    private fun serverWith(vararg docs: Pair<String, FirestoreSongMetadata>) =
        FakeSyncRepository().apply {
            mergePushesIntoRemote = true
            remoteSongs = mapOf(*docs)
        }

    @Test
    fun `a fresh device does not zero the server's play count and rating`() =
        runTest {
            val server =
                serverWith(
                    key to
                        FirestoreSongMetadata(
                            playCount = 10,
                            rating = 4,
                            lastPlayed = 900L,
                            lastModified = 800L,
                        ),
                )
            val fresh = HygieneSyncHarness(server)
            fresh.songs.songs = listOf(song)

            assertEquals(SyncOutcome.SUCCESS, fresh.orchestrator.sync())

            assertEquals(10, server.remoteSongs.getValue(key).playCount)
            assertEquals(4, server.remoteSongs.getValue(key).rating)
            assertEquals(
                10,
                fresh.songs.songs
                    .single()
                    .playCount,
            )
        }

    @Test
    fun `a second device with the same untouched library reads the first device's counts`() =
        runTest {
            val server = serverWith()
            val deviceA = HygieneSyncHarness(server)
            deviceA.songs.songs = listOf(song.copy(playCount = 7, lastModified = 500L))
            deviceA.orchestrator.sync()

            val deviceB = HygieneSyncHarness(server)
            deviceB.songs.songs = listOf(song)
            deviceB.orchestrator.sync()

            assertEquals(7, server.remoteSongs.getValue(key).playCount)
            assertEquals(
                7,
                deviceB.songs.songs
                    .single()
                    .playCount,
            )
        }

    @Test
    fun `a fresh device pushes nothing for songs with no plays and no remote document`() =
        runTest {
            val server = serverWith()
            val fresh = HygieneSyncHarness(server)
            fresh.songs.songs = listOf(song)

            fresh.orchestrator.sync()

            assertTrue(server.pushedSongs.isEmpty())
        }

    @Test
    fun `a stale device's lower play count does not overwrite a higher one on the server`() =
        runTest {
            val server =
                serverWith(
                    key to
                        FirestoreSongMetadata(
                            playCount = 50,
                            lastPlayed = 400L,
                            lastModified = 400L,
                        ),
                )
            val stale = HygieneSyncHarness(server, lastSync = 1000L)
            stale.songs.songs =
                listOf(song.copy(playCount = 4, lastPlayed = 2000L, lastModified = 2000L))

            stale.orchestrator.sync()

            assertEquals(50, server.remoteSongs.getValue(key).playCount)
            assertEquals(
                50,
                stale.songs.songs
                    .single()
                    .playCount,
            )
        }

    @Test
    fun `a pre-migration row with plays still reaches an empty server`() =
        runTest {
            val server = serverWith()
            val device = HygieneSyncHarness(server)
            device.songs.songs = listOf(song.copy(playCount = 3))

            device.orchestrator.sync()

            assertEquals(3, server.remoteSongs.getValue(key).playCount)
        }
}
