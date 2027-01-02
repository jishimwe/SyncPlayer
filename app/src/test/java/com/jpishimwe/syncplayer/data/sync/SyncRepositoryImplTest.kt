package com.jpishimwe.syncplayer.data.sync

import android.util.Log
import com.google.android.gms.tasks.Tasks
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentReference
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Query
import com.google.firebase.firestore.QueryDocumentSnapshot
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.google.firebase.firestore.Source
import com.google.firebase.firestore.WriteBatch
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.Song
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.slot
import io.mockk.unmockkStatic
import io.mockk.verify
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * The Firestore adapter, against a mocked [FirebaseFirestore] (audit TS-2). It is where the
 * batching (SY-5), the playlist positions (SY-7) and the tolerant reads (SY-8) live.
 */
class SyncRepositoryImplTest {
    private val db = mockk<FirebaseFirestore>()
    private val userDoc = mockk<DocumentReference>()
    private val repository = SyncRepositoryImpl(db)

    private fun collection(name: String): CollectionReference {
        val collection = mockk<CollectionReference>()
        every { db.collection("users").document("u").collection(name) } returns collection
        return collection
    }

    init {
        val users = mockk<CollectionReference>()
        every { db.collection("users") } returns users
        every { users.document("u") } returns userDoc
        every { userDoc.collection(any()) } answers { collection(firstArg()) }
    }

    // ── SY-5: batched song writes ─────────────────────────────────────────────

    @Test
    fun `song metadata is written in batches of at most 500`() =
        runTest {
            val songs = mockk<CollectionReference>()
            every { userDoc.collection("songs") } returns songs
            every { songs.document(any()) } returns mockk()
            val batch = mockk<WriteBatch>()
            every { db.batch() } returns batch
            every {
                batch.set(any<DocumentReference>(), any<Map<String, Any?>>(), any<SetOptions>())
            } returns batch
            every { batch.commit() } returns Tasks.forResult(null)

            val docs = (1..1201).associate { "fp$it" to mapOf<String, Any?>("playCount" to it) }
            repository.pushSongMetadataBatch("u", docs)

            verify(exactly = 3) { batch.commit() }
            verify(exactly = 1201) {
                batch.set(any<DocumentReference>(), any<Map<String, Any?>>(), any<SetOptions>())
            }
        }

    @Test
    fun `an empty song batch commits nothing`() =
        runTest {
            val songs = mockk<CollectionReference>()
            every { userDoc.collection("songs") } returns songs
            val batch = mockk<WriteBatch>()
            every { db.batch() } returns batch

            repository.pushSongMetadataBatch("u", emptyMap())

            verify(exactly = 0) { batch.commit() }
        }

    @Test
    fun `history batches at 500 and uses the same id when retried`() =
        runTest {
            val history = mockk<CollectionReference>()
            every { userDoc.collection("history") } returns history
            every { history.document(any()) } returns mockk()
            val batch = mockk<WriteBatch>()
            every { db.batch() } returns batch
            every { batch.set(any<DocumentReference>(), any<FirestoreHistoryEvent>()) } returns
                batch
            every { batch.commit() } returns Tasks.forResult(null)
            val plays = (1L..501L).map { ListeningHistoryEntity(songId = 2L, playedAt = it) }

            repository.pushHistoryEvents("u", plays, mapOf(2L to "fp"))
            repository.pushHistoryEvents("u", plays.take(1), mapOf(2L to "fp"))

            verify(exactly = 3) { batch.commit() }
            verify(exactly = 2) { history.document("fp-1") }
            verify(exactly = 1) { history.document("fp-501") }
        }

    // ── SY-7: playlist positions ──────────────────────────────────────────────

    @Test
    fun `a track that appears twice in a playlist gets two different positions`() =
        runTest {
            val playlists = mockk<CollectionReference>()
            every { userDoc.collection("playlists") } returns playlists
            val doc = mockk<DocumentReference>()
            every { playlists.document("remote-1") } returns doc
            val written = slot<FirestorePlaylist>()
            every { doc.set(capture(written)) } returns Tasks.forResult(null)

            val playlist =
                PlaylistEntity(
                    id = 1,
                    name = "p",
                    createdAt = 1,
                    remoteId = "remote-1",
                    lastModified = 2,
                )
            val a = song(1, "A")
            val b = song(2, "B")
            repository.pushPlaylist("u", playlist, listOf(a, b, a))

            assertEquals(listOf(0, 1, 2), written.captured.songs.map { it.position })
        }

    // ── SY-8: tolerant reads ──────────────────────────────────────────────────

    @Test
    fun `one unreadable song document is skipped and the rest still load`() =
        runTest {
            val songs = mockk<CollectionReference>()
            every { userDoc.collection("songs") } returns songs
            val good = document("good", FirestoreSongMetadata(playCount = 3))
            val bad = mockk<QueryDocumentSnapshot>(relaxed = true)
            every { bad.id } returns "bad"
            every { bad.reference.path } returns "users/u/songs/bad"
            every { bad.toObject(FirestoreSongMetadata::class.java) } throws
                RuntimeException("Could not deserialize object")
            val snapshot = mockk<QuerySnapshot>()
            every { snapshot.documents } returns listOf(bad, good)
            every { songs.get(Source.SERVER) } returns Tasks.forResult(snapshot)

            val result = repository.pullAllSongMetadata("u")

            assertEquals(setOf("good"), result.keys)
            assertEquals(3, result.getValue("good").playCount)
        }

    @Test
    fun `a pending local write is ignored even in a server query`() =
        runTest {
            val songs = mockk<CollectionReference>()
            every { userDoc.collection("songs") } returns songs
            val pending = mockk<QueryDocumentSnapshot>()
            every { pending.metadata.hasPendingWrites() } returns true
            val committed = document("committed", FirestoreSongMetadata(playCount = 1))
            val snapshot = mockk<QuerySnapshot>()
            every { snapshot.documents } returns listOf(pending, committed)
            every { songs.get(Source.SERVER) } returns Tasks.forResult(snapshot)

            assertEquals(setOf("committed"), repository.pullAllSongMetadata("u").keys)
            verify(exactly = 0) { pending.toObject(FirestoreSongMetadata::class.java) }
        }

    @Test
    fun `a playlist document that deserialises to null is skipped`() =
        runTest {
            val playlists = mockk<CollectionReference>()
            every { userDoc.collection("playlists") } returns playlists
            val empty = mockk<QueryDocumentSnapshot>(relaxed = true)
            every { empty.id } returns "empty"
            every { empty.reference.path } returns "users/u/playlists/empty"
            every { empty.toObject(FirestorePlaylist::class.java) } answers { nullDocument() }
            val snapshot = mockk<QuerySnapshot>()
            every { snapshot.documents } returns listOf(empty)
            every { playlists.get(Source.SERVER) } returns Tasks.forResult(snapshot)

            assertEquals(emptyMap<String, FirestorePlaylist>(), repository.pullAllPlaylists("u"))
        }

    @Test
    fun `one unreadable history document is skipped and the rest still load`() =
        runTest {
            val history = mockk<CollectionReference>()
            every { userDoc.collection("history") } returns history
            val event = FirestoreHistoryEvent()
            val good = mockk<QueryDocumentSnapshot>(relaxed = true)
            every { good.id } returns "good"
            every { good.toObject(FirestoreHistoryEvent::class.java) } returns event
            val bad = mockk<QueryDocumentSnapshot>(relaxed = true)
            every { bad.reference.path } returns "users/u/history/bad"
            every { bad.toObject(FirestoreHistoryEvent::class.java) } throws
                RuntimeException("Could not deserialize object")
            val snapshot = mockk<QuerySnapshot>()
            every { snapshot.documents } returns listOf(bad, good)
            val query = mockk<Query>()
            every { history.whereGreaterThanOrEqualTo("playedAt", 0L) } returns query
            every { query.get(Source.SERVER) } returns Tasks.forResult(snapshot)

            assertEquals(listOf(event), repository.pullHistoryEvents("u", 0L))
        }

    @Test
    fun `many unreadable documents write one release line without a path`() =
        runTest {
            val songs = mockk<CollectionReference>()
            every { userDoc.collection("songs") } returns songs
            val bad =
                listOf("first", "second").map { id ->
                    val doc = mockk<QueryDocumentSnapshot>(relaxed = true)
                    every { doc.id } returns id
                    every { doc.toObject(FirestoreSongMetadata::class.java) } throws
                        RuntimeException("Could not deserialize object")
                    doc
                }
            val snapshot = mockk<QuerySnapshot>()
            every { snapshot.documents } returns bad
            every { songs.get(Source.SERVER) } returns Tasks.forResult(snapshot)
            val warnings = mutableListOf<String>()
            mockkStatic(Log::class)
            try {
                every { Log.w(any(), capture(warnings), any()) } returns 0

                repository.pullAllSongMetadata("u")

                assertEquals(1, warnings.size, warnings.toString())
                assertTrue(
                    warnings.single().endsWith("FirestoreSongMetadata: 2 unreadable, first first"),
                    warnings.single(),
                )
            } finally {
                unmockkStatic(Log::class)
            }
        }

    /** `toObject` returns null for an empty document, but mockk types its stubs non-null. */
    @Suppress("UNCHECKED_CAST")
    private fun <T> nullDocument(): T = null as T

    private fun document(
        id: String,
        value: FirestoreSongMetadata,
    ): QueryDocumentSnapshot {
        val doc = mockk<QueryDocumentSnapshot>(relaxed = true)
        every { doc.id } returns id
        every { doc.toObject(FirestoreSongMetadata::class.java) } returns value
        return doc
    }

    private fun song(
        id: Long,
        title: String,
    ) = Song(
        id = id,
        title = title,
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = 0L,
        duration = 200_000L,
        trackNumber = 1,
        year = 2020,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
        playCount = 0,
        rating = 0,
        lastPlayed = 0L,
        lastModified = 0L,
    )
}
