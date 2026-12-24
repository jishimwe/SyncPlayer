package com.jpishimwe.syncplayer.data.local

import android.database.sqlite.SQLiteConstraintException
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * QUE-01: `QueueEntity.id` is the queue slot's own identity, independent of `songId` -- two rows
 * queuing the same track must coexist as two rows, and removing one by its `id` must leave the
 * other untouched.
 */
@RunWith(AndroidJUnit4::class)
class QueueDaoTest {
    private lateinit var database: SyncPlayerDatabase
    private lateinit var dao: QueueDao

    @Before
    fun setup() {
        database =
            Room
                .inMemoryDatabaseBuilder(
                    ApplicationProvider.getApplicationContext(),
                    SyncPlayerDatabase::class.java,
                ).allowMainThreadQueries()
                .build()
        dao = database.queueDao()
    }

    @After
    fun teardown() {
        database.close()
    }

    @Test
    fun sameSongQueuedTwice_persistsAsTwoDistinctRows() =
        runTest {
            dao.insertList(
                listOf(
                    QueueEntity(id = "slot-a", songId = 42L, position = 0),
                    QueueEntity(id = "slot-b", songId = 42L, position = 1),
                ),
            )

            val queue = dao.getQueue()
            assertEquals(2, queue.size)
            assertTrue(queue.all { it.songId == 42L })
            assertEquals(setOf("slot-a", "slot-b"), queue.map { it.id }.toSet())
        }

    @Test
    fun deleteFromQueue_removesOnlyTheMatchingCopy() =
        runTest {
            dao.insertList(
                listOf(
                    QueueEntity(id = "slot-a", songId = 42L, position = 0),
                    QueueEntity(id = "slot-b", songId = 42L, position = 1),
                ),
            )

            dao.deleteFromQueue("slot-a")

            val queue = dao.getQueue()
            assertEquals(1, queue.size)
            assertEquals("slot-b", queue[0].id)
            assertEquals(42L, queue[0].songId)
        }

    @Test
    fun getQueue_ordersByPosition() =
        runTest {
            dao.insertList(
                listOf(
                    QueueEntity(id = "c", songId = 3L, position = 2),
                    QueueEntity(id = "a", songId = 1L, position = 0),
                    QueueEntity(id = "b", songId = 2L, position = 1),
                ),
            )

            val queue = dao.getQueue()
            assertEquals(listOf("a", "b", "c"), queue.map { it.id })
        }

    @Test
    fun addToQueue_withSameIdReplacesRatherThanDuplicates() =
        runTest {
            dao.addToQueue(QueueEntity(id = "slot-a", songId = 1L, position = 0))
            dao.addToQueue(QueueEntity(id = "slot-a", songId = 1L, position = 5))

            val queue = dao.getQueue()
            assertEquals(1, queue.size)
            assertEquals(5, queue[0].position)
        }

    @Test
    fun clearUpcoming_removesOnlyRowsAfterCurrentPosition() =
        runTest {
            dao.insertList(
                listOf(
                    QueueEntity(id = "a", songId = 1L, position = 0),
                    QueueEntity(id = "b", songId = 2L, position = 1),
                    QueueEntity(id = "c", songId = 3L, position = 2),
                ),
            )

            dao.clearUpcoming(0)

            val queue = dao.getQueue()
            assertEquals(1, queue.size)
            assertEquals("a", queue[0].id)
        }

    @Test
    fun replaceQueue_leavesOnlyTheNewRows() =
        runTest {
            dao.insertList(
                listOf(
                    QueueEntity(id = "a", songId = 1L, position = 0),
                    QueueEntity(id = "b", songId = 2L, position = 1),
                ),
            )
            val newRows =
                listOf(
                    QueueEntity(id = "b", songId = 2L, position = 0),
                    QueueEntity(id = "c", songId = 3L, position = 1),
                )

            dao.replaceQueue(newRows)

            assertEquals(newRows, dao.getQueue())
        }

    /** #228: the trigger rejects the second new row, after the old rows are already deleted. */
    @Test
    fun replaceQueue_keepsTheOldRowsWhenAnInsertFails() {
        val oldRows =
            listOf(
                QueueEntity(id = "a", songId = 1L, position = 0),
                QueueEntity(id = "b", songId = 2L, position = 1),
            )
        runBlocking { dao.insertList(oldRows) }
        database.openHelper.writableDatabase.execSQL(
            """
            CREATE TRIGGER reject_row BEFORE INSERT ON queue WHEN NEW.id = 'rejected'
            BEGIN SELECT RAISE(ABORT, 'rejected row'); END
            """.trimIndent(),
        )

        assertThrows(SQLiteConstraintException::class.java) {
            runBlocking {
                dao.replaceQueue(
                    listOf(
                        QueueEntity(id = "c", songId = 3L, position = 0),
                        QueueEntity(id = "rejected", songId = 4L, position = 1),
                    ),
                )
            }
        }

        assertEquals(oldRows, runBlocking { dao.getQueue() })
    }
}
