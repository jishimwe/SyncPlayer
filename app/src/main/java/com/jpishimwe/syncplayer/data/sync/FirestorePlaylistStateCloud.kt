package com.jpishimwe.syncplayer.data.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.jpishimwe.syncplayer.data.local.PlaylistStateRow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

internal data class PlaylistStateDocument(
    val id: String,
    val updatedAt: Long?,
    val row: PlaylistStateRow?,
    val exists: Boolean,
)

internal sealed interface PlaylistStateWrite {
    data class Accepted(
        val row: PlaylistStateRow,
    ) : PlaylistStateWrite

    data object TooLarge : PlaylistStateWrite

    data object Unreadable : PlaylistStateWrite
}

class FirestorePlaylistStateCloud
    @Inject
    constructor(
        private val firestore: FirebaseFirestore,
    ) {
        internal suspend fun page(
            account: String,
            lower: Long,
            upper: Long,
            after: HistoryPageCursor?,
            joining: Boolean,
        ): List<PlaylistStateDocument> {
            val collection = states(account)
            val query =
                if (joining) {
                    val ordered = collection.orderBy(FieldPath.documentId())
                    if (after == null) ordered else ordered.startAfter(after.documentId)
                } else {
                    val ordered =
                        collection
                            .whereGreaterThanOrEqualTo("updatedAt", lower.timestamp())
                            .whereLessThanOrEqualTo("updatedAt", upper.timestamp())
                            .orderBy("updatedAt")
                            .orderBy(FieldPath.documentId())
                    if (after ==
                        null
                    ) {
                        ordered
                    } else {
                        ordered.startAfter(after.updatedAt.timestamp(), after.documentId)
                    }
                }
            return query
                .limit(
                    HistoryCloud.PAGE_SIZE.toLong(),
                ).get(Source.SERVER)
                .await()
                .documents
                .map {
                    it.decode(account)
                }
        }

        internal suspend fun reread(
            account: String,
            docId: String,
        ): PlaylistStateDocument =
            states(account)
                .document(docId)
                .get(Source.SERVER)
                .await()
                .decode(account)

        internal suspend fun push(candidate: PlaylistStateRow): PlaylistStateWrite {
            val doc =
                states(
                    candidate.account,
                ).document("${candidate.playlistId}_${candidate.writer}")
            val waiting =
                checkNotNull(PlaylistOperationCodec.decode(candidate.operations)).map { operation ->
                    if (operation.writer.isNotEmpty() ||
                        operation.id.startsWith(LEGACY_PLAYLIST_PREFIX)
                    ) {
                        operation
                    } else {
                        when (operation) {
                            is PlaylistOperation.Name -> operation.copy(writer = candidate.writer)
                            is PlaylistOperation.Move -> operation.copy(writer = candidate.writer)
                            else -> operation
                        }
                    }
                }
            return firestore
                .runTransaction { transaction ->
                    val stored = transaction.get(doc).decode(candidate.account)
                    if (stored.exists &&
                        stored.row == null
                    ) {
                        return@runTransaction PlaylistStateWrite.Unreadable
                    }
                    val prior =
                        stored.row
                            ?.let {
                                checkNotNull(
                                    PlaylistOperationCodec.decode(it.operations),
                                )
                            }.orEmpty()
                    val payload =
                        PlaylistOperationCodec.encode(
                            canonicalPlaylistOperations(
                                prior + waiting,
                            ),
                        )
                    val revision = maxOf(candidate.revision, stored.row?.revision ?: 0)
                    if (payload.toByteArray(Charsets.UTF_8).size > MAX_PAYLOAD_BYTES) {
                        return@runTransaction PlaylistStateWrite.TooLarge
                    }
                    if (payload != stored.row?.operations || revision != stored.row?.revision) {
                        transaction.set(
                            doc,
                            mapOf(
                                "playlistId" to candidate.playlistId,
                                "deviceId" to candidate.writer,
                                "entries" to payload,
                                "revision" to revision,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    PlaylistStateWrite.Accepted(
                        candidate.copy(operations = payload, revision = revision),
                    )
                }.await()
        }

        private fun states(account: String): CollectionReference =
            firestore
                .collection(
                    "users",
                ).document(account)
                .collection("sync")
                .document("2")
                .collection("playlistStates")

        private fun DocumentSnapshot.decode(account: String): PlaylistStateDocument {
            val stamp = (get("updatedAt") as? Timestamp)?.micros()
            val playlistId = get("playlistId") as? String
            val writer = get("deviceId") as? String
            val operations = get("entries") as? String
            val revision = (get("revision") as? Long)?.takeIf { it >= 0 }
            val row =
                if (stamp != null &&
                    !metadata.hasPendingWrites() &&
                    !playlistId.isNullOrBlank() &&
                    !writer.isNullOrBlank() &&
                    !operations.isNullOrBlank() &&
                    revision != null &&
                    id == "${playlistId}_$writer" &&
                    PlaylistOperationCodec.decode(operations) != null
                ) {
                    PlaylistStateRow(account, playlistId, writer, operations, revision)
                } else {
                    null
                }
            return PlaylistStateDocument(id, stamp, row, exists())
        }

        private companion object {
            // Leave room for the document name, field names, timestamps and protocol overhead.
            const val MAX_PAYLOAD_BYTES = 1_040_000
        }
    }
