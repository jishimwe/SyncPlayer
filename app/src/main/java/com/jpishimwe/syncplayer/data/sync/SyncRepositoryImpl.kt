package com.jpishimwe.syncplayer.data.sync

import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.QuerySnapshot
import com.google.firebase.firestore.SetOptions
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logW
import com.jpishimwe.syncplayer.util.sha1Hex
import kotlinx.coroutines.tasks.await
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class SyncRepositoryImpl
    @Inject
    constructor(
        private val db: FirebaseFirestore,
    ) : SyncRepository {
        override suspend fun pushSongMetadata(
            userId: String,
            fingerprint: String,
            fields: Map<String, Any?>,
        ) {
            val path = "users/$userId/songs/$fingerprint"
            logD("pushSongMetadata: $path data=$fields")
            db
                .collection("users")
                .document(userId)
                .collection("songs")
                .document(fingerprint)
                .set(fields, SetOptions.merge())
                .await()
            logD("pushSongMetadata: $path written successfully")
        }

        override suspend fun pushSongMetadataBatch(
            userId: String,
            docs: Map<String, Map<String, Any?>>,
        ) {
            val songs = db.collection("users").document(userId).collection("songs")
            for (chunk in docs.entries.chunked(BATCH_LIMIT)) {
                val batch = db.batch()
                for ((fingerprint, fields) in chunk) {
                    batch.set(songs.document(fingerprint), fields, SetOptions.merge())
                }
                batch.commit().await()
            }
            logD("pushSongMetadataBatch: ${docs.size} documents written")
        }

        override suspend fun pullAllSongMetadata(
            userId: String,
        ): Map<String, FirestoreSongMetadata> {
            val snapshot =
                db
                    .collection("users")
                    .document(userId)
                    .collection("songs")
                    .get()
                    .await()
            logD("pullAllSongMetadata: fetched ${snapshot.documents.size} documents")
            return snapshot.documentsOf(FirestoreSongMetadata::class.java)
        }

        override suspend fun pushAlias(
            userId: String,
            alias: ArtistAliasEntity,
        ) {
            val docId = sha1Hex(alias.variant)
            val data =
                FirestoreArtistAlias(
                    variant = alias.variant,
                    canonical = alias.canonical,
                    lastModified = alias.lastModified,
                    deletedAt = alias.deletedAt,
                )
            val path = "users/$userId/artistAliases/$docId"
            logD("pushAlias: $path variant=${alias.variant} -> ${alias.canonical}")
            db
                .collection("users")
                .document(userId)
                .collection("artistAliases")
                .document(docId)
                .set(data, SetOptions.merge())
                .await()
        }

        override suspend fun pullAllAliases(userId: String): Map<String, FirestoreArtistAlias> {
            val snapshot =
                db
                    .collection("users")
                    .document(userId)
                    .collection("artistAliases")
                    .get()
                    .await()
            logD("pullAllAliases: fetched ${snapshot.documents.size} documents")
            return snapshot.documentsOf(FirestoreArtistAlias::class.java)
        }

        override suspend fun pushPlaylist(
            userId: String,
            playlist: PlaylistEntity,
            songs: List<Song>,
        ): String {
            val firestoreSongs =
                songs.mapIndexed { index, song ->
                    FirestorePlaylistSong(
                        fingerprint =
                            SongFingerprint.compute(
                                song.title,
                                song.artist,
                                song.album,
                                song.duration,
                            ),
                        position = index,
                    )
                }

            val data =
                FirestorePlaylist(
                    name = playlist.name,
                    createdAt = playlist.createdAt,
                    lastModified = playlist.lastModified,
                    songs = firestoreSongs,
                    deletedAt = playlist.deletedAt,
                )

            val remoteId =
                playlist.remoteId ?: db
                    .collection("users")
                    .document(userId)
                    .collection("playlists")
                    .document()
                    .id

            val path = "users/$userId/playlists/$remoteId"
            logD("pushPlaylist: $path name=${playlist.name}")
            db
                .collection("users")
                .document(userId)
                .collection("playlists")
                .document(remoteId)
                .set(data)
                .await()
            logD("pushPlaylist: $path written successfully")

            return remoteId
        }

        override suspend fun pullAllPlaylists(userId: String): Map<String, FirestorePlaylist> {
            val snapshot =
                db
                    .collection("users")
                    .document(userId)
                    .collection("playlists")
                    .get()
                    .await()

            logD("pullAllPlaylists: fetched ${snapshot.documents.size} documents")
            return snapshot.documentsOf(FirestorePlaylist::class.java)
        }

        override suspend fun pushHistoryEvents(
            userId: String,
            events: List<ListeningHistoryEntity>,
            fingerprintMap: Map<Long, String>,
        ) {
            val history = db.collection("users").document(userId).collection("history")
            val plays =
                events.mapNotNull { event ->
                    fingerprintMap[event.songId]?.let { FirestoreHistoryEvent(it, event.playedAt) }
                }
            for (chunk in plays.chunked(BATCH_LIMIT)) {
                val batch = db.batch()
                for (play in chunk) {
                    // Id from the play itself, so a retried or repeated push overwrites the same
                    // document instead of adding another (SY-2).
                    batch.set(history.document("${play.fingerprint}-${play.playedAt}"), play)
                }
                batch.commit().await()
            }
            logD("pushHistoryEvents: ${plays.size} of ${events.size} events written")
        }

        override suspend fun pullHistoryEvents(
            userId: String,
            since: Long,
        ): List<FirestoreHistoryEvent> {
            val snapshot =
                db
                    .collection("users")
                    .document(userId)
                    .collection("history")
                    .whereGreaterThanOrEqualTo("playedAt", since)
                    .get()
                    .await()
            logD("pullHistoryEvents: fetched ${snapshot.documents.size} events since $since")
            return snapshot.documents.mapNotNull { it.readAs(FirestoreHistoryEvent::class.java) }
        }
    }

/** Firestore rejects a batch of more than 500 writes. */
private const val BATCH_LIMIT = 500

/** Document id to object, without the unreadable ones. */
private fun <T : Any> QuerySnapshot.documentsOf(type: Class<T>): Map<String, T> =
    documents
        .mapNotNull { doc -> doc.readAs(type)?.let { doc.id to it } }
        .toMap()

/**
 * A document that will not deserialise -- one malformed field, or an older shape -- is skipped
 * and logged instead of failing the whole sync for good (SY-8).
 */
private fun <T : Any> DocumentSnapshot.readAs(type: Class<T>): T? =
    try {
        toObject(type)
    } catch (e: RuntimeException) {
        logW("skipping unreadable document ${reference.path}: ${e.message}")
        null
    }
