package com.jpishimwe.syncplayer.data.sync

import kotlinx.coroutines.flow.MutableStateFlow

internal class HistoryTestAuth : AuthRepository {
    var account = "a"
    override val currentUserId: String get() = account
    override val authState = MutableStateFlow<AuthState>(AuthState.SignedOut)

    override suspend fun signInWithToken(idToken: String) = Unit

    override suspend fun signOut() = Unit
}

internal class HistoryTestCloud : HistoryCloud {
    var now = 2_000_000_000L
    var offline = false
    var interruptAfterFirstPage = false
    var firstPageReads = 0
    var legacyReads = 0
    var rereads = 0
    val modern = mutableMapOf<String, List<HistoryCloudDocument>>()
    val legacyByAccount = mutableMapOf<String, List<HistoryCloudDocument>>()
    val writes = mutableMapOf<String, MutableSet<HistoryPlay>>()

    override suspend fun heartbeat(
        account: String,
        deviceId: String,
    ): Long {
        check(!offline) { "offline" }
        return now
    }

    override suspend fun plays(
        account: String,
        from: Long,
        through: Long,
        after: HistoryPageCursor?,
    ): List<HistoryCloudDocument> =
        modern[account]
            .orEmpty()
            .filter {
                val time = checkNotNull(it.updatedAt)
                time in from..through &&
                    (
                        after == null ||
                            time > after.updatedAt ||
                            (time == after.updatedAt && it.id > after.documentId)
                    )
            }.sortedWith(compareBy<HistoryCloudDocument> { it.updatedAt }.thenBy { it.id })
            .take(HistoryCloud.PAGE_SIZE)

    override suspend fun initialPlays(
        account: String,
        after: String?,
    ): List<HistoryCloudDocument> {
        if (after != null) check(!interruptAfterFirstPage) { "interrupted" } else firstPageReads++
        return modern[account]
            .orEmpty()
            .filter { after == null || it.id > after }
            .sortedBy { it.id }
            .take(HistoryCloud.PAGE_SIZE)
    }

    override suspend fun legacy(
        account: String,
        after: String?,
    ): List<HistoryCloudDocument> {
        legacyReads++
        return legacyByAccount[account]
            .orEmpty()
            .filter {
                after == null || it.id > after
            }.take(HistoryCloud.PAGE_SIZE)
    }

    override suspend fun reread(
        account: String,
        id: String,
        legacy: Boolean,
    ): HistoryCloudDocument {
        rereads++
        val byAccount = if (legacy) legacyByAccount else modern
        return byAccount[account].orEmpty().singleOrNull { it.id == id }
            ?: HistoryCloudDocument(id, exists = false)
    }

    override suspend fun createPlays(
        account: String,
        plays: List<HistoryPlay>,
    ): Set<HistoryPlay> {
        writes.getOrPut(account) { mutableSetOf() }.addAll(plays)
        val rows = modern[account].orEmpty().associateBy { it.id }.toMutableMap()
        for (play in plays) {
            rows.putIfAbsent(
                play.documentId,
                HistoryCloudDocument(play.documentId, now, play),
            )
        }
        modern[account] = rows.values.toList()
        return plays.toSet()
    }
}
