package com.jpishimwe.syncplayer.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class SyncOrchestratorTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()

        // Constructed the same way SyncOrchestrator builds its own key internally — Preferences
        // keys compare by name + type, not reference identity, so this matches it.
        private val KEY_LAST_SYNC_TIME = longPreferencesKey("last_sync_time")
    }

    private lateinit var authRepository: FakeAuthRepository
    private lateinit var syncRepository: FakeSyncRepository
    private lateinit var songDao: FakeSongSyncDao
    private lateinit var playlistDao: FakePlaylistDao
    private lateinit var historyDao: FakeListeningHistoryDao
    private lateinit var artistAliasDao: FakeArtistAliasDao
    private lateinit var songOverrideDao: FakeSongOverrideDao
    private lateinit var dataStore: FakeDataStore
    private lateinit var orchestrator: SyncOrchestrator
    private val transactions = FakeTransactionRunner()
    private val changes = FakeSyncChanges()
    private val notes = FakePlaylistEdits()

    @BeforeEach
    fun setup() {
        authRepository = FakeAuthRepository()
        syncRepository = FakeSyncRepository()
        songDao = FakeSongSyncDao()
        playlistDao = FakePlaylistDao()
        historyDao = FakeListeningHistoryDao()
        artistAliasDao = FakeArtistAliasDao()
        songOverrideDao = FakeSongOverrideDao()
        dataStore = FakeDataStore()
        orchestrator = buildOrchestrator(dataStore)
    }

    // MainDispatcherRule's Dispatchers.Main substitute is private with no accessor, so the
    // orchestrator's @ApplicationScope needs its own fresh UnconfinedTestDispatcher — its eager,
    // immediate dispatch is what lets `init`'s seed and `lastSyncTime`'s Eagerly stateIn settle
    // synchronously within each test, the same pattern LibraryViewModelSavedStateTest uses.
    private fun buildOrchestrator(store: DataStore<Preferences>): SyncOrchestrator {
        val hygiene = HygieneSync(syncRepository, songDao, artistAliasDao, songOverrideDao)
        return SyncOrchestrator(
            store,
            CoroutineScope(UnconfinedTestDispatcher()),
            authRepository,
            LegacySyncProtocol(
                syncRepository,
                SyncPendingStore(
                    changes,
                    playlistDao,
                    notes,
                    PlaylistEditRecorder(changes, notes),
                    songDao,
                    songOverrideDao,
                    artistAliasDao,
                    historyDao,
                    transactions,
                    syncRepository,
                ),
                SyncPullApplier(songDao, playlistDao, historyDao, hygiene),
                transactions,
            ),
        )
    }

    // ── what a failed or cancelled run leaves behind ─────────────────────────

    private fun orchestratorWith(protocol: SyncProtocol) =
        SyncOrchestrator(
            FakeDataStore(),
            CoroutineScope(UnconfinedTestDispatcher()),
            authRepository,
            protocol,
        )

    @Test
    fun `a cancelled sync goes back to the last success`() =
        runTest {
            authRepository.emitSignedIn()
            val protocol = mockk<SyncProtocol>()
            coEvery { protocol.sync(any(), any()) } returns Unit
            val subject = orchestratorWith(protocol)
            subject.sync()
            val success = subject.syncStatus.value
            coEvery { protocol.sync(any(), any()) } throws CancellationException("stopped")

            val failure = runCatching { subject.sync() }.exceptionOrNull()

            assertTrue(failure is CancellationException, failure.toString())
            assertEquals(success, subject.syncStatus.value)
        }

    @Test
    fun `playlists too large to upload are named in the sync error`() =
        runTest {
            authRepository.emitSignedIn()
            val protocol = mockk<SyncProtocol>()
            coEvery { protocol.sync(any(), any()) } throws
                PlaylistsTooLargeException("Too large: Road trip", 1)
            val subject = orchestratorWith(protocol)

            assertEquals(SyncOutcome.FAILED, subject.sync())
            assertEquals(SyncStatus.Error("Too large: Road trip"), subject.syncStatus.value)
        }

    // ── syncIfDue ────────────────────────────────────────────────────────────

    @Test
    fun `syncIfDue does nothing when signed out`() =
        runTest {
            authRepository.emitSignedOut()

            val outcome = orchestrator.syncIfDue(0L)
            advanceUntilIdle()

            assertEquals(SyncOutcome.NOT_SIGNED_IN, outcome)
            assertEquals(0, syncRepository.pushSongCallCount)
            assertEquals(0, syncRepository.pushPlaylistCallCount)
            assertTrue(orchestrator.syncStatus.value is SyncStatus.Idle)
        }

    @Test
    fun `syncIfDue runs sync when signed in and interval has elapsed`() =
        runTest {
            authRepository.emitSignedIn()

            val outcome = orchestrator.syncIfDue(0L)
            advanceUntilIdle()

            assertEquals(SyncOutcome.SUCCESS, outcome)
            assertTrue(orchestrator.syncStatus.value is SyncStatus.Success)
        }

    @Test
    fun `syncIfDue skips inside the throttle window`() =
        runTest {
            authRepository.emitSignedIn()
            orchestrator.sync()
            advanceUntilIdle()
            syncRepository.pushSongCallCount = 0

            val outcome = orchestrator.syncIfDue(60_000L) // just synced — well inside 60s
            advanceUntilIdle()

            assertEquals(SyncOutcome.SKIPPED_TOO_SOON, outcome)
            assertEquals(0, syncRepository.pushSongCallCount)
        }

    @Test
    fun `syncIfDue runs outside the throttle window`() =
        runTest {
            dataStore.updateData {
                it.toMutablePreferences().apply { this[KEY_LAST_SYNC_TIME] = 1L }
            }
            orchestrator = buildOrchestrator(dataStore)
            authRepository.emitSignedIn()

            // lastSyncTime = 1ms since epoch — any positive minInterval is long elapsed.
            val outcome = orchestrator.syncIfDue(1L)
            advanceUntilIdle()

            assertEquals(SyncOutcome.SUCCESS, outcome)
        }

    // ── push ──────────────────────────────────────────────────────────────────

    @Test
    fun `sync pushes modified songs`() =
        runTest {
            authRepository.emitSignedIn()
            songDao.songs = listOf(testSong(1, lastModified = 1000L)) // > lastSync (0)

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(1, syncRepository.pushSongCallCount)
        }

    @Test
    fun `sync does not push unmodified songs`() =
        runTest {
            // Simulate a second sync: lastSync = 1000, song lastModified = 500 (older → skip)
            dataStore.updateData {
                it.toMutablePreferences().apply { this[KEY_LAST_SYNC_TIME] = 1000L }
            }
            orchestrator = buildOrchestrator(dataStore)
            authRepository.emitSignedIn()
            songDao.songs = listOf(testSong(1, lastModified = 500L))

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(0, syncRepository.pushSongCallCount)
        }

    @Test
    fun `sync pushes modified playlists`() =
        runTest {
            authRepository.emitSignedIn()
            playlistDao.playlists =
                listOf(
                    PlaylistEntity(id = 1, name = "My Mix", createdAt = 1000L, lastModified = 500L),
                )

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(1, syncRepository.pushPlaylistCallCount)
        }

    @Test
    fun `sync pushes listening history`() =
        runTest {
            authRepository.emitSignedIn()
            songDao.songs = listOf(testSong(1))
            historyDao.history = listOf(ListeningHistoryEntity(songId = 1L, playedAt = 999L))

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(1, syncRepository.pushHistoryCallCount)
        }

    // ── pull: song conflict resolution ────────────────────────────────────────

    @Test
    fun `sync pulls and applies remote song metadata delta`() =
        runTest {
            authRepository.emitSignedIn()
            val song = testSong(1, lastModified = 1000L, playCount = 2, rating = 0)
            songDao.songs = listOf(song)
            val fingerprint =
                SongFingerprint.compute(
                    song.title,
                    song.artist,
                    song.album,
                    song.duration,
                )

            // Remote has higher playCount and is newer
            syncRepository.remoteSongs =
                mapOf(
                    fingerprint to
                        FirestoreSongMetadata(
                            playCount = 10,
                            rating = 5,
                            lastPlayed = 2000L,
                            lastModified = 2000L,
                        ),
                )

            orchestrator.sync()
            advanceUntilIdle()

            // applySyncDelta should have been called with the winning delta
            assertEquals(1, songDao.applySyncDeltaCallCount)
        }

    @Test
    fun `sync skips remote song not present on device`() =
        runTest {
            authRepository.emitSignedIn()
            songDao.songs = emptyList() // no songs on device
            syncRepository.remoteSongs =
                mapOf(
                    "unknown-fingerprint" to
                        FirestoreSongMetadata(
                            playCount = 5,
                            rating = 3,
                            lastPlayed = 1000L,
                            lastModified = 1000L,
                        ),
                )

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(0, songDao.applySyncDeltaCallCount)
        }

    // ── pull: playlist operations ─────────────────────────────────────────────

    @Test
    fun `sync creates new playlist from remote when not present locally`() =
        runTest {
            authRepository.emitSignedIn()
            playlistDao.playlists = emptyList()
            syncRepository.remotePlaylists =
                mapOf(
                    "remote-1" to
                        FirestorePlaylist(
                            name = "Remote Playlist",
                            createdAt = 1000L,
                            lastModified = 500L,
                        ),
                )

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(1, playlistDao.insertPlaylistCallCount)
        }

    @Test
    fun `sync does not create remotely deleted playlist locally`() =
        runTest {
            authRepository.emitSignedIn()
            playlistDao.playlists = emptyList()
            syncRepository.remotePlaylists =
                mapOf(
                    "remote-1" to
                        FirestorePlaylist(
                            name = "Gone",
                            createdAt = 1000L,
                            lastModified = 500L,
                            deletedAt = 999L,
                        ),
                )

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(0, playlistDao.insertPlaylistCallCount)
        }

    @Test
    fun `sync applies remote playlist update when remote wins`() =
        runTest {
            authRepository.emitSignedIn()
            playlistDao.playlists =
                listOf(
                    PlaylistEntity(
                        id = 1,
                        name = "Old Name",
                        createdAt = 1000L,
                        remoteId = "remote-1",
                        lastModified = 100L,
                    ),
                )
            syncRepository.remotePlaylists =
                mapOf(
                    "remote-1" to
                        FirestorePlaylist(
                            name = "New Name",
                            createdAt = 1000L,
                            lastModified = 9000L,
                        ),
                )

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(1, playlistDao.updatePlaylistCallCount)
        }

    // ── pull: listening history ───────────────────────────────────────────────

    @Test
    fun `sync merges remote history events`() =
        runTest {
            authRepository.emitSignedIn()
            val song = testSong(1)
            songDao.songs = listOf(song)
            val fingerprint =
                SongFingerprint.compute(
                    song.title,
                    song.artist,
                    song.album,
                    song.duration,
                )
            syncRepository.remoteHistory =
                listOf(FirestoreHistoryEvent(fingerprint = fingerprint, playedAt = 2000L))

            orchestrator.sync()
            advanceUntilIdle()

            assertEquals(1, historyDao.insertCallCount)
        }

    // ── error handling ────────────────────────────────────────────────────────

    @Test
    fun `sync sets Error status and returns FAILED on exception`() =
        runTest {
            authRepository.emitSignedIn()
            // Provide a modified song so the push code path is exercised
            songDao.songs = listOf(testSong(1, lastModified = 1000L))
            syncRepository.throwOnPush = RuntimeException("network error")

            val outcome = orchestrator.sync()
            advanceUntilIdle()

            assertEquals(SyncOutcome.FAILED, outcome)
            assertTrue(orchestrator.syncStatus.value is SyncStatus.Error)
            assertEquals(
                "network error",
                (orchestrator.syncStatus.value as SyncStatus.Error).message,
            )
        }

    @Test
    fun `sync returns NOT_SIGNED_IN when signed out`() =
        runTest {
            authRepository.emitSignedOut()

            val outcome = orchestrator.sync()
            advanceUntilIdle()

            assertEquals(SyncOutcome.NOT_SIGNED_IN, outcome)
        }

    // ── status transitions ────────────────────────────────────────────────────

    @Test
    fun `sync transitions from Idle to Success on clean run`() =
        runTest {
            authRepository.emitSignedIn()

            assertTrue(orchestrator.syncStatus.value is SyncStatus.Idle)

            val outcome = orchestrator.sync()
            advanceUntilIdle()

            assertEquals(SyncOutcome.SUCCESS, outcome)
            assertTrue(orchestrator.syncStatus.value is SyncStatus.Success)
        }

    // ── hasPendingChanges ────────────────────────────────────────────────────

    @Test
    fun `hasPendingChanges is false when nothing changed since lastSyncTime`() =
        runTest {
            songDao.songs = listOf(testSong(1, lastModified = 0L))
            playlistDao.playlists =
                listOf(PlaylistEntity(id = 1, name = "Mix", createdAt = 0L, lastModified = 0L))
            historyDao.history = emptyList()
            dataStore.updateData {
                it.toMutablePreferences().apply { this[KEY_LAST_SYNC_TIME] = 1L }
            }
            orchestrator = buildOrchestrator(dataStore)

            assertFalse(orchestrator.hasPendingChanges())
        }

    @Test
    fun `hasPendingChanges is true from a pending song alone`() =
        runTest {
            dataStore.updateData {
                it.toMutablePreferences().apply { this[KEY_LAST_SYNC_TIME] = 1L }
            }
            orchestrator = buildOrchestrator(dataStore)
            songDao.songs = listOf(testSong(1, lastModified = 2L))

            assertTrue(orchestrator.hasPendingChanges())
        }

    @Test
    fun `hasPendingChanges is true from a pending playlist alone`() =
        runTest {
            dataStore.updateData {
                it.toMutablePreferences().apply { this[KEY_LAST_SYNC_TIME] = 1L }
            }
            orchestrator = buildOrchestrator(dataStore)
            playlistDao.playlists =
                listOf(PlaylistEntity(id = 1, name = "Mix", createdAt = 0L, lastModified = 2L))

            assertTrue(orchestrator.hasPendingChanges())
        }

    @Test
    fun `hasPendingChanges is true from pending history alone`() =
        runTest {
            dataStore.updateData {
                it.toMutablePreferences().apply { this[KEY_LAST_SYNC_TIME] = 1L }
            }
            orchestrator = buildOrchestrator(dataStore)
            historyDao.history = listOf(ListeningHistoryEntity(songId = 1L, playedAt = 2L))

            assertTrue(orchestrator.hasPendingChanges())
        }

    @Test
    fun `hasPendingChanges is false on first sync for rows with nothing to say`() =
        runTest {
            // lastSync == 0L (fresh install), all-zero rows: pushing them would overwrite the
            // server's counts with zeros (SY-1), so they are not pending.
            songDao.songs = listOf(testSong(1, lastModified = 0L))

            assertFalse(orchestrator.hasPendingChanges())
        }

    @Test
    fun `hasPendingChanges is true on first sync for a pre-migration row holding plays`() =
        runTest {
            songDao.songs = listOf(testSong(1, lastModified = 0L, playCount = 4))

            assertTrue(orchestrator.hasPendingChanges())
        }

    // ── seeding from storage (Decision 1 / task 10) ───────────────────────────

    @Test
    fun `syncStatus seeds to Idle when storage holds no saved sync time`() =
        runTest {
            // setup() already built orchestrator against an empty FakeDataStore.
            advanceUntilIdle()
            assertTrue(orchestrator.syncStatus.value is SyncStatus.Idle)
        }

    @Test
    fun `syncStatus seeds to Success when storage holds a saved sync time`() =
        runTest {
            val seededStore = FakeDataStore()
            // Must seed BEFORE construction — the seed read happens once, at construction time.
            seededStore.updateData {
                it.toMutablePreferences().apply { this[KEY_LAST_SYNC_TIME] = 1_700_000_000_000L }
            }
            val seededOrchestrator = buildOrchestrator(seededStore)
            advanceUntilIdle()

            assertEquals(
                SyncStatus.Success(syncedAt = 1_700_000_000_000L),
                seededOrchestrator.syncStatus.value,
            )
        }

    @Test
    fun `seed does not clobber a sync that completed before it lands`() =
        runTest {
            // The init seed's `dataStore.data.first()` stays suspended until release() — standing
            // in for the seed's read losing the scheduling race to MainActivity.onResume's
            // immediate `sync()` call, which is the scenario the guard exists for.
            val gatedStore = GatedInitDataStore()
            val seededOrchestrator = buildOrchestrator(gatedStore)
            authRepository.emitSignedIn()

            val outcome = seededOrchestrator.sync()
            advanceUntilIdle()
            assertEquals(SyncOutcome.SUCCESS, outcome)
            val afterSync = seededOrchestrator.syncStatus.value as SyncStatus.Success

            // Now let the seed's stale read land — it must not overwrite the just-completed sync.
            gatedStore.release(1_000L)
            advanceUntilIdle()

            assertEquals(afterSync, seededOrchestrator.syncStatus.value)
            assertTrue(afterSync.syncedAt > 1_000L)
        }

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun testSong(
        id: Long,
        lastModified: Long = 0L,
        playCount: Int = 0,
        rating: Int = 0,
    ) = Song(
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
        lastModified = lastModified,
        playCount = playCount,
        rating = rating,
    )
}

/**
 * A [DataStore] whose `data` never emits until [release] supplies it — used to hold the init
 * seed's `dataStore.data.first()` open while a real `sync()` runs to completion, so the
 * `if (it is SyncStatus.Idle)` guard can be exercised deterministically.
 */
private class GatedInitDataStore : DataStore<Preferences> {
    private val _data = MutableSharedFlow<Preferences>(replay = 1)
    private var reads = 0
    override val data: Flow<Preferences>
        get() = if (++reads == 3) kotlinx.coroutines.flow.flowOf(emptyPreferences()) else _data

    suspend fun release(lastSyncTime: Long) {
        _data.emit(mutablePreferencesOf(longPreferencesKey("last_sync_time") to lastSyncTime))
    }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        transform(emptyPreferences())
}

// ── Fake DAOs ──────────────────────────────────────────────────────────────────

open class FakePlaylistDao : PlaylistDao {
    var playlists: List<PlaylistEntity> = emptyList()
    var insertPlaylistCallCount = 0
    var updatePlaylistCallCount = 0
    private var nextId = 100L

    override suspend fun insertPlaylist(playlist: PlaylistEntity): Long {
        insertPlaylistCallCount++
        return nextId++
    }

    override suspend fun updatePlaylist(playlist: PlaylistEntity) {
        updatePlaylistCallCount++
        playlists = playlists.map { if (it.id == playlist.id) playlist else it }
    }

    override suspend fun setRemoteId(
        playlistId: Long,
        remoteId: String,
    ) {
        playlists = playlists.map { if (it.id == playlistId) it.copy(remoteId = remoteId) else it }
    }

    override suspend fun renamePlaylist(
        playlistId: Long,
        name: String,
        modifiedAt: Long,
    ): Int {
        if (playlists.none { it.id == playlistId }) return 0
        playlists =
            playlists.map {
                if (it.id ==
                    playlistId
                ) {
                    it.copy(name = name, lastModified = modifiedAt)
                } else {
                    it
                }
            }
        return 1
    }

    override suspend fun repointSongId(
        fromId: Long,
        toId: Long,
    ) {}

    override suspend fun deletePlaylist(playlistId: Long) {}

    override fun getAllPlaylists(): Flow<List<PlaylistEntity>> = MutableStateFlow(playlists)

    override suspend fun addSongToPlaylist(crossRef: PlaylistSongCrossRef) {}

    override suspend fun removeSongFromPlaylist(
        playlistId: Long,
        songId: Long,
    ) {}

    override suspend fun clearPlaylistSongs(playlistId: Long) {}

    override suspend fun replacePlaylistSongs(songs: List<PlaylistSongCrossRef>) {}

    override fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>> =
        MutableStateFlow(emptyList())

    override fun getSongCountForPlaylist(playlistId: Long): Flow<Int> = MutableStateFlow(0)

    override suspend fun getNextPosition(playlistId: Long): Int = 0

    override fun getPlaylistById(playlistId: Long): Flow<PlaylistEntity?> =
        MutableStateFlow(
            playlists.find {
                it.id ==
                    playlistId
            },
        )

    override suspend fun touchPlaylist(
        playlistId: Long,
        modifiedAT: Long,
    ) {}

    override suspend fun getAllPlaylistsList(): List<PlaylistEntity> = playlists

    override suspend fun hasPendingPlaylistChanges(lastSync: Long): Boolean =
        playlists.any { it.lastModified > lastSync || (lastSync == 0L && it.lastModified == 0L) }

    override suspend fun getSongsForPlaylistList(playlistId: Long): List<Song> = emptyList()

    override suspend fun softDeletePlaylist(
        playlistId: Long,
        deletedAt: Long,
    ) {}

    override fun getAllPlaylistsWithCount(): Flow<List<com.jpishimwe.syncplayer.model.Playlist>> =
        MutableStateFlow(emptyList())

    override fun getArtUrisForPlaylist(playlistId: Long): Flow<List<String>> =
        MutableStateFlow(emptyList())

    override suspend fun isSongInPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean = false

    override fun getPlaylistByIdWithCount(
        playlistId: Long,
    ): Flow<com.jpishimwe.syncplayer.model.Playlist?> = MutableStateFlow(null)
}

class FakeListeningHistoryDao : ListeningHistoryDao {
    var history: List<ListeningHistoryEntity> = emptyList()
    var insertCallCount = 0

    /** Called at the start of each write, so a test can see whether a transaction was open. */
    var onWrite: (() -> Unit)? = null

    override suspend fun insertListeningHistory(history: ListeningHistoryEntity) {
        onWrite?.invoke()
        insertCallCount++
        this.history = this.history + history.copy(id = this.history.size + 1L)
    }

    override suspend fun recordLocalPlay(
        songId: Long,
        playedAt: Long,
    ) {
        insertListeningHistory(ListeningHistoryEntity(songId = songId, playedAt = playedAt))
    }

    override suspend fun deleteDuplicateHistory() {
        history = history.distinctBy { it.songId to it.playedAt }
    }

    override fun getRecentlyPlayed(limit: Int): Flow<List<Song>> = MutableStateFlow(emptyList())

    override suspend fun clearAll() {}

    override suspend fun repointSongId(
        fromId: Long,
        toId: Long,
    ) {}

    override suspend fun getHistorySince(since: Long): List<ListeningHistoryEntity> =
        history.filter {
            it.playedAt >
                since
        }

    override suspend fun hasPendingHistoryChanges(lastSync: Long): Boolean =
        history.any { it.playedAt > lastSync }

    override suspend fun pendingForSync(): List<ListeningHistoryEntity> =
        history.filterNot {
            it.syncSent
        }

    override suspend fun hasUnsentHistory(): Boolean = history.any { !it.syncSent }

    override suspend fun acknowledgeSync(ids: List<Long>) {
        history = history.map { if (it.id in ids) it.copy(syncSent = true) else it }
    }

    override fun getRecentlyPlayedAlbums(limit: Int): Flow<List<Album>> =
        MutableStateFlow(emptyList())

    override fun getRecentlyPlayedArtists(limit: Int): Flow<List<Artist>> =
        MutableStateFlow(emptyList())
}
