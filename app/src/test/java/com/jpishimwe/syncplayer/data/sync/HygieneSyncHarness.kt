package com.jpishimwe.syncplayer.data.sync

import androidx.datastore.preferences.core.longPreferencesKey
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher

/**
 * One device's worth of fakes wired into a real [SyncOrchestrator], signed in -- the shared
 * setup for the #93 sync suites. [lastSync] seeds the stored last-sync time before the
 * orchestrator reads it; a second harness sharing [syncRepository] is a second device.
 */
class HygieneSyncHarness(
    val syncRepository: FakeSyncRepository = FakeSyncRepository(),
    lastSync: Long = 0L,
    val history: FakeListeningHistoryDao = FakeListeningHistoryDao(),
    val transactions: FakeTransactionRunner = FakeTransactionRunner(),
    scope: CoroutineScope = CoroutineScope(UnconfinedTestDispatcher()),
) {
    val songs = FakeSongSyncDao()
    val playlists = FakePlaylistDao()
    val aliases = FakeArtistAliasDao()
    val overrides = FakeSongOverrideDao()
    val changes = FakeSyncChanges()
    val notes = FakePlaylistEdits()
    val edits = PlaylistEditRecorder(changes, notes)
    private val dataStore = FakeDataStore()
    private val hygiene = HygieneSync(syncRepository, songs, aliases, overrides)
    val orchestrator: SyncOrchestrator

    init {
        if (lastSync != 0L) {
            kotlinx.coroutines.runBlocking {
                dataStore.updateData {
                    it.toMutablePreferences().apply {
                        this[longPreferencesKey("last_sync_time")] =
                            lastSync
                    }
                }
            }
        }
        orchestrator =
            SyncOrchestrator(
                dataStore,
                scope,
                FakeAuthRepository().apply { emitSignedIn() },
                LegacySyncProtocol(
                    syncRepository,
                    SyncPendingStore(
                        changes,
                        playlists,
                        notes,
                        edits,
                        songs,
                        overrides,
                        aliases,
                        history,
                        transactions,
                        syncRepository,
                    ),
                    SyncPullApplier(songs, playlists, history, hygiene),
                    transactions,
                ),
            )
    }
}

/** A raw song row with the tags every device's scanner would report. */
fun hygieneSong(
    id: Long,
    title: String = "Song $id",
    artist: String = "Artist",
    album: String = "Album",
    lastModified: Long = 0L,
    hiddenAt: Long = 0L,
    hiddenModifiedAt: Long = hiddenAt,
) = Song(
    id = id,
    title = title,
    artist = artist,
    albumArtist = artist,
    album = album,
    albumId = 1,
    duration = 200_000,
    trackNumber = 1,
    year = 2024,
    dateAdded = 1000L,
    contentUri = null,
    albumArtUri = null,
    lastModified = lastModified,
    hiddenAt = hiddenAt,
    hiddenModifiedAt = hiddenModifiedAt,
)

/** The raw-tag fingerprint -- the document key sync must use for [song]. */
fun rawFingerprint(song: Song): String =
    SongFingerprint.compute(song.title, song.artist, song.album, song.duration)
