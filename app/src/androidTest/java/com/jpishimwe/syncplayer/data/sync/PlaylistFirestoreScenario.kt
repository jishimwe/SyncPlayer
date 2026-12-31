package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.jpishimwe.syncplayer.data.PlaylistRepositoryImpl
import com.jpishimwe.syncplayer.data.local.HistoryDisplayAccount
import com.jpishimwe.syncplayer.data.local.PlaylistEditNote
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSyncIdentity
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue

internal suspend fun verifyPlaylistJoin(
    firestore: FirebaseFirestore,
    account: String,
    historyCloud: HistoryCloud,
    fingerprint: String,
) {
    val context = ApplicationProvider.getApplicationContext<Context>()
    val testAccount = account
    val db = Room.inMemoryDatabaseBuilder(context, SyncPlayerDatabase::class.java).build()
    try {
        val source =
            firestore
                .collection(
                    "users",
                ).document(account)
                .collection("playlists")
                .document("legacy-playlist")
        val legacy =
            FirestorePlaylist(
                name = "Missing tracks",
                createdAt = 1_000,
                lastModified = 1_000,
                songs =
                    listOf(
                        FirestorePlaylistSong(fingerprint, 0),
                        FirestorePlaylistSong(fingerprint, 1),
                    ),
            )
        source.set(legacy).await()
        val projection = PlaylistStateProjection(db)
        val transactions = RoomTransactionRunner(db)
        val state = db.playlistStateDao()
        val oldLocalId =
            transactions.run {
                val id =
                    db.playlistDao().insertPlaylist(
                        PlaylistEntity(
                            name = "Tablet only",
                            createdAt = 1_000,
                            remoteId = "legacy-playlist",
                        ),
                    )
                state.putIdentity(
                    PlaylistSyncIdentity("legacy-playlist", "", false, id, localOnly = true),
                )
                db.playlistEditDao().insert(
                    PlaylistEditNote(
                        playlistId = id,
                        revision = 1,
                        operation = "rename",
                        value = "Tablet only",
                    ),
                )
                db.syncChangeDao().record(SyncChange.PLAYLIST, id.toString())
                db.songCountDao().showAccount(HistoryDisplayAccount(account = account))
                id
            }
        val edits =
            PlaylistEditRecorder(
                db.syncChangeDao(),
                db.playlistEditDao(),
                PlaylistStateEdits(db, projection),
            )
        val repository =
            PlaylistRepositoryImpl(db.playlistDao(), db.songSyncDao(), transactions, edits, state)
        repository.renamePlaylist(oldLocalId, "Edited on tablet")
        val adapter = FirestorePlaylistStateCloud(firestore)
        val sync =
            ServerPlaylistSync(
                db,
                adapter,
                SyncRepositoryImpl(firestore),
                PlaylistLegacyJoin(db, projection),
                projection,
                transactions,
                HistoryTestAuth().apply { this.account = testAccount },
                context,
            )
        sync.sync(account, "test-writer", historyCloud.heartbeat(account, "test-writer"))
        val projected = db.playlistStateDao().entries(account, "legacy-playlist")
        assertEquals(2, projected.size)
        assertNull(projected.first().songId)
        val synced = adapter.page(account, 0, 0, after = null, joining = true).single()
        val decoded = listOf(checkNotNull(synced.row)).decoded()
        assertEquals(2, mergePlaylist(decoded).entries.size)
        assertEquals(legacy.name, mergePlaylist(decoded).name)
        assertEquals("Edited on tablet", state.display(oldLocalId)?.name)
        assertEquals(
            listOf("Tablet only", "Edited on tablet"),
            db.playlistEditDao().forPlaylist(oldLocalId).map { it.value },
        )
        assertTrue(state.identityForDisplay(oldLocalId)?.localOnly == true)
        assertNull(
            PlaylistRollbackMembers(db).cloudId(checkNotNull(state.display(oldLocalId)), account),
        )
        assertFalse(sync.hasPending(account, "test-writer"))
        assertEquals(
            legacy,
            source.get(Source.SERVER).await().toObject(FirestorePlaylist::class.java),
        )
    } finally {
        db.close()
    }
}
