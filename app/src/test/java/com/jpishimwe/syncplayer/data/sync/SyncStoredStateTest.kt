package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.SyncChange
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

class SyncStoredStateTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    @Test
    fun `a playlist with an equal cloud timestamp keeps its note without uploading`() =
        runTest {
            val device = HygieneSyncHarness()
            val local = PlaylistEntity(1, "Local", 0, remoteId = "shared", lastModified = 50)
            device.playlists.playlists = listOf(local)
            device.edits.record(1, "rename", "Local")
            device.syncRepository.remotePlaylists =
                mapOf("shared" to FirestorePlaylist(name = "Remote", lastModified = 50))

            repeat(2) { assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync()) }

            assertEquals(0, device.syncRepository.pushPlaylistCallCount)
            assertEquals(local, device.playlists.playlists.single())
            assertEquals(
                "Local",
                device.notes
                    .forPlaylist(1)
                    .single()
                    .value,
            )
        }

    @Test
    fun `a confirmed identical playlist clears its pending revision without rewriting it`() =
        runTest {
            val device = HygieneSyncHarness()
            val local = PlaylistEntity(1, "Local", 0, remoteId = "shared", lastModified = 50)
            device.playlists.playlists = listOf(local)
            device.edits.record(1, "rename", "Local")
            device.syncRepository.remotePlaylists =
                mapOf("shared" to local.toFirestorePlaylist(emptyList()))

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            assertEquals(0, device.syncRepository.pushPlaylistCallCount)
            assertFalse(device.changes.hasPending())
            assertTrue(device.notes.forPlaylist(1).isEmpty())
        }

    @Test
    fun `twins upload the higher count and the waiting rating including a clear`() =
        runTest {
            val device = HygieneSyncHarness(lastSync = 100)
            device.songs.songs =
                listOf(
                    hygieneSong(
                        1,
                        title = "Twin",
                    ).copy(playCount = 9, rating = 5, lastModified = 90),
                    hygieneSong(
                        2,
                        title = "Twin",
                    ).copy(rating = 0, lastModified = 80, deletedAt = 120),
                )
            device.changes.record(SyncChange.SONG_METADATA, "1")
            device.changes.record(SyncChange.SONG_RATING, "2")

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            val fields =
                device.syncRepository.pushedSongs
                    .single()
                    .second
            assertEquals(9, fields["playCount"])
            assertEquals(0, fields["rating"])
            assertFalse(device.changes.hasPending())
        }

    @Test
    fun `a missing song can upload its rating without lowering the cloud play count`() =
        runTest {
            val device = HygieneSyncHarness(lastSync = 100)
            val missing =
                hygieneSong(1).copy(
                    playCount = 2,
                    rating = 5,
                    lastModified = 100,
                    deletedAt = 120,
                )
            device.songs.songs = listOf(missing)
            device.changes.record(SyncChange.SONG_RATING, "1")
            device.syncRepository.remoteSongs =
                mapOf(
                    rawFingerprint(missing) to
                        FirestoreSongMetadata(playCount = 8, lastModified = 90),
                )

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            val uploaded =
                device.syncRepository.pushedSongs
                    .single()
                    .second
            assertEquals(8, uploaded["playCount"])
            assertEquals(5, uploaded["rating"])
            assertEquals(
                120L,
                device.songs.songs
                    .single()
                    .deletedAt,
            )
        }

    @Test
    fun `notes recovered from a missed edit survive a successful legacy upload`() =
        runTest {
            val device = HygieneSyncHarness(lastSync = 100)
            val local = PlaylistEntity(1, "Local", 0, remoteId = "shared", lastModified = 50)
            val song = hygieneSong(5)
            device.songs.songs = listOf(song)
            device.songs.playlistMembers = mapOf(1L to listOf(song.id))
            device.playlists.playlists = listOf(local)
            device.syncRepository.remotePlaylists =
                mapOf("shared" to FirestorePlaylist(name = "Remote", lastModified = 40))

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            assertEquals(1, device.syncRepository.pushPlaylistCallCount)
            assertFalse(device.changes.hasPending())
            val notes = device.notes.forPlaylist(1)
            assertEquals(listOf("add", "rename", "order"), notes.map { it.operation })
            assertTrue(notes.all { it.retainedForJoin })
        }

    @Test
    fun `normalized aliases still sync so an unmerge leaves fresh devices consistent`() =
        runTest {
            val cloud = FakeSyncRepository().apply { mergePushesIntoRemote = true }
            cloud.remoteAliases =
                mapOf(
                    "A" to FirestoreArtistAlias("A", "B", 2),
                    "B" to FirestoreArtistAlias("B", "C", 3),
                )
            val device = HygieneSyncHarness(cloud)
            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())
            assertEquals("C", cloud.remoteAliases.getValue("A").canonical)
            device.aliases.tombstone("B", 5)
            device.changes.record(SyncChange.ARTIST_ALIAS, "B")
            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            val fresh = HygieneSyncHarness(cloud)
            assertEquals(SyncOutcome.SUCCESS, fresh.orchestrator.sync())
            assertEquals(device.aliases.getByVariant("A"), fresh.aliases.getByVariant("A"))
        }

    @Test
    fun `offline leaves changes pending and the next server read can send them`() =
        runTest {
            val device = HygieneSyncHarness()
            device.songs.songs = listOf(hygieneSong(1).copy(playCount = 1))
            device.changes.record(SyncChange.SONG_METADATA, "1")
            device.syncRepository.throwOnPull = IllegalStateException("offline")

            assertEquals(SyncOutcome.FAILED, device.orchestrator.sync())
            assertTrue(device.changes.hasPending())
            assertEquals(0, device.syncRepository.pushSongCallCount)

            device.syncRepository.throwOnPull = null
            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())
            assertFalse(device.changes.hasPending())
        }
}
