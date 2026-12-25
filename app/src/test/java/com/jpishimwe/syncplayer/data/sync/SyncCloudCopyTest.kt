package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/**
 * #233: the full comparison sends what the cloud lacks and nothing else. Sending a copy the cloud
 * already holds would overwrite an edit another device made between this one's pull and push.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncCloudCopyTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()

        private const val SYNCED_AT = 500L
        private const val EDITED_AT = 5_000L
    }

    private val server = FakeSyncRepository().apply { mergePushesIntoRemote = true }
    private val device = HygieneSyncHarness(server, lastSync = 1000L, fullCompareDone = false)
    private val song =
        hygieneSong(1, lastModified = SYNCED_AT, hiddenAt = SYNCED_AT)
            .copy(playCount = 3, rating = 2, lastPlayed = SYNCED_AT)
    private val key = rawFingerprint(song)
    private val override =
        SongOverrideEntity(songId = 1L, title = "Title", lastModified = SYNCED_AT)
    private val alias = ArtistAliasEntity("Variant", "Canonical", lastModified = SYNCED_AT)

    private val cloudSong =
        FirestoreSongMetadata(
            playCount = 3,
            rating = 2,
            lastPlayed = SYNCED_AT,
            lastModified = SYNCED_AT,
            hiddenAt = SYNCED_AT,
            hiddenModifiedAt = SYNCED_AT,
            overrideTitle = "Title",
            overrideModifiedAt = SYNCED_AT,
        )
    private val cloudAlias = FirestoreArtistAlias("Variant", "Canonical", SYNCED_AT)

    @BeforeEach
    fun fillDevice() =
        runTest {
            device.songs.songs = listOf(song)
            device.overrides.upsert(override)
            device.aliases.upsert(alias)
        }

    private fun fillCloud() {
        server.remoteSongs = mapOf(key to cloudSong)
        server.remoteAliases = mapOf("Variant" to cloudAlias)
    }

    /** Syncs while another device changes the cloud song from [cloudSong] to [edited]. */
    private suspend fun syncWhileCloudBecomes(edited: FirestoreSongMetadata) {
        fillCloud()
        server.afterPull = { server.remoteSongs = mapOf(key to edited) }
        assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())
        assertEquals(edited, server.remoteSongs.getValue(key))
    }

    @Test
    fun `another device's rating between the pull and the push survives`() =
        runTest { syncWhileCloudBecomes(cloudSong.copy(rating = 5, lastModified = EDITED_AT)) }

    @Test
    fun `another device's un-hide between the pull and the push survives`() =
        runTest {
            syncWhileCloudBecomes(cloudSong.copy(hiddenAt = 0L, hiddenModifiedAt = EDITED_AT))
        }

    @Test
    fun `another device's tag edit between the pull and the push survives`() =
        runTest {
            syncWhileCloudBecomes(
                cloudSong.copy(overrideTitle = "Newer", overrideModifiedAt = EDITED_AT),
            )
        }

    @Test
    fun `another device's artist merge between the pull and the push survives`() =
        runTest {
            fillCloud()
            val edited = cloudAlias.copy(canonical = "Newer", lastModified = EDITED_AT)
            server.afterPull = { server.remoteAliases = mapOf("Variant" to edited) }

            assertEquals(SyncOutcome.SUCCESS, device.orchestrator.sync())

            assertEquals(edited, server.remoteAliases.getValue("Variant"))
        }

    @Test
    fun `a missed edit to one group is sent without the others`() =
        runTest {
            fillCloud()
            server.remoteSongs =
                mapOf(key to cloudSong.copy(hiddenAt = 0L, hiddenModifiedAt = 100L))

            device.orchestrator.sync()

            assertEquals(
                mapOf<String, Any?>("hiddenAt" to SYNCED_AT, "hiddenModifiedAt" to SYNCED_AT),
                server.pushedSongs.single().second,
            )
        }

    @Test
    fun `missed edits replace the cloud's older copies in every group`() =
        runTest {
            server.remoteSongs =
                mapOf(
                    key to
                        FirestoreSongMetadata(
                            rating = 1,
                            lastModified = 100L,
                            hiddenModifiedAt = 100L,
                            overrideTitle = "Old",
                            overrideModifiedAt = 100L,
                        ),
                )
            server.remoteAliases = mapOf("Variant" to FirestoreArtistAlias("Variant", "Old", 100L))

            device.orchestrator.sync()

            assertEquals(cloudSong, server.remoteSongs.getValue(key))
            assertEquals(cloudAlias, server.remoteAliases.getValue("Variant"))
        }

    @Test
    fun `every group the cloud lacks is sent`() =
        runTest {
            device.orchestrator.sync()

            assertEquals(cloudSong, server.remoteSongs.getValue(key))
            assertEquals(cloudAlias, server.remoteAliases.getValue("Variant"))
        }

    @Test
    fun `a second file with the same tags does not send its lower play count`() =
        runTest {
            // Both files map to one document and a pull merges it into the last row only. That
            // row matching the cloud must not leave the other row's values to be sent.
            fillCloud()
            device.songs.songs = listOf(song.copy(id = 9, playCount = 1, lastModified = 1L), song)

            device.orchestrator.sync()

            assertTrue(server.pushedSongs.isEmpty())
            assertEquals(cloudSong, server.remoteSongs.getValue(key))
        }

    @Test
    fun `edits to one file are sent although a second file with the same tags matches the cloud`() =
        runTest {
            fillCloud()
            val edited =
                song.copy(
                    id = 9,
                    playCount = 1,
                    rating = 5,
                    lastModified = EDITED_AT,
                    hiddenAt = 0L,
                    hiddenModifiedAt = EDITED_AT,
                )
            device.songs.songs = listOf(edited, song)
            device.overrides.upsert(
                SongOverrideEntity(songId = 9L, title = "Newer", lastModified = EDITED_AT),
            )

            device.orchestrator.sync()

            assertEquals(
                cloudSong.copy(
                    rating = 5,
                    lastModified = EDITED_AT,
                    hiddenAt = 0L,
                    hiddenModifiedAt = EDITED_AT,
                    overrideTitle = "Newer",
                    overrideModifiedAt = EDITED_AT,
                ),
                server.remoteSongs.getValue(key),
            )
        }

    @Test
    fun `an old play of an unrated second file does not erase the rating`() =
        runTest {
            fillCloud()
            // Newer than the rating, but from before the last sync at 1000.
            val played = song.copy(id = 9, rating = 0, lastPlayed = 900L, lastModified = 900L)
            device.songs.songs = listOf(played, song)

            device.orchestrator.sync()

            assertEquals(2, server.remoteSongs.getValue(key).rating)
        }

    @Test
    fun `clearing the rating of one of two files with the same tags is sent`() =
        runTest {
            fillCloud()
            val cleared = song.copy(id = 9, rating = 0, lastModified = EDITED_AT)
            device.songs.songs = listOf(cleared, song)

            device.orchestrator.sync()

            assertEquals(
                cloudSong.copy(rating = 0, lastModified = EDITED_AT),
                server.remoteSongs.getValue(key),
            )
        }

    @Test
    fun `an older edit to a second file does not replace a newer one in the cloud`() =
        runTest {
            fillCloud()
            val newer = cloudSong.copy(rating = 4, lastModified = EDITED_AT)
            server.remoteSongs = mapOf(key to newer)
            val older = song.copy(id = 9, rating = 5, lastModified = 2_000L)
            device.songs.songs = listOf(older, song)

            device.orchestrator.sync()

            assertEquals(newer, server.remoteSongs.getValue(key))
        }
}
