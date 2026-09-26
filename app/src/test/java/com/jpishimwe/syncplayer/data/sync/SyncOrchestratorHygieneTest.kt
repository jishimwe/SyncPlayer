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
                device.syncRepository.pushedOverrides
                    .single()
                    .second
                    ?.title,
            )
        }

    @Test
    fun `hasPendingChanges sees a pending alias alone`() =
        runTest {
            device.aliases.upsert(ArtistAliasEntity("Variant", "Canonical", lastModified = 500L))

            assertTrue(device.orchestrator.hasPendingChanges())
        }
}
