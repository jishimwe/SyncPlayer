package com.jpishimwe.syncplayer.data.local

import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** SY-3: the runner a sync pull applies inside really rolls back, on a real in-memory database. */
@RunWith(AndroidJUnit4::class)
class RoomTransactionRunnerTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var runner: TransactionRunner

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
        runner = RoomTransactionRunner(database)
    }

    @After
    fun tearDown() = database.close()

    @Test
    fun a_failure_part_way_rolls_back_every_write() {
        val history = database.listeningHistoryDao()

        val failure =
            assertThrows(IllegalStateException::class.java) {
                runBlocking {
                    runner.run {
                        history.insertListeningHistory(
                            ListeningHistoryEntity(songId = 1, playedAt = 10),
                        )
                        history.insertListeningHistory(
                            ListeningHistoryEntity(songId = 1, playedAt = 20),
                        )
                        error("crash between writes")
                    }
                }
            }

        assertEquals("crash between writes", failure.message)
        assertEquals(0, runBlocking { history.getHistorySince(0L).size })
    }

    @Test
    fun a_completed_block_commits_every_write() {
        val history = database.listeningHistoryDao()

        runBlocking {
            runner.run {
                history.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 10))
                history.insertListeningHistory(ListeningHistoryEntity(songId = 1, playedAt = 20))
            }
        }

        assertEquals(2, runBlocking { history.getHistorySince(0L).size })
    }
}
