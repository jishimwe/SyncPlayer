package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.jpishimwe.syncplayer.data.local.HistorySyncPlay
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.SongFingerprintRow
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class CountedPlayStorageTest {
    @Test
    fun signedOutPlaysAreSharedAndSignedInPlaysStayWithTheirAccount() =
        runBlocking {
            val context = ApplicationProvider.getApplicationContext<Context>()
            val db =
                Room
                    .inMemoryDatabaseBuilder(
                        context,
                        SyncPlayerDatabase::class.java,
                    ).build()
            try {
                val fingerprint = "0123456789abcdef"
                db.songDao().insertAll(listOf(song(1), song(2)))
                db.songFingerprintDao().put(
                    listOf(SongFingerprintRow(1, fingerprint), SongFingerprintRow(2, fingerprint)),
                )
                db.openHelper.writableDatabase.execSQL(
                    "INSERT INTO local_song_baselines VALUES ('$fingerprint', 1, 10)",
                )
                val history = db.listeningHistoryDao()
                history.insertListeningHistory(
                    ListeningHistoryEntity(
                        songId = 1,
                        playedAt = 10,
                        fingerprint = fingerprint,
                        localOnly = true,
                    ),
                )
                db.songCountDao().recordCountedPlay(songId = 1, playedAt = 20, account = null)
                db.songCountDao().recordCountedPlay(songId = 1, playedAt = 30, account = "alice")
                val stored = db.historySyncDao()
                stored.confirm(
                    listOf(
                        HistorySyncPlay("alice", fingerprint, 10, sent = true),
                        HistorySyncPlay("alice", fingerprint, 15, sent = true),
                        HistorySyncPlay("alice", fingerprint, 20, sent = true, counted = true),
                    ),
                )

                db.songCountDao().projectCounts("alice")
                assertEquals(
                    listOf(4, 4),
                    db.songSyncDao().getAllRowsForSync().map { it.playCount },
                )

                db.songCountDao().projectCounts("bob")
                assertEquals(
                    listOf(2, 2),
                    db.songSyncDao().getAllRowsForSync().map { it.playCount },
                )
                assertEquals(listOf(20L), stored.pendingLocal("bob").map { it.playedAt })

                db.songCountDao().projectCounts(null)
                assertEquals(
                    listOf(2, 2),
                    db.songSyncDao().getAllRowsForSync().map { it.playCount },
                )
                assertEquals(listOf(20L, 30L), stored.pendingLocal("alice").map { it.playedAt })
            } finally {
                db.close()
            }
        }

    private fun song(id: Long): Song =
        Song(
            id = id,
            title = "Song",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            duration = 180_000,
            albumId = 1,
            trackNumber = 1,
            year = 2026,
            dateAdded = 0,
            contentUri = null,
            albumArtUri = null,
        )
}
