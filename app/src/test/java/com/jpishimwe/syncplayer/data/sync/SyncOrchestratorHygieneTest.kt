package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** Sync of the library-hygiene state (#93): artist aliases, tag overrides, the hidden flag. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncOrchestratorHygieneTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val device = HygieneSyncHarness()

    @Test
    fun `sync pushes modified artist aliases`() =
        runTest {
            device.aliases.upsert(ArtistAliasEntity("Variant", "Canonical", lastModified = 500L))

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            val pushed = device.syncRepository.pushedAliases.single()
            assertEquals("Variant" to "Canonical", pushed.variant to pushed.canonical)
        }

    @Test
    fun `sync pulls remote artist aliases`() =
        runTest {
            device.syncRepository.remoteAliases =
                mapOf("hash" to FirestoreArtistAlias("RemoteVariant", "RemoteCanonical", 1000L))

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            assertEquals("RemoteCanonical", device.aliases.getByVariant("RemoteVariant")?.canonical)
        }

    @Test
    fun `sync pushes a song's override with its metadata`() =
        runTest {
            device.songs.songs = listOf(hygieneSong(1))
            device.overrides.upsert(
                SongOverrideEntity(songId = 1L, title = "Fixed", lastModified = 500L),
            )

            device.orchestrator.sync()

            assertEquals(
                "Fixed",
                device.syncRepository.pushedSongs
                    .single()
                    .second["overrideTitle"],
            )
        }

    @Test
    fun `hasPendingChanges sees a pending alias alone`() =
        runTest {
            device.aliases.upsert(ArtistAliasEntity("Variant", "Canonical", lastModified = 500L))

            assertTrue(device.orchestrator.hasPendingChanges())
        }

    /** #151: a local A→B meeting a pulled B→C flattens to A→C, B→C. */
    @Test
    fun `a pulled alias that forms a chain is flattened`() =
        runTest {
            device.aliases.upsert(ArtistAliasEntity("A", "B", lastModified = 10L))
            device.syncRepository.remoteAliases = mapOf("h" to FirestoreArtistAlias("B", "C", 20L))

            device.orchestrator.sync()

            val live =
                device.aliases.aliases.filter { it.deletedAt == 0L }.associate {
                    it.variant to
                        it.canonical
                }
            assertEquals(mapOf("A" to "C", "B" to "C"), live)
        }

    /** #151: A→B on one device and B→A on another must not diverge -- both end identical. */
    @Test
    fun `two devices merging a cycle from each end converge`() =
        runTest {
            val server = FakeSyncRepository().apply { mergePushesIntoRemote = true }
            val one = HygieneSyncHarness(server)
            val two = HygieneSyncHarness(server)
            one.aliases.upsert(ArtistAliasEntity("A", "B", lastModified = 10L))
            two.aliases.upsert(ArtistAliasEntity("B", "A", lastModified = 20L))

            repeat(2) {
                one.orchestrator.sync()
                two.orchestrator.sync()
            }

            val content = { h: HygieneSyncHarness ->
                h.aliases.aliases
                    .map {
                        Triple(
                            it.variant,
                            it.canonical,
                            it.deletedAt != 0L,
                        )
                    }.toSet()
            }
            assertEquals(content(one), content(two))
            assertEquals(setOf(Triple("A", "B", true), Triple("B", "A", false)), content(one))
        }

    /** #153: override reads are O(1) per sync, not one per song, on the S4-slow path. */
    @Test
    fun `a sync reads overrides once per snapshot regardless of library size`() =
        runTest {
            val library = (1L..50L).map { hygieneSong(it, lastModified = 500L) }
            device.songs.songs = library
            library.filter { it.id % 5 == 0L }.forEach {
                device.overrides.upsert(
                    SongOverrideEntity(songId = it.id, title = "T", lastModified = 500L),
                )
            }
            device.syncRepository.remoteSongs =
                library.associate { rawFingerprint(it) to FirestoreSongMetadata(lastModified = 1L) }

            device.orchestrator.sync()

            assertEquals(2, device.overrides.readCallCount)
        }
}
