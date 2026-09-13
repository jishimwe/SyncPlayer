package com.jpishimwe.syncplayer.data.sync

import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.SetOptions
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.PlaylistEntity
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.util.logD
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
            song: Song,
            override: SongOverrideEntity?,
        ) {
            val data =
                buildMap<String, Any?> {
                    put("playCount", song.playCount)
                    put("rating", song.rating)
                    put("lastPlayed", song.lastPlayed)
                    put("lastModified", song.lastModified)
                    put("hiddenAt", song.hiddenAt)
                    put("overrideTitle", override?.title)
                    put("overrideArtist", override?.artist)
                    put("overrideAlbumArtist", override?.albumArtist)
                    put("overrideAlbum", override?.album)
                }
            val path = "users/$userId/songs/$fingerprint"
            logD("pushSongMetadata: $path data=$data")
            db
                .collection("users")
                .document(userId)
                .collection("songs")
                .document(fingerprint)
                .set(data, SetOptions.merge())
                .await()
            logD("pushSongMetadata: $path written successfully")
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
            return snapshot.documents.associate { doc ->
                doc.id to doc.toObject(FirestoreSongMetadata::class.java)!!
            }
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
            logD("pushAlias: $path written successfully")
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
            return snapshot.documents.associate { doc ->
                doc.id to doc.toObject(FirestoreArtistAlias::class.java)!!
            }
        }

        override suspend fun pushPlaylist(
            userId: String,
            playlist: PlaylistEntity,
            songs: List<Song>,
        ): String {
            val firestoreSongs =
                songs.map { song ->
                    FirestorePlaylistSong(
                        fingerprint =
                            SongFingerprint.compute(
                                song.title,
                                song.artist,
                                song.album,
                                song.duration,
                            ),
                        position = songs.indexOf(song),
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
            return snapshot.documents.associate { doc ->
                doc.id to doc.toObject(FirestorePlaylist::class.java)!!
            }
        }

        override suspend fun pushHistoryEvents(
            userId: String,
            events: List<ListeningHistoryEntity>,
            fingerprintMap: Map<Long, String>,
        ) {
            val batch = db.batch()
            for (event in events) {
                val fingerprint = fingerprintMap[event.songId] ?: continue
                val ref =
                    db
                        .collection("users")
                        .document(userId)
                        .collection("history")
                        .document()
                batch.set(ref, FirestoreHistoryEvent(fingerprint, event.playedAt))
            }
            logD("pushHistoryEvents: committing batch of ${events.size} events")
            batch.commit().await()
            logD("pushHistoryEvents: batch committed successfully")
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
            return snapshot.documents.mapNotNull { it.toObject(FirestoreHistoryEvent::class.java) }
        }
    }
