package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.Timestamp
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SongStateRow
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class FirestoreHistoryEmulatorTest {
    private lateinit var firestore: FirebaseFirestore
    private lateinit var account: String
    private lateinit var cloud: HistoryCloud

    @Before
    fun setup() {
        assumeTrue(InstrumentationRegistry.getArguments().getString("firestoreEmulator") == "true")
        val context = ApplicationProvider.getApplicationContext<Context>()
        val options =
            FirebaseOptions
                .Builder()
                .setProjectId("demo-syncplayer")
                .setApplicationId("1:123456789:android:abcd1234")
                .setApiKey("fake-api-key")
                .build()
        val existing = FirebaseApp.getApps(context).firstOrNull { it.name == EMULATOR_APP }
        val app = existing ?: FirebaseApp.initializeApp(context, options, EMULATOR_APP)
        firestore = FirebaseFirestore.getInstance(app)
        val auth = FirebaseAuth.getInstance(app)
        if (existing == null) {
            firestore.useEmulator("10.0.2.2", 8080)
            firestore.firestoreSettings =
                firestoreSettings { setLocalCacheSettings(memoryCacheSettings {}) }
            auth.useEmulator("10.0.2.2", 9099)
        }
        auth.signOut()
        account =
            runBlocking {
                withTimeout(30_000) { checkNotNull(auth.signInAnonymously().await().user).uid }
            }
        cloud = FirestoreHistoryCloud(firestore)
    }

    @Test
    fun artistMergeSyncPublishesDirectEditsAndFlattensOnlyTheDisplay() =
        runBlocking {
            withTimeout(60_000) {
                verifyAliasSync(firestore, account, cloud)
            }
        }

    @Test
    fun playlistJoinPublishesLegacyEntriesWhoseFilesAreMissing() =
        runBlocking {
            withTimeout(60_000) {
                verifyPlaylistJoin(firestore, account, cloud, FINGERPRINT)
            }
        }

    @Test
    fun songStateReadsBackItsOwnRatingAndRebasesARestoredPendingEdit() =
        runBlocking {
            withTimeout(60_000) {
                val songCloud = FirestoreSongStateCloud(firestore)
                val original =
                    SongStateRow(
                        account,
                        "device-a",
                        FINGERPRINT,
                        revision = 2,
                        rating = 5,
                        ratingTime = 200,
                    )
                assertEquals(original, songCloud.save(original, acknowledged = 1))
                val pending = original.copy(rating = 0, ratingTime = 150, ratingRevision = 2)
                val restored = checkNotNull(songCloud.save(pending, acknowledged = 1))
                assertEquals(0, restored.rating)
                assertEquals(201L, restored.ratingTime)
                assertEquals(3L, restored.revision)
                val end = cloud.heartbeat(account, "device-b")
                val page = songCloud.page(account, 0, end, after = null, joining = false)
                assertEquals(listOf(restored), page.mapNotNull { it.state })

                val counted = HistoryPlay(FINGERPRINT, 300, counted = true)
                assertEquals(setOf(counted), cloud.createPlays(account, listOf(counted)))
                assertEquals(
                    counted,
                    cloud.reread(account, counted.documentId, legacy = false).play,
                )
            }
        }

    @Test
    fun historyMeasuresJoinQuietSyncAndASingleUpload() =
        runBlocking {
            withTimeout(60_000) {
                val context = ApplicationProvider.getApplicationContext<Context>()
                val db =
                    Room
                        .inMemoryDatabaseBuilder(
                            context,
                            SyncPlayerDatabase::class.java,
                        ).build()
                try {
                    val counts = CountingHistoryCloud(cloud)
                    val auth =
                        HistoryTestAuth().apply {
                            this.account =
                                this@FirestoreHistoryEmulatorTest.account
                        }
                    val sync =
                        ServerHistorySync(
                            counts,
                            db.historySyncDao(),
                            db.listeningHistoryDao(),
                            RoomTransactionRunner(db),
                            auth,
                            HistoryInstallation(context),
                        )
                    sync.sync(account, 0)
                    assertEquals(listOf("heartbeat", "initial:0", "legacy:0"), counts.calls)
                    counts.calls.clear()
                    sync.sync(account, 0)
                    assertEquals(listOf("heartbeat", "query:0"), counts.calls)

                    db.listeningHistoryDao().insertListeningHistory(
                        ListeningHistoryEntity(
                            songId = 1,
                            playedAt = 30,
                            fingerprint = FINGERPRINT,
                        ),
                    )
                    counts.calls.clear()
                    sync.sync(account, 0)
                    assertEquals(listOf("heartbeat", "query:0", "create:1"), counts.calls)
                    assertEquals(1, versionTwo("plays").get(Source.SERVER).await().size())
                } finally {
                    db.close()
                }
            }
        }

    @Test
    fun serverTimestampAndDocumentIdCursorResumeAcrossAnEqualTimeBoundary() =
        runBlocking {
            withTimeout(90_000) {
                val reference = versionTwo("plays")
                val stamp = Timestamp(1, 123_456_000)
                val items = (1L..501L).map { HistoryPlay(FINGERPRINT, it) }
                for (page in items.chunked(500)) {
                    val batch = firestore.batch()
                    for (play in page) {
                        batch.set(
                            reference.document(play.documentId),
                            fields(play, stamp),
                        )
                    }
                    batch.commit().await()
                }
                val time = cloud.heartbeat(account, "test-device")
                assertTrue(time > 1_123_456L)
                val page = cloud.plays(account, 0, time, null)
                assertEquals(500, page.size)
                val last = page.last()
                assertEquals(1_123_456L, last.updatedAt)
                val tail =
                    cloud.plays(
                        account,
                        0,
                        time,
                        HistoryPageCursor(last.updatedAt!!, last.id),
                    )
                assertEquals(1, tail.size)
                assertEquals(items.toSet(), (page + tail).mapNotNull { it.play }.toSet())
            }
        }

    @Test
    fun repeatUploadPreservesCountedPlaysAndMalformedDocuments() =
        runBlocking {
            withTimeout(60_000) {
                val plays = versionTwo("plays")
                val created = HistoryPlay(FINGERPRINT, 10)
                val counted = HistoryPlay(FINGERPRINT, 20)
                val malformed = HistoryPlay(FINGERPRINT, 30)
                val missingTimestamp = HistoryPlay(FINGERPRINT, 40)
                val stamp = Timestamp(1, 0)
                plays
                    .document(
                        counted.documentId,
                    ).set(fields(counted, stamp) + ("counted" to true))
                    .await()
                plays
                    .document(
                        malformed.documentId,
                    ).set(fields(malformed, stamp) - "counted")
                    .await()
                plays
                    .document(missingTimestamp.documentId)
                    .set(
                        fields(missingTimestamp, stamp) - "updatedAt",
                    ).await()
                val broken =
                    cloud.initialPlays(account, null).single {
                        it.id ==
                            missingTimestamp.documentId
                    }
                assertNull(broken.play)
                val legacy = firestore.collection("users").document(account).collection("history")
                legacy
                    .document("old-copy")
                    .set(
                        mapOf("fingerprint" to created.fingerprint, "playedAt" to created.playedAt),
                    ).await()
                assertEquals(listOf(created), cloud.legacy(account, null).mapNotNull { it.play })

                repeat(2) {
                    assertEquals(
                        setOf(created, counted.copy(counted = true)),
                        cloud.createPlays(account, listOf(created, counted, malformed)),
                    )
                }
                val stored = plays.document(created.documentId).get(Source.SERVER).await()
                assertEquals(false, stored.getBoolean("counted"))
                assertFalse(stored.metadata.hasPendingWrites())
                val untouched = plays.document(counted.documentId).get(Source.SERVER).await()
                assertEquals(true, untouched.getBoolean("counted"))
                assertEquals(stamp, untouched.getTimestamp("updatedAt"))
                assertNull(cloud.reread(account, malformed.documentId, false).play)
                assertEquals(1, legacy.get(Source.SERVER).await().size())
            }
        }

    private fun versionTwo(name: String): CollectionReference =
        firestore
            .collection(
                "users",
            ).document(account)
            .collection("sync")
            .document("2")
            .collection(name)

    private fun fields(
        play: HistoryPlay,
        updatedAt: Timestamp,
    ): Map<String, Any> =
        mapOf(
            "fingerprint" to play.fingerprint,
            "playedAt" to play.playedAt,
            "counted" to false,
            "updatedAt" to updatedAt,
        )

    private companion object {
        const val EMULATOR_APP = "syncplayer-emulator-tests"
        const val FINGERPRINT = "0123456789abcdef"
    }
}
