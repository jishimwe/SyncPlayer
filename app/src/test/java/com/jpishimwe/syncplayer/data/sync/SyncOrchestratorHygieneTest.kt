package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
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

    private lateinit var authRepository: FakeAuthRepository
    private lateinit var syncRepository: FakeSyncRepository
    private lateinit var songDao: FakeSongDao
    private lateinit var aliasDao: FakeArtistAliasDao
    private lateinit var overrideDao: FakeSongOverrideDao
    private lateinit var orchestrator: SyncOrchestrator

    @BeforeEach
    fun setup() {
        authRepository = FakeAuthRepository().apply { emitSignedIn() }
        syncRepository = FakeSyncRepository()
        songDao = FakeSongDao()
        aliasDao = FakeArtistAliasDao()
        overrideDao = FakeSongOverrideDao()
        orchestrator =
            SyncOrchestrator(
                FakeDataStore(),
                CoroutineScope(UnconfinedTestDispatcher()),
                authRepository,
                syncRepository,
                songDao,
                FakePlaylistDao(),
                FakeListeningHistoryDao(),
                aliasDao,
                overrideDao,
            )
    }

    @Test
    fun `sync pushes modified artist aliases`() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity("Variant", "Canonical", lastModified = 500L))

            assertEquals(SyncOutcome.SUCCESS, orchestrator.sync())

            assertEquals(
                listOf("Variant" to "Canonical"),
                syncRepository.pushedAliases.map {
                    it.variant to
                        it.canonical
                },
            )
        }

    @Test
    fun `sync pulls remote artist aliases`() =
        runTest {
            syncRepository.remoteAliases =
                mapOf(
                    "hash" to
                        FirestoreArtistAlias(
                            "RemoteVariant",
                            "RemoteCanonical",
                            lastModified = 1000L,
                        ),
                )

            assertEquals(SyncOutcome.SUCCESS, orchestrator.sync())

            assertEquals("RemoteCanonical", aliasDao.getByVariant("RemoteVariant")?.canonical)
        }

    @Test
    fun `sync pushes a song's override with its metadata`() =
        runTest {
            songDao.songs = listOf(testSong(1))
            overrideDao.upsert(
                SongOverrideEntity(songId = 1L, title = "Fixed", lastModified = 500L),
            )

            orchestrator.sync()

            assertEquals(
                "Fixed",
                syncRepository.pushedOverrides
                    .single()
                    .second
                    ?.title,
            )
        }

    @Test
    fun `hasPendingChanges sees a pending alias alone`() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity("Variant", "Canonical", lastModified = 500L))

            assertTrue(orchestrator.hasPendingChanges())
        }

    private fun testSong(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1,
            duration = 200_000,
            trackNumber = 1,
            year = 2024,
            dateAdded = 1000L,
            contentUri = null,
            albumArtUri = null,
        )
}
