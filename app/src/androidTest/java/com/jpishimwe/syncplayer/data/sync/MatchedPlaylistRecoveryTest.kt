package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jpishimwe.syncplayer.data.PlaylistRepositoryImpl
import com.jpishimwe.syncplayer.data.local.HistoryDisplayAccount
import com.jpishimwe.syncplayer.data.local.PlaylistEditNote
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SongFingerprintRow
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.model.PlaylistOccurrenceMove
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class MatchedPlaylistRecoveryTest {
    private lateinit var db: SyncPlayerDatabase
    private lateinit var projection: PlaylistStateProjection
    private lateinit var repository: PlaylistRepositoryImpl
    private var duplicate = 0L
    private val songs = (1L..3L).map(::song)
    private val fingerprints =
        songs.map { SongFingerprint.compute(it.title, it.artist, it.album, it.duration) }
    private val legacy =
        FirestorePlaylist(
            name = "Cloud name",
            createdAt = 1000,
            lastModified = 1000,
            songs =
                listOf(
                    FirestorePlaylistSong(fingerprints[0], 0),
                    FirestorePlaylistSong(fingerprints[1], 1),
                ),
        )

    @Before
    fun setup() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            db = Room.inMemoryDatabaseBuilder(context, SyncPlayerDatabase::class.java).build()
            projection = PlaylistStateProjection(db)
            val recorder =
                PlaylistEditRecorder(
                    db.syncChangeDao(),
                    db.playlistEditDao(),
                    PlaylistStateEdits(db, projection),
                )
            repository =
                PlaylistRepositoryImpl(
                    db.playlistDao(),
                    db.songSyncDao(),
                    RoomTransactionRunner(db),
                    recorder,
                    db.playlistStateDao(),
                )
            db.songDao().insertAll(songs)
            db.songFingerprintDao().put(
                fingerprints.mapIndexed { index, fp -> SongFingerprintRow(index + 1L, fp) },
            )
            db.songCountDao().showAccount(HistoryDisplayAccount(account = ACCOUNT))
            duplicate =
                db.playlistDao().insertPlaylist(
                    PlaylistEntity(name = legacy.name, createdAt = 1000, remoteId = PLAYLIST),
                )
            db.playlistDao().replacePlaylistSongs(
                listOf(
                    PlaylistSongCrossRef(playlistId = duplicate, songId = 1, position = 0),
                    PlaylistSongCrossRef(playlistId = duplicate, songId = 2, position = 1),
                ),
            )
            db.playlistStateDao().putIdentity(
                PlaylistSyncIdentity(PLAYLIST, "", false, duplicate, localOnly = true),
            )
        }

    @After
    fun close() = db.close()

    @Test
    fun removingOneSameFingerprintFileKeepsTheOtherSyncedOccurrence() =
        runBlocking {
            val twin = songs.first().copy(id = 4)
            db.songDao().insertAll(listOf(twin))
            val fingerprint = fingerprints.first()
            db.songFingerprintDao().put(listOf(SongFingerprintRow(twin.id, fingerprint)))
            db.playlistDao().replacePlaylistSongs(
                listOf(
                    PlaylistSongCrossRef(playlistId = duplicate, songId = twin.id, position = 2),
                ),
            )
            val cloud = legacy.copy(songs = legacy.songs + FirestorePlaylistSong(fingerprint, 2))
            val keep = makeSyncedCopy(cloud)

            repository.removeSongFromPlaylist(duplicate, songs.first().id)
            assertEquals(listOf(2L, twin.id), db.playlistStateDao().displaySongIds(duplicate))
            recover(cloud)

            assertNull(db.playlistStateDao().display(duplicate))
            assertEquals(keep, syncedRow().id)
            val surviving = db.playlistStateDao().entries(ACCOUNT, PLAYLIST)
            assertEquals(listOf(fingerprints[1], fingerprint), surviving.map { it.fingerprint })
            assertEquals("old:$fingerprint:2", surviving.last().entryId)
        }

    @Test
    fun retainedRenameCannotUndoNewerCloudName() =
        runBlocking {
            db.playlistDao().renamePlaylist(duplicate, legacy.name, 2000)
            noteRename("Old local name", retained = true)
            recover(legacy.copy(lastModified = 2000))

            assertEquals(legacy.name, syncedRow().name)
            assertEquals(listOf(1L, 2L), db.playlistStateDao().displaySongIds(syncedRow().id))
            assertEquals(
                1,
                db
                    .playlistDao()
                    .getAllPlaylists()
                    .first()
                    .size,
            )
        }

    @Test
    fun recoveredV150DuplicateRenamesAddsAndMovesOnTheSyncedCopy() =
        runBlocking {
            val keep = makeSyncedCopy()
            repository.renamePlaylist(duplicate, "Renamed on v1.5")
            repository.addSongToPlaylist(duplicate, 3)
            val entries = repository.getPlaylistOccurrences(duplicate).first()
            val move =
                PlaylistOccurrenceMove(
                    entries.last().occurrenceId,
                    null,
                    entries.first().occurrenceId,
                )
            assertTrue(repository.movePlaylistOccurrence(duplicate, move))

            repeat(2) { recover(legacy) }

            assertEquals(keep, syncedRow().id)
            assertEquals("Renamed on v1.5", syncedRow().name)
            assertEquals(listOf(3L, 1L, 2L), db.playlistStateDao().displaySongIds(keep))
            assertNull(db.playlistStateDao().display(duplicate))
            assertNull(db.playlistStateDao().authored("", PLAYLIST, PLAYLIST_LOCAL_WRITER))
            val pending =
                checkNotNull(
                    db.playlistStateDao().authored(ACCOUNT, PLAYLIST, PLAYLIST_LOCAL_WRITER),
                )
            assertEquals(
                pending.revision,
                db.syncChangeDao().get(SyncChange.PLAYLIST, keep.toString())?.changed,
            )
            assertFalse(listOf(pending).decoded().any { it.id.startsWith("display:") })
        }

    @Test
    fun deletingTheV150DuplicateKeepsTheSyncedPlaylist() =
        runBlocking {
            val keep = makeSyncedCopy()
            repository.deletePlaylist(duplicate)
            recover(legacy)

            assertNull(db.playlistStateDao().display(duplicate))
            assertEquals(keep, syncedRow().id)
            assertEquals(0L, syncedRow().deletedAt)
            assertEquals(listOf(1L, 2L), db.playlistStateDao().displaySongIds(keep))
        }

    @Test
    fun laterLocalRenameRevivesCloudTombstoneWithItsSongsAndOneDisplay() =
        runBlocking {
            val keep = makeSyncedCopy()
            db.playlistDao().renamePlaylist(duplicate, "Kept offline", 5000)
            noteRename("Kept offline", retained = false)
            val missing = "a".repeat(16)
            recover(
                legacy.copy(
                    lastModified = 3000,
                    deletedAt = 3000,
                    songs = legacy.songs + FirestorePlaylistSong(missing, 2),
                ),
            )

            assertNull(db.playlistStateDao().display(duplicate))
            assertEquals(keep, syncedRow().id)
            assertEquals("Kept offline", syncedRow().name)
            assertEquals(0L, syncedRow().deletedAt)
            assertEquals(listOf(1L, 2L), db.playlistStateDao().displaySongIds(keep))
            assertEquals(
                fingerprints.take(
                    2,
                ) + missing,
                db.playlistStateDao().entries(ACCOUNT, PLAYLIST).map {
                    it.fingerprint
                },
            )
            assertEquals(
                1,
                db
                    .playlistDao()
                    .getAllPlaylists()
                    .first()
                    .size,
            )
        }

    private suspend fun noteRename(
        name: String,
        retained: Boolean,
    ) {
        db.playlistEditDao().insert(
            PlaylistEditNote(
                playlistId = duplicate,
                revision = 1,
                operation = "rename",
                value = name,
                retainedForJoin = retained,
            ),
        )
    }

    private suspend fun makeSyncedCopy(cloud: FirestorePlaylist = legacy): Long {
        val store = db.playlistStateDao()
        val original = checkNotNull(store.identity("", PLAYLIST))
        store.removeIdentity("", PLAYLIST)
        recover(cloud)
        store.putIdentity(original)
        return syncedRow().id.also { check(it != duplicate) }
    }

    private suspend fun recover(cloud: FirestorePlaylist) {
        val fresh = mapOf(PLAYLIST to cloud)
        RoomTransactionRunner(db).run {
            PlaylistLegacyJoin(db, projection).join(ACCOUNT, fresh)
            db.recoverLegacyPlaylistEdits(ACCOUNT, "device-a", projection, fresh)
            projection.refresh(ACCOUNT)
        }
    }

    private suspend fun syncedRow(): PlaylistEntity {
        val store = db.playlistStateDao()
        val id = checkNotNull(store.identity(ACCOUNT, PLAYLIST)?.displayId)
        return checkNotNull(store.display(id))
    }

    private fun song(id: Long): Song =
        Song(
            id = id,
            title = "Song $id",
            artist = "",
            albumArtist = "",
            album = "",
            albumId = 0,
            duration = 1000,
            trackNumber = 0,
            year = 0,
            dateAdded = 0,
            contentUri = null,
            albumArtUri = null,
        )

    private companion object {
        const val ACCOUNT = "account"
        const val PLAYLIST = "matched-playlist"
    }
}
