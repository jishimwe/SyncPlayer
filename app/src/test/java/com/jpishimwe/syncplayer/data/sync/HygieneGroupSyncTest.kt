package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/**
 * The hidden and override groups sync on their own clocks, end to end (#150, N2): two
 * [HygieneSyncHarness] devices share one [FakeSyncRepository], which merge-writes like Firestore.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class HygieneGroupSyncTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val server = FakeSyncRepository().apply { mergePushesIntoRemote = true }

    /** The same file on every device -- same raw tags, so the same document. */
    private fun shared(
        id: Long,
        lastModified: Long = 0L,
        hiddenAt: Long = 0L,
    ) = hygieneSong(id, title = "Shared", lastModified = lastModified, hiddenAt = hiddenAt)

    /** A device that has synced once, at t=50, holding the shared song under local [id]. */
    private fun device(id: Long) =
        HygieneSyncHarness(server, lastSync = 50L).apply { songs.songs = listOf(shared(id)) }

    /** #150 scenario 2: A hides, B edits a tag; neither push may erase the other. */
    @Test
    fun `a hide on one device and a tag edit on another both survive a round trip`() =
        runTest {
            val a = device(1)
            val b = device(2) // a different local id for the same file
            a.songs.songs = listOf(shared(1, hiddenAt = 100L))
            b.overrides.upsert(SongOverrideEntity(songId = 2L, title = "Fixed", lastModified = 95L))

            a.orchestrator.sync()
            b.orchestrator.sync()
            a.orchestrator.sync()

            assertEquals(
                100L,
                b.songs.songs
                    .single()
                    .hiddenAt,
            )
            assertEquals("Fixed", a.overrides.getRow(1L)?.title)
            assertEquals(
                100L,
                a.songs.songs
                    .single()
                    .hiddenAt,
            )
            val doc = server.remoteSongs.values.single()
            assertEquals(100L to "Fixed", doc.hiddenAt to doc.overrideTitle)
        }

    /** N2: a fresh device's first sync leaves another device's hide and tag on the server. */
    @Test
    fun `first sync on a fresh device keeps another device's hide and override`() =
        runTest {
            val a = device(1)
            a.songs.songs = listOf(shared(1, hiddenAt = 100L))
            a.overrides.upsert(
                SongOverrideEntity(songId = 1L, title = "Fixed", lastModified = 100L),
            )
            a.orchestrator.sync()

            val fresh = HygieneSyncHarness(server).apply { songs.songs = listOf(shared(9)) }
            fresh.orchestrator.sync()

            val doc = server.remoteSongs.values.single()
            assertEquals(100L to "Fixed", doc.hiddenAt to doc.overrideTitle)
            assertEquals(
                100L,
                fresh.songs.songs
                    .single()
                    .hiddenAt,
            )
            assertEquals("Fixed", fresh.overrides.getRow(9L)?.title)
        }

    /** A play pushes the metadata group only -- the hidden group on the server is untouched. */
    @Test
    fun `a play does not write the hidden group`() =
        runTest {
            val a = device(1)
            a.songs.songs = listOf(shared(1, lastModified = 500L).copy(playCount = 3))

            a.orchestrator.sync()

            assertEquals(
                setOf("playCount", "rating", "lastPlayed", "lastModified"),
                server.pushedSongs
                    .single()
                    .second.keys,
            )
        }

    /** #149: set, sync, clear, sync -- the clear reaches the server and the other device. */
    @Test
    fun `clearing an override reaches the server and another device`() =
        runTest {
            val a = device(1)
            val b = device(2)
            a.overrides.upsert(
                SongOverrideEntity(songId = 1L, title = "Fixed", lastModified = 100L),
            )
            a.orchestrator.sync()
            b.orchestrator.sync()
            assertEquals(
                "Fixed",
                b.overrides
                    .get(2L)
                    .first()
                    ?.title,
            )

            // The clear lands after A's last sync, which stored the real clock as lastSync.
            a.overrides.tombstone(1L, at = System.currentTimeMillis() + 1_000)
            a.changes.record(SyncChange.SONG_OVERRIDE, "1")
            a.orchestrator.sync()
            b.orchestrator.sync()

            val doc = server.remoteSongs.values.single()
            assertEquals(null, doc.overrideTitle)
            assertEquals(a.overrides.getRow(1L)?.lastModified, doc.overrideModifiedAt)
            assertEquals(null, b.overrides.get(2L).first())
            assertEquals(doc.overrideModifiedAt, b.overrides.getRow(2L)?.deletedAt)
        }
}
