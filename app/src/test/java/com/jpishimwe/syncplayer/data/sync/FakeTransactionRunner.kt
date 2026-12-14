package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.TransactionRunner

/**
 * A pass-through [TransactionRunner]: the in-memory fakes cannot roll back, so this only records
 * that a block ran, and whether code was inside it ([active]). Rollback itself is proven on a
 * real database in `RoomTransactionRunnerTest`.
 */
class FakeTransactionRunner : TransactionRunner {
    var runCount = 0
    var active = false
        private set

    override suspend fun <T> run(block: suspend () -> T): T {
        runCount++
        active = true
        try {
            return block()
        } finally {
            active = false
        }
    }
}
