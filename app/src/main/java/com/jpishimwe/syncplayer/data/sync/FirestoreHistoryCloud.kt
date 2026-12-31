package com.jpishimwe.syncplayer.data.sync

import android.os.Build
import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.jpishimwe.syncplayer.BuildConfig
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

class FirestoreHistoryCloud
    @Inject
    constructor(
        private val db: FirebaseFirestore,
    ) : HistoryCloud {
        override suspend fun heartbeat(
            account: String,
            deviceId: String,
        ): Long {
            val device = versionTwo(account, "devices").document(deviceId)
            device
                .set(
                    mapOf(
                        "name" to Build.MODEL,
                        "appVersion" to BuildConfig.VERSION_NAME,
                        "lastSync" to FieldValue.serverTimestamp(),
                        "updatedAt" to FieldValue.serverTimestamp(),
                    ),
                ).await()
            val received = device.get(Source.SERVER).await()
            check(!received.metadata.hasPendingWrites())
            return checkNotNull(received.getTimestamp("updatedAt")).micros()
        }

        override suspend fun plays(
            account: String,
            from: Long,
            through: Long,
            after: HistoryPageCursor?,
        ): List<HistoryCloudDocument> {
            val range =
                versionTwo(account, "plays")
                    .whereGreaterThanOrEqualTo("updatedAt", from.timestamp())
                    .whereLessThanOrEqualTo("updatedAt", through.timestamp())
                    .orderBy("updatedAt")
                    .orderBy(FieldPath.documentId())
            val query =
                if (after == null) {
                    range
                } else {
                    range.startAfter(
                        after.updatedAt.timestamp(),
                        after.documentId,
                    )
                }
            return query
                .limit(HistoryCloud.PAGE_SIZE.toLong())
                .get(Source.SERVER)
                .await()
                .documents
                .map { it.decode(legacy = false) }
        }

        override suspend fun legacy(
            account: String,
            after: String?,
        ): List<HistoryCloudDocument> =
            pageById(user(account).collection("history"), after, legacy = true)

        override suspend fun initialPlays(
            account: String,
            after: String?,
        ): List<HistoryCloudDocument> =
            pageById(versionTwo(account, "plays"), after, legacy = false)

        private suspend fun pageById(
            collection: CollectionReference,
            after: String?,
            legacy: Boolean,
        ): List<HistoryCloudDocument> {
            val ordered = collection.orderBy(FieldPath.documentId())
            val query = if (after == null) ordered else ordered.startAfter(after)
            return query
                .limit(HistoryCloud.PAGE_SIZE.toLong())
                .get(Source.SERVER)
                .await()
                .documents
                .map { it.decode(legacy) }
        }

        override suspend fun reread(
            account: String,
            id: String,
            legacy: Boolean,
        ): HistoryCloudDocument {
            val collection =
                if (legacy) {
                    user(
                        account,
                    ).collection("history")
                } else {
                    versionTwo(account, "plays")
                }
            return collection
                .document(id)
                .get(Source.SERVER)
                .await()
                .decode(legacy)
        }

        override suspend fun createPlays(
            account: String,
            plays: List<HistoryPlay>,
        ): Set<HistoryPlay> {
            if (plays.isEmpty()) return emptySet()
            val collection = versionTwo(account, "plays")
            return db
                .runTransaction { transaction ->
                    val documents =
                        plays.distinctBy { it.documentId }.associateWith {
                            transaction.get(collection.document(it.documentId))
                        }
                    val accepted = mutableSetOf<HistoryPlay>()
                    for ((play, document) in documents) {
                        if (!document.exists()) {
                            transaction.set(
                                document.reference,
                                mapOf(
                                    "fingerprint" to play.fingerprint,
                                    "playedAt" to play.playedAt,
                                    "counted" to play.counted,
                                    "updatedAt" to FieldValue.serverTimestamp(),
                                ),
                            )
                            accepted += play
                        } else {
                            val stored = document.decode(legacy = false).play
                            if (stored?.documentId == play.documentId) accepted += stored
                        }
                    }
                    accepted.toSet()
                }.await()
        }

        private fun user(account: String) = db.collection("users").document(account)

        private fun versionTwo(
            account: String,
            name: String,
        ): CollectionReference = user(account).collection("sync").document("2").collection(name)

        private fun DocumentSnapshot.decode(legacy: Boolean): HistoryCloudDocument {
            val unconfirmed = metadata.hasPendingWrites()
            val stamp =
                (
                    get(
                        "updatedAt",
                        DocumentSnapshot.ServerTimestampBehavior.ESTIMATE,
                    ) as? Timestamp
                )?.micros()
            if (unconfirmed || !exists()) {
                return HistoryCloudDocument(id, stamp, exists = exists(), pending = unconfirmed)
            }
            val fingerprint =
                (get("fingerprint") as? String)?.takeIf {
                    it.length == 16 && it.all { digit -> digit in '0'..'9' || digit in 'a'..'f' }
                }
            val playedAt = (get("playedAt") as? Long)?.takeIf { it > 0L }
            val play =
                if (fingerprint == null ||
                    playedAt == null
                ) {
                    null
                } else {
                    HistoryPlay(fingerprint, playedAt, counted = !legacy && get("counted") == true)
                }
            val valid =
                legacy || (stamp != null && play?.documentId == id && get("counted") is Boolean)
            return HistoryCloudDocument(id, stamp, play.takeIf { valid })
        }
    }

private const val MICROS_PER_SECOND = 1_000_000L

internal fun Timestamp.micros(): Long = seconds * MICROS_PER_SECOND + nanoseconds / 1000L

internal fun Long.timestamp(): Timestamp =
    Timestamp(this / MICROS_PER_SECOND, ((this % MICROS_PER_SECOND) * 1000L).toInt())
