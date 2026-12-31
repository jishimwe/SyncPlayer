package com.jpishimwe.syncplayer.data.sync

import com.google.firebase.Timestamp
import com.google.firebase.firestore.CollectionReference
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FieldPath
import com.google.firebase.firestore.FieldValue
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.Source
import com.jpishimwe.syncplayer.data.local.AliasStateRow
import com.jpishimwe.syncplayer.util.sha1Hex
import kotlinx.coroutines.tasks.await
import javax.inject.Inject

internal data class AliasStateDocument(
    val id: String,
    val stamp: Long?,
    val row: AliasStateRow?,
    val exists: Boolean,
)

class FirestoreAliasStateCloud
    @Inject
    constructor(
        private val firestore: FirebaseFirestore,
    ) {
        internal suspend fun page(
            account: String,
            lower: Long,
            through: Long,
            after: HistoryPageCursor?,
            joining: Boolean,
        ): List<AliasStateDocument> {
            val collection = aliases(account)
            val query =
                if (joining) {
                    val ordered = collection.orderBy(FieldPath.documentId())
                    if (after == null) ordered else ordered.startAfter(after.documentId)
                } else {
                    val ordered =
                        collection
                            .whereGreaterThanOrEqualTo("updatedAt", lower.timestamp())
                            .whereLessThanOrEqualTo("updatedAt", through.timestamp())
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
            documentId: String,
        ): AliasStateDocument =
            aliases(account)
                .document(documentId)
                .get(Source.SERVER)
                .await()
                .decode(account)

        internal suspend fun push(
            candidate: AliasStateRow,
            acknowledged: Long,
        ): AliasStateRow? {
            val doc = aliases(candidate.account).document(candidate.documentId())
            return firestore
                .runTransaction { transaction ->
                    val old = transaction.get(doc).decode(candidate.account)
                    if (old.exists && old.row == null) return@runTransaction null
                    val next = mergeOwnAlias(old.row, candidate, acknowledged)
                    if (old.row != next) {
                        transaction.set(
                            doc,
                            mapOf(
                                "variant" to next.variant,
                                "canonical" to next.canonical,
                                "deviceId" to next.writer,
                                "modifiedAt" to next.modifiedAt,
                                "deleted" to next.deleted,
                                "revision" to next.revision,
                                "editId" to next.editId,
                                "previousEdits" to next.previousEdits,
                                "legacyOrder" to next.legacyOrder,
                                "updatedAt" to FieldValue.serverTimestamp(),
                            ),
                        )
                    }
                    next
                }.await()
        }

        private fun aliases(account: String): CollectionReference =
            firestore
                .collection(
                    "users",
                ).document(account)
                .collection("sync")
                .document("2")
                .collection("aliasStates")
    }

internal fun AliasStateRow.documentId(): String = "${sha1Hex(variant)}_$writer"

private fun DocumentSnapshot.decode(account: String): AliasStateDocument {
    val stamp = (get("updatedAt") as? Timestamp)?.micros()
    val variant = (get("variant") as? String)?.takeIf(String::isNotBlank)
    val canonical = (get("canonical") as? String)?.takeIf(String::isNotBlank)
    val writer =
        (get("deviceId") as? String)?.takeIf {
            it.isNotBlank() &&
                it !in setOf(ALIAS_LOCAL_WRITER, ALIAS_LEGACY_WRITER, ALIAS_DEVICE_BASELINE)
        }
    val time = (get("modifiedAt") as? Long)?.takeIf { it > 0 && it < Long.MAX_VALUE }
    val revision = (get("revision") as? Long)?.takeIf { it > 0 && it < Long.MAX_VALUE }
    val deleted = get("deleted") as? Boolean
    val editId = get("editId") as? String ?: ""
    val previousEdits = get("previousEdits") as? String ?: ""
    val legacyOrder = (get("legacyOrder") as? Long)?.coerceAtLeast(0) ?: 0
    val row =
        if (stamp != null &&
            !metadata.hasPendingWrites() &&
            variant != null &&
            canonical != null &&
            writer != null &&
            time != null &&
            revision != null &&
            deleted != null
        ) {
            AliasStateRow(
                account,
                writer,
                variant,
                canonical,
                time,
                deleted,
                revision,
                editId,
                previousEdits,
                legacyOrder,
            ).takeIf {
                it.documentId() ==
                    id
            }
        } else {
            null
        }
    return AliasStateDocument(id, stamp, row, exists())
}
