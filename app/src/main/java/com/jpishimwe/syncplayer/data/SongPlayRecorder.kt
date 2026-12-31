package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.SongCountDao
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.data.sync.AuthRepository
import javax.inject.Inject

class SongPlayRecorder
    @Inject
    constructor(
        private val counts: SongCountDao,
        private val transactions: TransactionRunner,
        private val auth: AuthRepository,
    ) {
        fun recordingAccount(): String? = auth.currentUserId

        suspend fun record(
            songId: Long,
            playedAt: Long,
            account: String?,
        ) = transactions.run {
            counts.recordCountedPlay(songId, playedAt, account)
            counts.projectCounts(auth.currentUserId)
        }
    }
