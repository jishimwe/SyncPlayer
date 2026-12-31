package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jpishimwe.syncplayer.data.local.HistoryDisplayAccount
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PlaylistStateStorageTest {
    @Test
    fun identicalCloudIdsFromDifferentAccountsKeepDistinctDisplayRowsAndNoDeletion() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val database =
                Room
                    .inMemoryDatabaseBuilder(
                        context,
                        SyncPlayerDatabase::class.java,
                    ).build()
            try {
                val state = database.playlistStateDao()
                val transactions = RoomTransactionRunner(database)
                val projection = PlaylistStateProjection(database)
                val edits = PlaylistStateEdits(database, projection)
                transactions.run {
                    for (account in listOf("alice", "bob")) {
                        val payload =
                            PlaylistOperationCodec.encode(
                                listOf(PlaylistOperation.Name(account, 1, account)),
                            )
                        state.put(PlaylistStateRow(account, "same-id", "writer", payload))
                    }
                    database.songCountDao().showAccount(HistoryDisplayAccount(account = "alice"))
                    projection.refresh("alice")
                }
                assertEquals(
                    listOf("alice"),
                    database
                        .playlistDao()
                        .getAllPlaylists()
                        .first()
                        .map { it.name },
                )
                val alice = checkNotNull(state.identity("alice", "same-id")?.displayId)
                transactions.run {
                    database.songCountDao().showAccount(HistoryDisplayAccount(account = "bob"))
                    projection.refresh("bob")
                    projection.refreshPlaylist("alice", "same-id")
                }
                val bob = checkNotNull(state.identity("bob", "same-id")?.displayId)
                assertNotEquals(alice, bob)
                assertEquals(0L, state.display(alice)?.deletedAt)
                assertFalse(edits.canEdit(alice))
                assertTrue(edits.canEdit(bob))
                val rollback = PlaylistRollbackMembers(database)
                assertEquals("same-id", rollback.cloudId(checkNotNull(state.display(bob)), "bob"))
                assertEquals(null, rollback.cloudId(checkNotNull(state.display(alice)), "bob"))
                assertEquals(
                    listOf("bob"),
                    database
                        .playlistDao()
                        .getAllPlaylists()
                        .first()
                        .map { it.name },
                )
                transactions.run { projection.refresh("alice") }
                assertEquals(
                    listOf("alice"),
                    database
                        .playlistDao()
                        .getAllPlaylists()
                        .first()
                        .map { it.name },
                )
            } finally {
                database.close()
            }
        }
}
