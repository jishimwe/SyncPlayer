package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.jpishimwe.syncplayer.data.local.MIGRATION_20_21
import com.jpishimwe.syncplayer.data.local.MIGRATION_21_22
import com.jpishimwe.syncplayer.data.local.PlaylistEditNote
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.PlaylistSyncProgress
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SongFingerprintRow
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Rule
import org.junit.Test

class PlaylistUpgradeRepairTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @get:Rule
    val migrations =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            SyncPlayerDatabase::class.java,
        )

    @After
    fun cleanup() {
        context.deleteDatabase(REPAIR_DB)
    }

    @Test
    fun firstJoinReusesMigratedDisplayAndKeepsUnmatchedListsAndPendingEdits() =
        runBlocking {
            val db =
                Room.inMemoryDatabaseBuilder(context, SyncPlayerDatabase::class.java).build()
            try {
                val state = db.playlistStateDao()
                val projection = PlaylistStateProjection(db)
                val join = PlaylistLegacyJoin(db, projection)
                val original = db.migratedPlaylist("shared", "Shared")
                val unmatched = db.migratedPlaylist("private", "Shared")
                val pending = db.migratedPlaylist("pending", "Pending")
                val divergent = db.migratedPlaylist("divergent", "Divergent")
                db.songDao().insertAll(listOf(song(1), song(2)))
                db.songFingerprintDao().put(
                    listOf(SongFingerprintRow(1, FIRST), SongFingerprintRow(2, SECOND)),
                )
                db.playlistDao().replacePlaylistSongs(
                    listOf(
                        PlaylistSongCrossRef(playlistId = original, songId = 1, position = 0),
                        PlaylistSongCrossRef(playlistId = original, songId = 2, position = 1),
                        PlaylistSongCrossRef(playlistId = original, songId = 1, position = 2),
                        PlaylistSongCrossRef(playlistId = divergent, songId = 2, position = 0),
                    ),
                )
                db.playlistEditDao().insert(
                    PlaylistEditNote(
                        playlistId = pending,
                        revision = 1,
                        operation = "remove",
                        value = FIRST,
                        retainedForJoin = true,
                    ),
                )
                db.syncChangeDao().record(SyncChange.PLAYLIST, pending.toString())
                db.syncChangeDao().acknowledge(SyncChange.PLAYLIST, pending.toString(), 1)

                RoomTransactionRunner(db).run {
                    join.join(
                        ACCOUNT,
                        mapOf(
                            "shared" to
                                FirestorePlaylist(
                                    name = "Shared",
                                    songs =
                                        listOf(
                                            FirestorePlaylistSong(FIRST, 0),
                                            FirestorePlaylistSong(SECOND, 1),
                                            FirestorePlaylistSong(FIRST, 2),
                                        ),
                                ),
                            "pending" to FirestorePlaylist(name = "Pending"),
                            "divergent" to
                                FirestorePlaylist(
                                    name = "Divergent",
                                    songs = listOf(FirestorePlaylistSong(FIRST, 0)),
                                ),
                        ),
                    )
                    projection.refresh(ACCOUNT)
                }

                assertEquals(original, state.identity(ACCOUNT, "shared")?.displayId)
                assertEquals(listOf(1L, 2L, 1L), state.displaySongIds(original))
                assertNull(state.identity("", "shared"))
                assertEquals(unmatched, state.identity("", "private")?.displayId)
                assertEquals(pending, state.identity("", "pending")?.displayId)
                assertEquals(divergent, state.identity("", "divergent")?.displayId)
                assertEquals(listOf(2L), state.displaySongIds(divergent))
                assertEquals(1, db.playlistEditDao().forPlaylist(pending).size)
                assertEquals(
                    6,
                    db
                        .playlistDao()
                        .getAllPlaylists()
                        .first()
                        .size,
                )
                val payload =
                    listOfNotNull(
                        state.authored(ACCOUNT, "shared", PLAYLIST_LOCAL_WRITER),
                    ).decoded()
                assertEquals(4, payload.size)
                assertEquals(true, payload.all { it.id.startsWith(LEGACY_PLAYLIST_PREFIX) })
                assertEquals(emptyList<PlaylistStateRow>(), state.unassignedForUpload())
            } finally {
                db.close()
            }
        }

    @Test
    fun repairAfterV150KeepsSyncedDisplayAndIsIdempotent() =
        runBlocking {
            val legacyOperations =
                PlaylistOperationCodec.encode(
                    listOf(PlaylistOperation.Name("old:name", 1, "Original")),
                )
            val editedOperations =
                PlaylistOperationCodec.encode(
                    listOf(PlaylistOperation.Name("edit", 2, "Edited on phone")),
                )
            migrations.createDatabase(REPAIR_DB, 20).use { db ->
                db.execSQL(
                    """
                    INSERT INTO playlists (id, name, createdAt, remoteId, lastModified, deletedAt)
                    VALUES (1, 'Original', 1000, 'shared', 1000, 0),
                           (2, 'Edited on phone', 1000, 'generated-display-id', 2000, 0),
                           (3, 'Original', 1000, 'retained', 1000, 0),
                           (4, 'Original', 1000, 'generated-retained-id', 1000, 0)
                    """.trimIndent(),
                )
                db.execSQL(
                    """
                    INSERT INTO playlist_sync_identity (playlistId, account, migratedNotes, displayId, localOnly)
                    VALUES ('shared', '', 0, 1, 1), ('shared', 'account', 1, 2, 0),
                           ('retained', '', 0, 3, 1), ('retained', 'account', 1, 4, 0)
                    """.trimIndent(),
                )
                db.execSQL(
                    "INSERT INTO playlist_state VALUES ('account', 'shared', 'legacy', ?, 0)",
                    arrayOf(legacyOperations),
                )
                db.execSQL(
                    "INSERT INTO playlist_state VALUES ('account', 'shared', 'phone', ?, 2)",
                    arrayOf(editedOperations),
                )
                db.execSQL(
                    "INSERT INTO playlist_state VALUES ('account', 'retained', 'legacy', ?, 0)",
                    arrayOf(legacyOperations),
                )
                db.execSQL("INSERT INTO sync_changes VALUES ('playlist', '3', 1, 1)")
                db.execSQL(
                    """
                    INSERT INTO playlist_edit_notes (playlistId, revision, operation, value, retainedForJoin)
                    VALUES (3, 1, 'add', '$FIRST', 1)
                    """.trimIndent(),
                )
                db.execSQL(
                    "INSERT INTO playlist_sync_progress VALUES " +
                        "('account', 1000, NULL, NULL, NULL, 1, 1)",
                )
            }
            val db =
                Room
                    .databaseBuilder(context, SyncPlayerDatabase::class.java, REPAIR_DB)
                    .addMigrations(MIGRATION_20_21, MIGRATION_21_22)
                    .build()
            try {
                val projection = PlaylistStateProjection(db)
                val join = PlaylistLegacyJoin(db, projection)
                val state = db.playlistStateDao()
                assertEquals(
                    4,
                    db
                        .playlistDao()
                        .getAllPlaylists()
                        .first()
                        .size,
                )
                repeat(2) {
                    RoomTransactionRunner(db).run {
                        join.reconcileDisplayCopies(ACCOUNT)
                        projection.refresh(ACCOUNT)
                    }
                    val visible =
                        db
                            .playlistDao()
                            .getAllPlaylists()
                            .first()
                            .associateBy { it.id }
                    assertEquals(setOf(2L, 3L, 4L), visible.keys)
                    assertEquals("Edited on phone", visible[2L]?.name)
                    assertEquals(
                        FIRST,
                        db
                            .playlistEditDao()
                            .forPlaylist(3)
                            .single()
                            .value,
                    )
                    assertEquals(3L, state.identity("", "retained")?.displayId)
                    assertEquals(
                        editedOperations,
                        state.authored(ACCOUNT, "shared", "phone")?.operations,
                    )
                    assertEquals(
                        legacyOperations,
                        state.authored(ACCOUNT, "shared", PLAYLIST_LEGACY_WRITER)?.operations,
                    )
                    assertNull(state.display(1))
                    assertNull(state.identity("", "shared"))
                    assertNotNull(state.identity(ACCOUNT, "shared"))
                    assertEquals(
                        PlaylistSyncProgress(
                            ACCOUNT,
                            lower = 1000,
                            joined = true,
                            legacyJoined = false,
                        ),
                        state.progress(ACCOUNT),
                    )
                }
            } finally {
                db.close()
            }
        }

    private suspend fun SyncPlayerDatabase.migratedPlaylist(
        remoteId: String,
        name: String,
    ): Long {
        val id =
            playlistDao().insertPlaylist(
                PlaylistEntity(name = name, remoteId = remoteId, createdAt = 1000),
            )
        playlistStateDao().putIdentity(
            PlaylistSyncIdentity(remoteId, "", false, id, localOnly = true),
        )
        return id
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
        const val REPAIR_DB = "playlist-repair-v150.db"
        const val FIRST = "1111111111111111"
        const val SECOND = "2222222222222222"
    }
}
