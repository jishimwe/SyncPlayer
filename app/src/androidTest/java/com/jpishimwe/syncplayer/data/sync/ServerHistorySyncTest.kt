package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.data.LibraryReconciler
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class ServerHistorySyncTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private lateinit var db: SyncPlayerDatabase
    private val auth = HistoryTestAuth()
    private val cloud = HistoryTestCloud()
    private val track =
        Song(
            id = 1,
            title = "Song",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1,
            duration = 180_000,
            trackNumber = 1,
            year = 2020,
            dateAdded = 0,
            contentUri = null,
            albumArtUri = null,
        )
    private val fingerprint =
        SongFingerprint.compute(
            track.title,
            track.artist,
            track.album,
            track.duration,
        )

    @Before
    fun setup() {
        db = Room.inMemoryDatabaseBuilder(context, SyncPlayerDatabase::class.java).build()
    }

    @After
    fun close() {
        db.close()
    }

    @Test
    fun resumesSameTimestampPageAndDisplaysMissingHistoryWhenTheFileArrives() =
        runTest {
            val plays = (1L..600L).map { play(it, cloud.now - 100) }
            cloud.modern["a"] = plays
            cloud.interruptAfterFirstPage = true
            val sync = protocol()
            expectFailure { sync.sync("a", Long.MAX_VALUE) }
            assertEquals(
                plays.sortedBy { it.id }[499].id,
                db.historySyncDao().progress("a")?.pageId,
            )
            assertTrue(db.listeningHistoryDao().getHistorySince(0).isEmpty())

            cloud.interruptAfterFirstPage = false
            cloud.now += 1_000_000_000L
            protocol().sync("a", 0)
            assertEquals(1, cloud.firstPageReads)
            assertTrue(db.historySyncDao().progress("a")!!.joined)
            assertTrue(db.listeningHistoryDao().getHistorySince(0).isEmpty())

            scanTrack()
            assertEquals(600, db.listeningHistoryDao().getHistorySince(0).size)
            assertTrue(cloud.writes.isEmpty())
        }

    @Test
    fun backsUpTheCursorAndRetriesUnreadableOrPendingDocumentsById() =
        runTest {
            scanTrack()
            val oldStamp = cloud.now - 800_000_000L
            val damaged = play(1, oldStamp).copy(play = null)
            val pending = play(2, oldStamp).copy(pending = true)
            cloud.modern["a"] = listOf(damaged, pending)
            protocol().sync("a", 0)
            assertTrue(db.listeningHistoryDao().getHistorySince(0).isEmpty())
            assertEquals(2, db.historySyncDao().retries("a").size)

            val late = play(3, cloud.now - 100_000_000L)
            cloud.modern["a"] = listOf(play(1, oldStamp), play(2, oldStamp), late)
            cloud.now += 1_000_000_000L
            protocol().sync("a", 0)
            assertEquals(
                setOf(1L, 2L, 3L),
                db
                    .listeningHistoryDao()
                    .getHistorySince(0)
                    .map {
                        it.playedAt
                    }.toSet(),
            )
            assertTrue(db.historySyncDao().retries("a").isEmpty())
            assertEquals(2, cloud.rereads)
        }

    @Test
    fun accountSwitchOmitsDownloadedPlaysAndLeavesOtherKindsQueued() =
        runTest {
            scanTrack()
            db.listeningHistoryDao().recordLocalPlay(track.id, 80)
            db.syncChangeDao().record(SyncChange.PLAYLIST, "10")
            db.listeningHistoryDao().insertListeningHistory(
                ListeningHistoryEntity(
                    songId = track.id,
                    playedAt = 60,
                    fingerprint = fingerprint,
                    localOnly = true,
                ),
            )
            cloud.legacyByAccount["a"] = listOf(play(10, cloud.now))
            cloud.legacyByAccount["b"] = listOf(play(20, cloud.now))
            protocol().sync("a", 911)
            val first = db.historySyncDao().device()!!

            auth.account = "b"
            db.historySyncDao().hideOtherAccounts("b")
            db.historySyncDao().projectActiveHistory()
            assertEquals(
                setOf(60L, 80L),
                db
                    .listeningHistoryDao()
                    .getHistorySince(0)
                    .map { it.playedAt }
                    .toSet(),
            )
            protocol().sync("b", 0)
            assertEquals(
                setOf(20L, 60L, 80L),
                db
                    .listeningHistoryDao()
                    .getHistorySince(0)
                    .map {
                        it.playedAt
                    }.toSet(),
            )
            assertEquals(
                setOf(20L, 80L),
                cloud.writes
                    .getValue("b")
                    .map { it.playedAt }
                    .toSet(),
            )
            assertEquals(first.deviceId, db.historySyncDao().device()!!.deviceId)
            assertTrue(db.syncChangeDao().hasPending())

            auth.account = "a"
            protocol().sync("a", 0)
            assertEquals(
                setOf(10L, 60L, 80L),
                db
                    .listeningHistoryDao()
                    .getHistorySince(0)
                    .map {
                        it.playedAt
                    }.toSet(),
            )
            assertEquals(3, cloud.legacyReads)
            assertEquals(911L, db.historySyncDao().device()!!.legacyLastSync)
        }

    @Test
    fun aCopiedDatabaseGetsANewDeviceIdAndFailedReadsKeepLocalPlaysPending() =
        runTest {
            scanTrack()
            db.listeningHistoryDao().recordLocalPlay(track.id, 80)
            cloud.offline = true
            expectFailure { protocol().sync("a", 0) }
            val initial = db.historySyncDao().device()!!
            assertTrue(db.historySyncDao().hasPendingLocal())
            assertFalse(db.historySyncDao().progress("a")!!.joined)
            assertTrue(cloud.writes.isEmpty())

            db.historySyncDao().putDevice(initial.copy(installation = "another installation"))
            cloud.offline = false
            protocol().sync("a", 0)
            assertNotEquals(initial.deviceId, db.historySyncDao().device()!!.deviceId)
            assertFalse(db.historySyncDao().hasPendingLocal())
        }

    @Test
    fun aCrashDuringThePageTransactionRollsBackItsCheckpoint() =
        runTest {
            scanTrack()
            cloud.modern["a"] = (1L..500L).map { play(it, cloud.now - 1) }
            val crashing =
                object : TransactionRunner {
                    override suspend fun <T> run(block: suspend () -> T): T =
                        db.withTransaction {
                            val result = block()
                            check(
                                db.historySyncDao().progress("a")?.pageId == null,
                            ) { "interrupted" }
                            result
                        }
                }

            expectFailure { protocol(crashing).sync("a", 0) }
            assertNull(db.historySyncDao().progress("a")!!.pageId)
            db.historySyncDao().projectActiveHistory()
            assertTrue(db.listeningHistoryDao().getHistorySince(0).isEmpty())
            protocol().sync("a", 0)
            assertEquals(500, db.listeningHistoryDao().getHistorySince(0).size)
        }

    private fun protocol(
        transactions: TransactionRunner = RoomTransactionRunner(db),
    ): ServerHistorySync =
        ServerHistorySync(
            cloud,
            db.historySyncDao(),
            db.listeningHistoryDao(),
            transactions,
            auth,
            HistoryInstallation(context),
        )

    private suspend fun scanTrack() {
        LibraryReconciler(
            db,
            db.songDao(),
            db.listeningHistoryDao(),
            db.playlistDao(),
            db.songOverrideDao(),
        ).reconcile(listOf(track))
    }

    private fun play(
        playedAt: Long,
        stamp: Long,
    ): HistoryCloudDocument {
        val play = HistoryPlay(fingerprint, playedAt)
        return HistoryCloudDocument(play.documentId, stamp, play)
    }

    private suspend fun expectFailure(block: suspend () -> Unit) {
        try {
            block()
            error("Expected the sync to stop")
        } catch (e: IllegalStateException) {
            assertTrue(e.message == "interrupted" || e.message == "offline")
        }
    }
}
