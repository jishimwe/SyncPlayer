package com.jpishimwe.syncplayer.data.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.jpishimwe.syncplayer.data.local.SongStateRow
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

internal data class SongStateDocument(
    val id: String,
    val updatedAt: Long?,
    val state: SongStateRow?,
)

class FirestoreSongStateCloud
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
        ): List<SongStateDocument> {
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
                    SongStateDocument(
                        it.id,
                        (it.get("updatedAt") as? Timestamp)?.micros(),
                        it.decode(account),
                    )
                }
        }

        internal suspend fun save(
            candidate: SongStateRow,
            acknowledged: Long,
        ): SongStateRow? {
            val ref =
                states(
                    candidate.account,
                ).document("${candidate.fingerprint}_${candidate.deviceId}")
            return firestore
                .runTransaction { transaction ->
                    val previous = transaction.get(ref)
                    val readable = previous.decode(candidate.account)
                    if (previous.exists() && readable == null) return@runTransaction null
                    val merged =
                        if (readable ==
                            null
                        ) {
                            candidate
                        } else {
                            mergeOwnSongState(readable, candidate, acknowledged)
                        }
                    if (merged != readable) transaction.set(ref, merged.fields())
                    merged
                }.await()
        }

        private fun states(account: String): CollectionReference =
            firestore
                .collection(
                    "users",
                ).document(account)
                .collection("sync")
                .document("2")
                .collection("songStates")
    }

private fun DocumentSnapshot.decode(account: String): SongStateRow? {
    if (!exists() || metadata.hasPendingWrites() || get("updatedAt") !is Timestamp) return null
    val fingerprint =
        (get("fingerprint") as? String)?.takeIf { it.matches(SONG_FINGERPRINT) } ?: return null
    val device = (get("deviceId") as? String)?.takeIf { it.isNotBlank() } ?: return null
    if (id != "${fingerprint}_$device") return null
    val revision = (get("revision") as? Long)?.takeIf { it > 0 } ?: return null
    val rating = (get("rating") as? Long)?.takeIf { it in 0..5 } ?: return null
    val ratingTime = (get("ratingTime") as? Long)?.takeIf { it >= 0 } ?: return null
    val hiddenTime = (get("hiddenTime") as? Long)?.takeIf { it >= 0 } ?: return null
    val tagsTime = (get("tagsTime") as? Long)?.takeIf { it >= 0 } ?: return null
    val hidden = get("hidden") as? Boolean ?: return null
    return SongStateRow(
        account = account,
        deviceId = device,
        fingerprint = fingerprint,
        revision = revision,
        startingCount =
            (get("startingCount") as? Long)?.coerceIn(0, Int.MAX_VALUE.toLong())?.toInt() ?: 0,
        startingLastPlayed = (get("startingLastPlayed") as? Long)?.coerceAtLeast(0) ?: 0,
        rating = rating.toInt(),
        ratingTime = ratingTime,
        hidden = hidden,
        hiddenTime = hiddenTime,
        title = get("title") as? String,
        artist = get("artist") as? String,
        albumArtist = get("albumArtist") as? String,
        album = get("album") as? String,
        tagsTime = tagsTime,
        previousTags = get("previousTags") as? String ?: "",
    )
}

private fun SongStateRow.fields(): Map<String, Any?> =
    mapOf(
        "fingerprint" to fingerprint,
        "deviceId" to deviceId,
        "revision" to revision,
        "startingCount" to startingCount,
        "startingLastPlayed" to startingLastPlayed,
        "rating" to rating,
        "ratingTime" to ratingTime,
        "hidden" to hidden,
        "hiddenTime" to hiddenTime,
        "title" to title,
        "artist" to artist,
        "albumArtist" to albumArtist,
        "album" to album,
        "tagsTime" to tagsTime,
        "previousTags" to previousTags,
        "updatedAt" to FieldValue.serverTimestamp(),
    )

internal val SONG_FINGERPRINT = Regex("[0-9a-f]{16}")
