package com.jpishimwe.syncplayer.data

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.data.local.SongTagLink
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.data.sync.SongFingerprint
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class SongFingerprintStorageTest {
    private lateinit var db: SyncPlayerDatabase
    private lateinit var reconciler: LibraryReconciler

    @Before
    fun setup() {
        db =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).build()
        reconciler =
            LibraryReconciler(
                db,
                db.songDao(),
                db.listeningHistoryDao(),
                db.playlistDao(),
                db.songOverrideDao(),
            )
    }

    @After
    fun close() {
        db.close()
    }

    @Test
    fun retagRecordsTheOldIdentityThroughItsLatestPlayAndKeepsHistoricalFingerprints() =
        runTest {
            val first = song(1, "Original")
            val twin = song(2, "Original")
            val history = db.listeningHistoryDao()
            reconciler.reconcile(listOf(first, twin), now = 50)
            history.recordLocalPlay(1L, 100L)
            history.recordLocalPlay(2L, 500L)

            val new = first.copy(title = "Retagged")
            reconciler.reconcile(listOf(new, twin), now = 150)
            history.recordLocalPlay(1L, 200L)

            val original = first.fingerprint()
            val current = new.fingerprint()
            assertEquals(current, db.songFingerprintDao().get(1L))
            assertEquals(original, db.songFingerprintDao().get(2L))
            assertEquals(
                listOf(SongTagLink(current, original, 500)),
                db.songFingerprintDao().links(),
            )
            assertEquals(
                mapOf(100L to original, 200L to current, 500L to original),
                history.getHistorySince(0).associate { it.playedAt to it.fingerprint },
            )
        }

    @Test
    fun relinkKeepsTheFingerprintAndPlayWithoutRecordingATagChange() =
        runTest {
            val first = song(1, "Original")
            val history = db.listeningHistoryDao()
            reconciler.reconcile(listOf(first), now = 50)
            history.recordLocalPlay(1L, 100L)

            val moved = first.copy(id = 2L)
            reconciler.reconcile(listOf(moved), now = 200)

            assertEquals(first.fingerprint(), db.songFingerprintDao().get(1L))
            assertEquals(first.fingerprint(), db.songFingerprintDao().get(2L))
            val play = history.getHistorySince(0).single()
            assertEquals(2L, play.songId)
            assertEquals(first.fingerprint(), play.fingerprint)
            history.recordLocalPlay(1L, 300L)
            assertEquals(first.fingerprint(), history.getHistorySince(200L).single().fingerprint)

            val replacement = song(1, "Replacement")
            reconciler.reconcile(listOf(moved, replacement), now = 400)
            history.recordLocalPlay(1L, 500L)
            assertEquals(
                replacement.fingerprint(),
                history.getHistorySince(400L).single().fingerprint,
            )
            assertTrue(db.songFingerprintDao().links().isEmpty())
        }

    private fun Song.fingerprint(): String = SongFingerprint.compute(title, artist, album, duration)

    private fun song(
        id: Long,
        title: String,
    ): Song =
        Song(
            id = id,
            title = title,
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1,
            duration = 200_000,
            trackNumber = 1,
            year = 2025,
            dateAdded = 0,
            contentUri = null,
            albumArtUri = null,
            displayName = "file-$id.mp3",
        )
}
