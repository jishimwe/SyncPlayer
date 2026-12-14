package com.jpishimwe.syncplayer.data.local

import androidx.room.withTransaction
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Runs [block] as one database transaction. An interface so the code that needs atomicity can be
 * unit-tested against in-memory fakes, which have no database to open a transaction on.
 */
interface TransactionRunner {
    suspend fun <T> run(block: suspend () -> T): T
}

@Singleton
class RoomTransactionRunner
    @Inject
    constructor(
        private val db: SyncPlayerDatabase,
    ) : TransactionRunner {
        override suspend fun <T> run(block: suspend () -> T): T = db.withTransaction { block() }
    }
