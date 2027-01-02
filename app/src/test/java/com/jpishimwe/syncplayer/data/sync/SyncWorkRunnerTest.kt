package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import android.content.pm.PackageManager
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.LibraryScanGate
import com.jpishimwe.syncplayer.model.Song
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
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
class SyncWorkRunnerTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private lateinit var context: Context
    private lateinit var authRepository: FakeAuthRepository
    private lateinit var syncRepository: FakeSyncRepository
    private lateinit var songDao: FakeSongSyncDao
    private lateinit var playlistDao: FakePlaylistDao
    private lateinit var historyDao: FakeListeningHistoryDao
    private lateinit var syncOrchestrator: SyncOrchestrator
    private lateinit var songRepository: FakeSongRepository
    private lateinit var scanGate: LibraryScanGate
    private lateinit var runner: SyncWorkRunner

    // ContextCompat.checkSelfPermission(context, permission) delegates to
    // context.checkPermission(permission, pid, uid), so that's the call surface to stub.
    private fun grantMediaPermission(granted: Boolean) {
        every { context.checkPermission(any(), any(), any()) } returns
            if (granted) PackageManager.PERMISSION_GRANTED else PackageManager.PERMISSION_DENIED
    }

    @BeforeEach
    fun setup() {
        context = mockk(relaxed = true)
        grantMediaPermission(granted = true)

        authRepository = FakeAuthRepository()
        syncRepository = FakeSyncRepository()
        songDao = FakeSongSyncDao()
        playlistDao = FakePlaylistDao()
        historyDao = FakeListeningHistoryDao()
        val aliases = FakeArtistAliasDao()
        val overrides = FakeSongOverrideDao()
        val hygiene = HygieneSync(syncRepository, songDao, aliases, overrides)
        val changes = FakeSyncChanges()
        val notes = FakePlaylistEdits()
        val transactions = FakeTransactionRunner()
        syncOrchestrator =
            SyncOrchestrator(
                FakeDataStore(),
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
                        overrides,
                        aliases,
                        historyDao,
                        transactions,
                        syncRepository,
                    ),
                    SyncPullApplier(songDao, playlistDao, historyDao, hygiene),
                    transactions,
                ),
            )
        songRepository = FakeSongRepository()
        scanGate = LibraryScanGate(FakeDataStore())
        runner = SyncWorkRunner(context, syncOrchestrator, songRepository, authRepository, scanGate)
    }

    private fun testSong(lastModified: Long) =
        Song(
            id = 1,
            title = "Song",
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
        )

    // ── pending-changes guard ────────────────────────────────────────────────

    @Test
    fun `run returns SUCCESS without syncing when pending changes are required but none exist`() =
        runTest {
            authRepository.emitSignedIn()
            val spec =
                SyncWorkSpec(includeScan = false, requirePendingChanges = true, minIntervalMs = 0L)

            val outcome = runner.run(spec)
            advanceUntilIdle()

            assertEquals(SyncOutcome.SUCCESS, outcome)
            assertEquals(0, syncRepository.pushSongCallCount)
        }

    @Test
    fun `run syncs when pending changes are required and exist`() =
        runTest {
            authRepository.emitSignedIn()
            songDao.songs = listOf(testSong(lastModified = 1L))
            val spec =
                SyncWorkSpec(includeScan = false, requirePendingChanges = true, minIntervalMs = 0L)

            val outcome = runner.run(spec)
            advanceUntilIdle()

            assertEquals(SyncOutcome.SUCCESS, outcome)
            assertEquals(1, syncRepository.pushSongCallCount)
        }

    // ── auth resolution ──────────────────────────────────────────────────────

    @Test
    fun `run returns NOT_SIGNED_IN when signed out`() =
        runTest {
            authRepository.emitSignedOut()
            val spec =
                SyncWorkSpec(includeScan = false, requirePendingChanges = false, minIntervalMs = 0L)

            val outcome = runner.run(spec)
            advanceUntilIdle()

            assertEquals(SyncOutcome.NOT_SIGNED_IN, outcome)
        }

    // ── scan gate ─────────────────────────────────────────────────────────────

    @Test
    fun `run scans and stamps the gate on success when due and permitted`() =
        runTest {
            authRepository.emitSignedIn()
            val spec =
                SyncWorkSpec(includeScan = true, requirePendingChanges = false, minIntervalMs = 0L)

            runner.run(spec)
            advanceUntilIdle()

            assertEquals(1, songRepository.refreshCallCount)
            assertFalse(
                scanGate.isDue(System.currentTimeMillis(), LibraryScanGate.SCAN_GATE_INTERVAL_MS),
            )
        }

    @Test
    fun `run does not scan without READ_MEDIA_AUDIO permission`() =
        runTest {
            grantMediaPermission(granted = false)
            authRepository.emitSignedIn()
            val spec =
                SyncWorkSpec(includeScan = true, requirePendingChanges = false, minIntervalMs = 0L)

            runner.run(spec)
            advanceUntilIdle()

            assertEquals(0, songRepository.refreshCallCount)
        }

    @Test
    fun `run does not scan when the gate is not due`() =
        runTest {
            scanGate.markScanned(System.currentTimeMillis())
            authRepository.emitSignedIn()
            val spec =
                SyncWorkSpec(includeScan = true, requirePendingChanges = false, minIntervalMs = 0L)

            runner.run(spec)
            advanceUntilIdle()

            assertEquals(0, songRepository.refreshCallCount)
        }

    @Test
    fun `run does not skip the scan when includeScan is false`() =
        runTest {
            authRepository.emitSignedIn()
            val spec =
                SyncWorkSpec(includeScan = false, requirePendingChanges = false, minIntervalMs = 0L)

            runner.run(spec)
            advanceUntilIdle()

            assertEquals(0, songRepository.refreshCallCount)
        }

    @Test
    fun `a scan that is cancelled cancels the run`() =
        runTest {
            authRepository.emitSignedIn()
            songRepository.refreshError = CancellationException("stopped")
            val spec =
                SyncWorkSpec(includeScan = true, requirePendingChanges = false, minIntervalMs = 0L)

            val failure = runCatching { runner.run(spec) }.exceptionOrNull()

            assertTrue(failure is CancellationException, failure.toString())
            assertEquals(0, syncRepository.pushSongCallCount)
        }

    @Test
    fun `run does not stamp the gate when the scan throws`() =
        runTest {
            authRepository.emitSignedIn()
            songRepository.refreshError = RuntimeException("scan failed")
            val spec =
                SyncWorkSpec(includeScan = true, requirePendingChanges = false, minIntervalMs = 0L)

            runner.run(spec)
            advanceUntilIdle()

            assertTrue(
                scanGate.isDue(System.currentTimeMillis(), LibraryScanGate.SCAN_GATE_INTERVAL_MS),
            )
        }
}
