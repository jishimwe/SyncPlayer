package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import androidx.test.core.app.ApplicationProvider
import androidx.test.platform.app.InstrumentationRegistry
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.firestoreSettings
import com.google.firebase.firestore.memoryCacheSettings
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test

class LegacySyncRecoveryTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()

    @get:Rule
    val migrations =
        MigrationTestHelper(
            InstrumentationRegistry.getInstrumentation(),
            SyncPlayerDatabase::class.java,
        )

    @After
    fun cleanup() {
        val stage = InstrumentationRegistry.getArguments().getString("recoveryStage")
        if (stage?.endsWith("-join") == true) return
        context.deleteDatabase("upgrade-phone.db")
        context.deleteDatabase("upgrade-tablet.db")
    }

    @Test
    fun freshV141UpgradeSharesOnlyAccountOwnedLegacyData() =
        runBlocking {
            verifyRecovery(16)
        }

    @Test
    fun recoveryAfterV1502ConvergesWithoutPublishingPrivateData() =
        runBlocking {
            verifyRecovery(21)
        }

    private suspend fun verifyRecovery(version: Int) {
        val args = InstrumentationRegistry.getArguments()
        assumeTrue(args.getString("firestoreEmulator") == "true")
        withTimeout(90_000) {
            val app = emulatorApp()
            val auth = FirebaseAuth.getInstance(app)
            auth.signOut()
            val stage = args.getString("recoveryStage")
            if (stage != null) {
                val email = checkNotNull(args.getString("recoveryEmail"))
                val user =
                    auth
                        .signInWithEmailAndPassword(
                            email,
                            RECOVERY_TEST_PASSWORD,
                        ).await()
                        .user
                verifyCrossDeviceStage(
                    context,
                    migrations,
                    FirebaseFirestore.getInstance(app),
                    checkNotNull(user).uid,
                    version,
                    stage,
                )
                return@withTimeout
            }
            val account = checkNotNull(auth.signInAnonymously().await().user).uid
            val firestore = FirebaseFirestore.getInstance(app)
            val user = firestore.collection("users").document(account)
            val song = user.collection("songs").document(LEGACY_TRACK)
            val history = user.collection("history")
            val playlist = user.collection("playlists").document(SHARED_PLAYLIST)
            val legacy = legacyPlaylist()
            playlist.set(legacy).await()
            user
                .collection("playlists")
                .document(DELETED_PLAYLIST)
                .set(legacy.copy(name = "Deleted offline"))
                .await()
            song.set(FirestoreSongMetadata(playCount = 3, lastPlayed = 300)).await()
            history.document("initial").set(FirestoreHistoryEvent(LEGACY_TRACK, 300)).await()

            val phone =
                openLegacyDevice(context, migrations, firestore, account, version, tablet = false)
            try {
                val tablet =
                    openLegacyDevice(
                        context,
                        migrations,
                        firestore,
                        account,
                        version,
                        tablet = true,
                    )
                try {
                    phone.sync()
                    assertEquals(3, phone.playCount())
                    // The tablet's final old-version upload lands after the phone has joined.
                    song.set(FirestoreSongMetadata(playCount = 7, lastPlayed = 700)).await()
                    history.document("late").set(FirestoreHistoryEvent(LEGACY_TRACK, 700)).await()
                    tablet.sync()
                    phone.sync()
                    assertEquals(7, phone.playCount())
                    assertEquals(7, tablet.playCount())

                    for ((device, playedAt) in listOf(phone to 1000L, tablet to 2000L)) {
                        device.db.listeningHistoryDao().insertListeningHistory(
                            ListeningHistoryEntity(
                                songId = 1,
                                playedAt = playedAt,
                                fingerprint = LEGACY_TRACK,
                                recordingAccount = account,
                                counted = true,
                            ),
                        )
                        device.sync()
                    }
                    repeat(2) {
                        phone.sync()
                        tablet.sync()
                    }
                    for (device in listOf(phone, tablet)) {
                        assertEquals(9, device.playCount())
                        val rows =
                            device.db
                                .playlistDao()
                                .getAllPlaylists()
                                .first()
                        assertEquals(1, rows.count { it.name == "Edited before upgrade" })
                        assertEquals(0, rows.count { it.name == "Deleted offline" })
                        val store = device.db.playlistStateDao()
                        val id = checkNotNull(store.identity(account, SHARED_PLAYLIST)?.displayId)
                        assertEquals(listOf(1L, 2L), store.displaySongIds(id))
                        assertNull(store.identity("", SHARED_PLAYLIST))
                        val plays = device.db.listeningHistoryDao().getHistorySince(0)
                        assertEquals(
                            listOf(300L, 700L, 1000L, 2000L),
                            plays.filter { it.songId == 1L }.map { it.playedAt }.sorted(),
                        )
                    }
                    assertNotNull(tablet.db.playlistStateDao().identity("", PRIVATE_PLAYLIST))
                    assertNull(phone.db.playlistStateDao().identity(account, PRIVATE_PLAYLIST))
                    assertEquals(
                        25,
                        tablet.db
                            .songDao()
                            .getSongById(2)
                            .first()
                            ?.playCount,
                    )
                    assertEquals(
                        0,
                        phone.db
                            .songDao()
                            .getSongById(2)
                            .first()
                            ?.playCount,
                    )
                    assertEquals(
                        1,
                        tablet.db.listeningHistoryDao().getHistorySince(0).count {
                            it.songId ==
                                2L
                        },
                    )
                    assertEquals(
                        0,
                        phone.db.listeningHistoryDao().getHistorySince(0).count {
                            it.songId ==
                                2L
                        },
                    )
                    val modern = user.collection("sync").document("2")
                    assertEquals(
                        4,
                        modern
                            .collection("plays")
                            .get(Source.SERVER)
                            .await()
                            .size(),
                    )
                    val playlistDocs =
                        modern
                            .collection(
                                "playlistStates",
                            ).get(Source.SERVER)
                            .await()
                    assertEquals(
                        setOf(SHARED_PLAYLIST, DELETED_PLAYLIST),
                        playlistDocs.documents
                            .map {
                                it.getString("playlistId")
                            }.toSet(),
                    )
                    val songDocs = modern.collection("songStates").get(Source.SERVER).await()
                    assertEquals(
                        setOf(LEGACY_TRACK),
                        songDocs.documents.map { it.getString("fingerprint") }.toSet(),
                    )
                    assertEquals(
                        legacy,
                        playlist.get(Source.SERVER).await().toObject(FirestorePlaylist::class.java),
                    )
                } finally {
                    tablet.db.close()
                }
            } finally {
                phone.db.close()
            }
        }
    }

    private fun emulatorApp(): FirebaseApp {
        val existing = FirebaseApp.getApps(context).firstOrNull { it.name == "legacy-recovery" }
        if (existing != null) return existing
        val options =
            FirebaseOptions
                .Builder()
                .setProjectId("demo-syncplayer")
                .setApplicationId("1:123456789:android:abcd1234")
                .setApiKey("fake-api-key")
                .build()
        val app = FirebaseApp.initializeApp(context, options, "legacy-recovery")
        FirebaseFirestore.getInstance(app).apply {
            useEmulator("10.0.2.2", 8080)
            firestoreSettings = firestoreSettings { setLocalCacheSettings(memoryCacheSettings {}) }
        }
        FirebaseAuth.getInstance(app).useEmulator("10.0.2.2", 9099)
        return app
    }
}
