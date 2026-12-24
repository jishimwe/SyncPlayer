package com.jpishimwe.syncplayer.data.sync

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.mutablePreferencesOf
import com.jpishimwe.syncplayer.MainDispatcherRule
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.IOException

/** #233: a sync reads its stored time and flag itself, so a cold start cannot give it defaults. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncStoredStateTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private val server = FakeSyncRepository()
    private val store = SlowStartDataStore()

    private fun orchestrator(): SyncOrchestrator {
        val songs = FakeSongSyncDao().apply { songs = listOf(hygieneSong(1, lastModified = 500L)) }
        val playlists = FakePlaylistDao()
        val history = FakeListeningHistoryDao()
        val hygiene = HygieneSync(server, songs, FakeArtistAliasDao(), FakeSongOverrideDao())
        return SyncOrchestrator(
            store,
            CoroutineScope(UnconfinedTestDispatcher()),
            FakeAuthRepository().apply { emitSignedIn() },
            server,
            songs,
            playlists,
            history,
            hygiene,
            SyncPullApplier(songs, playlists, history, hygiene),
            FakeTransactionRunner(),
        )
    }

    @Test
    fun `a sync before the stored values have loaded does not repeat the full comparison`() =
        runTest {
            val orchestrator = orchestrator()
            store.read = {
                mutablePreferencesOf(
                    longPreferencesKey("last_sync_time") to 1000L,
                    booleanPreferencesKey("full_compare_done") to true,
                )
            }
            assertEquals(0L, orchestrator.lastSyncTime.value) // still the default

            assertEquals(SyncOutcome.SUCCESS, orchestrator.sync())

            assertEquals(0, server.pushSongCallCount)
        }

    @Test
    fun `an unreadable store fails the sync and shows the error`() =
        runTest {
            val orchestrator = orchestrator()
            store.read = { throw IOException("disk error") }

            assertEquals(SyncOutcome.FAILED, orchestrator.sync())

            assertTrue(orchestrator.syncStatus.value is SyncStatus.Error)
            assertEquals(0, server.pushSongCallCount)
        }
}

/** Readers wait for ever until [read] is set: the orchestrator's own, from its construction. */
private class SlowStartDataStore : DataStore<Preferences> {
    var read: (() -> Preferences)? = null
    override val data: Flow<Preferences> =
        flow { emit(read?.invoke() ?: awaitCancellation()) }

    override suspend fun updateData(transform: suspend (Preferences) -> Preferences): Preferences =
        transform(mutablePreferencesOf())
}
