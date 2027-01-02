package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.HistorySyncDao
import com.jpishimwe.syncplayer.data.local.HistorySyncPlay
import com.jpishimwe.syncplayer.data.local.HistorySyncRetry

/** Stores the plays a pull returned, and queues the documents it could not use. */
internal suspend fun HistorySyncDao.saveDocuments(
    account: String,
    documents: List<HistoryCloudDocument>,
    legacy: Boolean,
    unreadable: UnreadableDocuments,
) {
    val readable =
        documents.mapNotNull { document ->
            val play = document.play?.takeUnless { document.pending } ?: return@mapNotNull null
            HistorySyncPlay(
                account,
                play.fingerprint,
                play.playedAt,
                sent = !legacy,
                counted = play.counted,
            )
        }
    if (legacy) importLegacy(readable) else confirm(readable)
    val waiting = documents.filter { it.exists && (it.play == null || it.pending) }
    waiting.filterNot { it.pending }.forEach { unreadable.add(it.id) }
    remember(waiting.map { HistorySyncRetry(account, it.id, legacy) })
    for (document in documents) {
        if ((!document.pending && document.play != null) || !document.exists) {
            forget(account, document.id, legacy)
        }
    }
}
