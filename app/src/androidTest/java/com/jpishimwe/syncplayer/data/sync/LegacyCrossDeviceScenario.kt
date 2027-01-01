package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.testing.MigrationTestHelper
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.tasks.await
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull

internal const val RECOVERY_TEST_PASSWORD = "emulator-only-password"

/** Run successive stages on separate Android emulators using the same emulator-only account. */
internal suspend fun verifyCrossDeviceStage(
    context: Context,
    migrations: MigrationTestHelper,
    firestore: FirebaseFirestore,
    account: String,
    version: Int,
    stage: String,
) {
    val tablet = stage.startsWith("tablet-")
    val user = firestore.collection("users").document(account)
    val song = user.collection("songs").document(LEGACY_TRACK)
    val history = user.collection("history")
    if (stage == "phone-join") {
        user
            .collection("playlists")
            .document(DELETED_PLAYLIST)
            .set(legacyPlaylist().copy(name = "Deleted offline"))
            .await()
        user
            .collection("playlists")
            .document(SHARED_PLAYLIST)
            .set(legacyPlaylist())
            .await()
        song.set(FirestoreSongMetadata(playCount = 3, lastPlayed = 300)).await()
        history.document("initial").set(FirestoreHistoryEvent(LEGACY_TRACK, 300)).await()
    }
    if (stage == "tablet-join") {
        song.set(FirestoreSongMetadata(playCount = 7, lastPlayed = 700)).await()
        history.document("late").set(FirestoreHistoryEvent(LEGACY_TRACK, 700)).await()
    }
    val device =
        if (stage.endsWith("-join")) {
            openLegacyDevice(context, migrations, firestore, account, version, tablet)
        } else {
            reopenRecoveryDevice(context, firestore, account, tablet)
        }
    try {
        device.sync()
        when (stage) {
            "phone-join" -> assertEquals(3, device.playCount())
            "tablet-join" -> {
                assertEquals(7, device.playCount())
                device.assertRecoveredPlaylist(account, tablet)
                device.play(account, 1000)
                assertEquals(8, device.playCount())
            }
            "phone-final" -> {
                assertEquals(8, device.playCount())
                device.assertRecoveredPlaylist(account, tablet)
                device.play(account, 2000)
                assertEquals(9, device.playCount())
            }
            "tablet-final" -> {
                assertEquals(9, device.playCount())
                device.assertRecoveredPlaylist(account, tablet)
                device.sync()
                assertEquals(9, device.playCount())
                val modern = user.collection("sync").document("2")
                val events =
                    modern
                        .collection("plays")
                        .get(Source.SERVER)
                        .await()
                        .documents
                assertEquals(
                    setOf(300L, 700L, 1000L, 2000L),
                    events.map { it.getLong("playedAt") }.toSet(),
                )
                assertEquals(
                    setOf(LEGACY_TRACK),
                    events.map { it.getString("fingerprint") }.toSet(),
                )
                val playlists =
                    modern
                        .collection(
                            "playlistStates",
                        ).get(Source.SERVER)
                        .await()
                        .documents
                assertEquals(
                    setOf(SHARED_PLAYLIST, DELETED_PLAYLIST),
                    playlists.map { it.getString("playlistId") }.toSet(),
                )
            }
            else -> error("Unknown recovery test stage")
        }
    } finally {
        device.db.close()
    }
}

private suspend fun LegacyRecoveryDevice.play(
    account: String,
    playedAt: Long,
) {
    db.listeningHistoryDao().insertListeningHistory(
        ListeningHistoryEntity(
            songId = 1,
            playedAt = playedAt,
            fingerprint = LEGACY_TRACK,
            recordingAccount = account,
            counted = true,
        ),
    )
    sync()
}

private suspend fun LegacyRecoveryDevice.assertRecoveredPlaylist(
    account: String,
    tablet: Boolean,
) {
    val store = db.playlistStateDao()
    val playlist = checkNotNull(store.identity(account, SHARED_PLAYLIST)?.displayId)
    assertEquals("Edited before upgrade", store.display(playlist)?.name)
    assertEquals(listOf(1L, 2L), store.displaySongIds(playlist))
    assertNull(store.identity("", SHARED_PLAYLIST))
    assertNull(store.identity(account, PRIVATE_PLAYLIST))
    val deleted = checkNotNull(store.identity(account, DELETED_PLAYLIST)?.displayId)
    assertEquals(true, checkNotNull(store.display(deleted)).deletedAt > 0)
    if (tablet) assertNotNull(store.identity("", PRIVATE_PLAYLIST))
    assertEquals(
        if (tablet) 25 else 0,
        db
            .songDao()
            .getSongById(2)
            .first()
            ?.playCount,
    )
}
