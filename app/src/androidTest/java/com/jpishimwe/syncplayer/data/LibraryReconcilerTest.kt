package com.jpishimwe.syncplayer.data

import androidx.room.Room
import androidx.room.withTransaction
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistDao
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.data.local.PlaylistSongCrossRef
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The primary suite for library reconciliation (#91, #92), against a real in-memory Room database.
 *
 * [LibraryReconciler] takes a `List<Song>` and a `now` directly, so there is no MediaStore, no
 * `ContentResolver` and no scanner fake anywhere here, and the 24-hour grace period is exercised
 * by passing a later `now` rather than by abstracting the clock.
 */
@RunWith(AndroidJUnit4::class)
class LibraryReconcilerTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var songDao: SongDao
    private lateinit var playlistDao: PlaylistDao
    private lateinit var historyDao: ListeningHistoryDao
    private lateinit var songOverrideDao: SongOverrideDao
    private lateinit var reconciler: LibraryReconciler

    private val t0 = 1_000_000L
    private val afterGrace = t0 + LibraryReconciler.MISS_GRACE_MS + 1

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
        songDao = database.songDao()
        playlistDao = database.playlistDao()
        historyDao = database.listeningHistoryDao()
        songOverrideDao = database.songOverrideDao()
        reconciler = LibraryReconciler(database, songDao, historyDao, playlistDao, songOverrideDao)
    }

    @After
    fun teardown() {
        database.close()
    }

    // ── the #92 fix: write only what changed ──────────────────────────────────

    @Test
    fun unchangedScan_writesNothingAndCountsAllUnchanged() =
        runTest {
            val library = listOf(song(1, "A"), song(2, "B"), song(3, "C"))
            songDao.insertAll(library.map { it.copy(lastModified = 555L) })

            val summary = reconciler.reconcile(library, now = t0)

            assertEquals(3, summary.unchanged)
            assertEquals(0, summary.updated)
            assertEquals(0, summary.inserted)
            // No UPDATE touched any row: lastModified is the sentinel, since nothing on the
            // unchanged path is allowed to write it.
            assertTrue(database.songSyncDao().getLiveRows().all { it.lastModified == 555L })
        }

    @Test
    fun changedTitle_updatesOnlyThatRow() =
        runTest {
            songDao.insertAll(
                listOf(song(1, "A"), song(2, "B")).map { it.copy(lastModified = 555L) },
            )

            val summary = reconciler.reconcile(listOf(song(1, "A renamed"), song(2, "B")), t0)

            assertEquals(1, summary.updated)
            assertEquals(1, summary.unchanged)
            val rows = database.songSyncDao().getLiveRows().associateBy { it.id }
            assertEquals("A renamed", rows.getValue(1L).title)
            // updateAudioMetadata writes provider columns only, so even the changed row keeps
            // its lastModified -- a scan is not a user edit.
            assertEquals(555L, rows.getValue(2L).lastModified)
        }

    @Test
    fun newFile_isInsertedWithDefaultUserMetadata() =
        runTest {
            songDao.insertAll(listOf(song(1, "A")))

            val summary = reconciler.reconcile(listOf(song(1, "A"), song(2, "New")), t0)

            assertEquals(1, summary.inserted)
            val new = songDao.getSongById(2L).first()!!
            assertEquals(0, new.rating)
            assertEquals(0, new.playCount)
            assertEquals(0L, new.deletedAt)
        }

    @Test
    fun scanPreservesRatingPlayCountAndLastPlayed() =
        runTest {
            songDao.insertAll(listOf(song(1, "Changed"), song(2, "Same")))
            songDao.setRating(1L, 5, modifiedAt = 100L)
            songDao.incrementPlayCount(1L, playedAt = 200L)
            songDao.setRating(2L, 3, modifiedAt = 100L)
            songDao.incrementPlayCount(2L, playedAt = 300L)

            // #92's acceptance criterion, on the changed and the unchanged path at once.
            reconciler.reconcile(listOf(song(1, "Changed!"), song(2, "Same")), t0)

            val rows = database.songSyncDao().getLiveRows().associateBy { it.id }
            assertEquals(5, rows.getValue(1L).rating)
            assertEquals(1, rows.getValue(1L).playCount)
            assertEquals(200L, rows.getValue(1L).lastPlayed)
            assertEquals(3, rows.getValue(2L).rating)
            assertEquals(300L, rows.getValue(2L).lastPlayed)
        }

    @Test
    fun discAndDisplayNameAreUpdatedOnAnExistingRow() =
        runTest {
            // The latent gap: updateAudioMetadata omitted `disc`, and insertAllIgnore skips
            // existing rows, so a multi-disc album stayed wrong forever on an upgraded install.
            songDao.insertAll(listOf(song(1, "Track").copy(disc = 1, displayName = "old.mp3")))

            reconciler.reconcile(
                listOf(song(1, "Track").copy(disc = 2, displayName = "new.mp3")),
                t0,
            )

            val row = songDao.getSongById(1L).first()!!
            assertEquals(2, row.disc)
            assertEquals("new.mp3", row.displayName)
        }

    // ── the #91 fix: miss streaks and tombstones ──────────────────────────────

    @Test
    fun missingFile_isNotDeletedOnFirstMiss() =
        runTest {
            songDao.insertAll(listOf(song(1, "A"), song(2, "Gone")))

            val summary = reconciler.reconcile(listOf(song(1, "A")), now = t0)

            assertEquals(1, summary.missing)
            assertEquals(0, summary.softDeleted)
            val row = songDao.getAllSongRowsIncludingDeleted().single { it.id == 2L }
            assertEquals(t0, row.firstMissedAt)
            assertEquals(0L, row.deletedAt)
            // Still visible: removable storage drops out for a scan or two all the time.
            assertEquals(2, songDao.getAllSongs().first().size)
        }

    @Test
    fun missingFile_isSoftDeletedAfterGracePeriod() =
        runTest {
            songDao.insertAll(listOf(song(1, "A"), song(2, "Gone")))
            reconciler.reconcile(listOf(song(1, "A")), now = t0)

            val summary = reconciler.reconcile(listOf(song(1, "A")), now = afterGrace)

            assertEquals(1, summary.softDeleted)
            val row = songDao.getAllSongRowsIncludingDeleted().single { it.id == 2L }
            assertEquals(afterGrace, row.deletedAt)
            assertEquals(listOf(1L), songDao.getAllSongs().first().map { it.id })
        }

    @Test
    fun missingFile_withinGracePeriod_isLeftAlone() =
        runTest {
            songDao.insertAll(listOf(song(1, "A"), song(2, "Gone")))
            reconciler.reconcile(listOf(song(1, "A")), now = t0)

            val summary = reconciler.reconcile(listOf(song(1, "A")), now = t0 + 60_000)

            assertEquals(0, summary.softDeleted)
            assertEquals(0, summary.missing)
            // The streak continues from the original stamp rather than restarting.
            val row = songDao.getAllSongRowsIncludingDeleted().single { it.id == 2L }
            assertEquals(t0, row.firstMissedAt)
        }

    @Test
    fun missingFile_reappearingClearsTheMissStreak() =
        runTest {
            songDao.insertAll(listOf(song(1, "A"), song(2, "Blip")))
            reconciler.reconcile(listOf(song(1, "A")), now = t0)

            reconciler.reconcile(listOf(song(1, "A"), song(2, "Blip")), now = t0 + 60_000)

            val row = songDao.getAllSongRowsIncludingDeleted().single { it.id == 2L }
            assertEquals(0L, row.firstMissedAt)
            assertEquals(0L, row.deletedAt)
        }

    @Test
    fun softDeletedFile_reappearing_isResurrected() =
        runTest {
            songDao.insertAll(listOf(song(1, "A"), song(2, "Gone")))
            songDao.setRating(2L, 4, modifiedAt = 10L)
            songDao.incrementPlayCount(2L, playedAt = 20L)
            reconciler.reconcile(listOf(song(1, "A")), now = t0)
            reconciler.reconcile(listOf(song(1, "A")), now = afterGrace)
            assertEquals(1, songDao.getAllSongs().first().size)

            reconciler.reconcile(listOf(song(1, "A"), song(2, "Gone")), now = afterGrace + 1)

            val row = songDao.getSongById(2L).first()
            assertNotNull(row)
            assertEquals(0L, row!!.deletedAt)
            assertEquals(0L, row.firstMissedAt)
            // The reason tombstones beat deletes: the user's data came back with the file.
            assertEquals(4, row.rating)
            assertEquals(1, row.playCount)
        }

    // ── re-link ───────────────────────────────────────────────────────────────

    @Test
    fun reIdedFile_relinksPlayCountRatingAndLastPlayed() =
        runTest {
            songDao.insertAll(listOf(song(1, "Moved")))
            songDao.setRating(1L, 5, modifiedAt = 10L)
            songDao.incrementPlayCount(1L, playedAt = 42L)

            // Same tags, same filename, new MediaStore id -- a move or an SD remount.
            val summary = reconciler.reconcile(listOf(song(9, "Moved")), now = t0)

            assertEquals(1, summary.relinked)
            assertEquals(0, summary.softDeleted)
            val moved = songDao.getSongById(9L).first()!!
            assertEquals(5, moved.rating)
            assertEquals(1, moved.playCount)
            assertEquals(42L, moved.lastPlayed)
        }

    @Test
    fun reIdedFile_relink_hardDeletesTheOldRow() =
        runTest {
            songDao.insertAll(listOf(song(1, "Moved")))

            reconciler.reconcile(listOf(song(9, "Moved")), now = t0)

            // Decision 6: hard delete, not a tombstone. This is what bounds tombstone growth
            // across a whole-library re-index.
            val ids = songDao.getAllSongRowsIncludingDeleted().map { it.id }
            assertEquals(listOf(9L), ids)
        }

    @Test
    fun reIdedFile_relink_repointsHistoryAndPlaylistMembership() =
        runTest {
            songDao.insertAll(listOf(song(1, "Moved")))
            val playlistId = playlistDao.insertPlaylist(PlaylistEntity(name = "Mix", createdAt = 1))
            playlistDao.addSongToPlaylist(
                PlaylistSongCrossRef(playlistId = playlistId, songId = 1L, position = 0),
            )
            historyDao.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 5))

            reconciler.reconcile(listOf(song(9, "Moved")), now = t0)

            assertEquals(listOf(9L), historyDao.getHistorySince(0L).map { it.songId })
            val members = playlistDao.getSongsForPlaylist(playlistId).first()
            assertEquals(listOf(9L), members.map { it.id })
            assertEquals(1, playlistDao.getSongCountForPlaylist(playlistId).first())
        }

    @Test
    fun relink_preservesLastModifiedAndThePendingRevision() =
        runTest {
            songDao.insertAll(listOf(song(1, "Moved").copy(lastModified = 5L)))
            val scanDao =
                object : SongDao by songDao {
                    override suspend fun getAllSongRowsIncludingDeleted(): List<Song> {
                        val beforeEdit = songDao.getAllSongRowsIncludingDeleted()
                        database.withTransaction {
                            songDao.setRating(1, 5, modifiedAt = 10L)
                            database.syncChangeDao().record(SyncChange.SONG_RATING, "1")
                        }
                        return beforeEdit
                    }
                }
            val scan =
                LibraryReconciler(database, scanDao, historyDao, playlistDao, songOverrideDao)
            scan.reconcile(listOf(song(9, "Moved")), now = t0)

            val after = songDao.getRawSongRow(9L)!!
            assertEquals(10L, after.lastModified)
            assertEquals(5, after.rating)
            assertEquals(
                "9",
                database
                    .syncChangeDao()
                    .pending()
                    .single()
                    .itemKey,
            )
        }

    @Test
    fun relink_requiresStrictOneToOne_twoGoneOneNew_doesNotRelink() =
        runTest {
            // Two stored rows share a key; one new row matches both. Ambiguous, so no re-link.
            songDao.insertAll(listOf(song(1, "Dup"), song(2, "Dup")))
            songDao.setRating(1L, 5, modifiedAt = 10L)

            val summary = reconciler.reconcile(listOf(song(9, "Dup")), now = t0)

            assertEquals(0, summary.relinked)
            assertEquals(1, summary.inserted)
            assertEquals(2, summary.missing)
            // The new row keeps default metadata rather than inheriting from a guessed match.
            assertEquals(0, songDao.getSongById(9L).first()!!.rating)
            // Both old rows fall through to the ordinary miss-streak path: stamped, still live.
            // (Their eventual tombstoning is missingFile_isSoftDeletedAfterGracePeriod's case.)
            val stamped = songDao.getAllSongRowsIncludingDeleted().filter { it.id in setOf(1L, 2L) }
            assertEquals(2, stamped.size)
            assertTrue(stamped.all { it.firstMissedAt == t0 && it.deletedAt == 0L })
        }

    @Test
    fun relink_requiresStrictOneToOne_oneGoneTwoNew_doesNotRelink() =
        runTest {
            songDao.insertAll(listOf(song(1, "Dup")))
            songDao.setRating(1L, 5, modifiedAt = 10L)

            // Same ambiguity from the other side: one gone, two candidates.
            val summary = reconciler.reconcile(listOf(song(8, "Dup"), song(9, "Dup")), now = t0)

            assertEquals(0, summary.relinked)
            assertEquals(2, summary.inserted)
            assertEquals(1, summary.missing)
            assertEquals(0, songDao.getSongById(8L).first()!!.rating)
            assertEquals(0, songDao.getSongById(9L).first()!!.rating)
        }

    @Test
    fun relink_distinguishesIdenticalTagsByFilename() =
        runTest {
            // Identical tags, so identical fingerprints -- on fingerprint alone both sides would
            // be 2:2 and nothing would re-link. The filename makes each pair 1:1. This is the
            // whole reason displayName is a column (decision 7 as revised by Q1).
            songDao.insertAll(
                listOf(
                    song(1, "Same").copy(displayName = "a.mp3"),
                    song(2, "Same").copy(displayName = "b.mp3"),
                ),
            )
            songDao.setRating(1L, 5, modifiedAt = 10L)
            songDao.setRating(2L, 2, modifiedAt = 10L)

            val summary =
                reconciler.reconcile(
                    listOf(
                        song(11, "Same").copy(displayName = "a.mp3"),
                        song(12, "Same").copy(displayName = "b.mp3"),
                    ),
                    now = t0,
                )

            assertEquals(2, summary.relinked)
            assertEquals(5, songDao.getSongById(11L).first()!!.rating)
            assertEquals(2, songDao.getSongById(12L).first()!!.rating)
        }

    @Test
    fun relink_fallsBackToFingerprintWhenDisplayNameIsBlank() =
        runTest {
            // A row stored before the v10 migration backfills to "". It must still be able to
            // re-link -- and does, because the new row's key falls back too when its own name is
            // blank. Still strictly 1:1.
            songDao.insertAll(listOf(song(1, "Old").copy(displayName = "")))
            songDao.setRating(1L, 4, modifiedAt = 10L)

            val summary =
                reconciler.reconcile(listOf(song(9, "Old").copy(displayName = "")), now = t0)

            assertEquals(1, summary.relinked)
            assertEquals(4, songDao.getSongById(9L).first()!!.rating)
        }

    // ── the guard ─────────────────────────────────────────────────────────────

    @Test
    fun emptyScan_skipsTheMissingBranchEntirely() =
        runTest {
            songDao.insertAll(listOf(song(1, "A"), song(2, "B")))

            val summary = reconciler.reconcile(emptyList(), now = t0)

            assertTrue(summary.skippedByGuard)
            assertEquals(0, summary.missing)
            assertEquals(0, summary.softDeleted)
            // A revoked permission must not empty the library.
            assertEquals(2, songDao.getAllSongs().first().size)
            assertTrue(songDao.getAllSongRowsIncludingDeleted().all { it.firstMissedAt == 0L })
        }

    @Test
    fun scanBelowHalfTheStoredCount_skipsMissingBranchButStillInserts() =
        runTest {
            songDao.insertAll((1L..10L).map { song(it, "S$it") })

            // 3 of 10 -- below MIN_SCAN_RATIO. One of the three is new.
            val summary =
                reconciler.reconcile(listOf(song(1, "S1"), song(2, "S2"), song(99, "New")), t0)

            assertTrue(summary.skippedByGuard)
            assertEquals(0, summary.missing)
            assertEquals(0, summary.softDeleted)
            // The guard is one-sided: a short scan is never evidence against a file it reported.
            assertEquals(1, summary.inserted)
            assertNotNull(songDao.getSongById(99L).first())
        }

    @Test
    fun scanAtExactlyHalf_doesNotTripTheGuard() =
        runTest {
            songDao.insertAll((1L..10L).map { song(it, "S$it") })

            val summary = reconciler.reconcile((1L..5L).map { song(it, "S$it") }, now = t0)

            assertFalse(summary.skippedByGuard)
            assertEquals(5, summary.missing)
        }

    // ── the headline ──────────────────────────────────────────────────────────

    @Test
    fun duplicateAlbum_collapsesToOneAfterReconcile() =
        runTest {
            // The #91 headline, and [[status]]'s worst known defect. A re-index gave every track
            // a new _ID and a new albumId while the old rows survived, so getAllAlbums grouped
            // into two tiles with disagreeing counts.
            songDao.insertAll(
                listOf(
                    song(1, "T1", albumId = 100).copy(displayName = "t1.mp3"),
                    song(2, "T2", albumId = 100).copy(displayName = "t2.mp3"),
                ),
            )
            assertEquals(
                1,
                database
                    .librarySummaryDao()
                    .getAllAlbums()
                    .first()
                    .size,
            )

            val summary =
                reconciler.reconcile(
                    listOf(
                        song(11, "T1", albumId = 200).copy(displayName = "t1.mp3"),
                        song(12, "T2", albumId = 200).copy(displayName = "t2.mp3"),
                    ),
                    now = t0,
                )

            assertEquals(2, summary.relinked)
            val albums = database.librarySummaryDao().getAllAlbums().first()
            assertEquals(1, albums.size)
            assertEquals(2, albums.single().songCount)
            assertEquals(1, database.librarySummaryDao().getAlbumCount().first())
        }

    @Test
    fun summaryCountsMatchTheWorkDone() =
        runTest {
            songDao.insertAll(
                listOf(
                    song(1, "Unchanged"),
                    song(2, "WillChange"),
                    song(3, "WillVanish"),
                    song(4, "WillMove"),
                ),
            )

            val summary =
                reconciler.reconcile(
                    listOf(
                        song(1, "Unchanged"),
                        song(2, "Changed"),
                        song(5, "Brand New"),
                        song(40, "WillMove"),
                    ),
                    now = t0,
                )

            assertEquals(4, summary.scanned)
            assertEquals(4, summary.stored)
            assertEquals(1, summary.unchanged)
            assertEquals(1, summary.updated)
            // Both id 5 and id 40 are inserts; 40 is then re-linked to the old id 4.
            assertEquals(2, summary.inserted)
            assertEquals(1, summary.relinked)
            assertEquals(1, summary.missing)
            assertEquals(0, summary.softDeleted)
            assertFalse(summary.skippedByGuard)
            // Old id 4 is hard-deleted by the re-link; id 3 stays as a live, missed row.
            assertNull(songDao.getAllSongRowsIncludingDeleted().find { it.id == 4L })
            val stillMissed = songDao.getAllSongRowsIncludingDeleted().single { it.id == 3L }
            assertEquals(t0, stillMissed.firstMissedAt)
        }

    // ── #93: user-owned hygiene state survives a rescan and a re-link ─────────────────────────

    @Test
    fun hiddenSong_survivesRescan() =
        runTest {
            val song1 = song(1, "Track 1")
            reconciler.reconcile(listOf(song1), now = t0)
            songDao.setHiddenAt(1L, at = t0, modifiedAt = t0)

            // clearMissing runs for every rescanned id; it must not touch hiddenAt.
            reconciler.reconcile(listOf(song1), now = t0 + 1000)

            val stored = songDao.getAllSongRowsIncludingDeleted().single { it.id == 1L }
            assertEquals(t0, stored.hiddenAt)
            assertEquals(t0, stored.hiddenModifiedAt)
        }

    @Test
    fun hiddenSong_carriedAcrossRelink() =
        runTest {
            reconciler.reconcile(listOf(song(1, "Track 1")), now = t0)
            songDao.setHiddenAt(1L, at = t0, modifiedAt = t0 + 5)

            // The file is re-IDed to 100.
            reconciler.reconcile(listOf(song(100, "Track 1")), now = t0 + 1000)

            val relinked = songDao.getAllSongRowsIncludingDeleted().single { it.id == 100L }
            assertEquals(t0, relinked.hiddenAt)
            assertEquals(t0 + 5, relinked.hiddenModifiedAt)
        }

    @Test
    fun songOverride_repointedAcrossRelink() =
        runTest {
            reconciler.reconcile(listOf(song(1, "Track 1")), now = t0)
            songOverrideDao.upsert(
                SongOverrideEntity(songId = 1L, title = "Custom Title", lastModified = t0),
            )

            reconciler.reconcile(listOf(song(100, "Track 1")), now = t0 + 1000)

            val overrideForNew = songOverrideDao.get(100L).first()
            assertNotNull(overrideForNew)
            assertEquals("Custom Title", overrideForNew?.title)
            assertEquals(t0, overrideForNew?.lastModified)
            assertNull(songOverrideDao.get(1L).first())
        }

    private fun song(
        id: Long,
        title: String,
        albumId: Long = 1,
    ) = Song(
        id = id,
        title = title,
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = albumId,
        duration = 200_000,
        trackNumber = 1,
        disc = 1,
        year = 2024,
        dateAdded = 1000L,
        contentUri = "content://media/external/audio/media/$id",
        albumArtUri = "content://media/external/audio/albumart/$albumId",
        displayName = "$title.mp3",
    )
}
