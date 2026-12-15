package com.jpishimwe.syncplayer.data.local

import androidx.sqlite.db.SupportSQLiteDatabase
import io.mockk.every
import io.mockk.mockk
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins what [MIGRATION_12_13] sends to SQLite. The behaviour itself is checked against real
 * SQLite in the instrumented `Migration12To13Test`, which only compiles in the offline gates;
 * this is the part the offline suite can see: the order of the statements (a loser's members
 * must go while the loser can still be identified, so before the playlists) and the exact index
 * name Room's schema validation expects.
 */
class Migration12To13SqlTest {
    @Test
    fun `migrates from 12 to 13`() {
        assertEquals(12, MIGRATION_12_13.startVersion)
        assertEquals(13, MIGRATION_12_13.endVersion)
    }

    @Test
    fun `deletes the losers' members first, then the losing playlists, then adds the index`() {
        val executed = capture()

        assertEquals(3, executed.size)
        assertTrue(executed[0].startsWith("DELETE FROM playlist_songs"))
        assertTrue(executed[1].startsWith("DELETE FROM playlists"))
        assertTrue(executed[2].startsWith("CREATE UNIQUE INDEX"))
    }

    @Test
    fun `creates the index under the name Room generates for the entity`() {
        assertEquals(
            "CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_remoteId` " +
                "ON `playlists` (`remoteId`)",
            capture()[2],
        )
    }

    @Test
    fun `picks the keeper by newest lastModified then lowest id, and spares null remoteIds`() {
        val executed = capture()

        executed.take(2).forEach {
            assertTrue(it.contains("ORDER BY q.lastModified DESC, q.id ASC LIMIT 1"))
            assertTrue(it.contains("remoteId IS NOT NULL"))
        }
    }

    private fun capture(): List<String> {
        val executed = mutableListOf<String>()
        val db = mockk<SupportSQLiteDatabase>(relaxed = true)
        every { db.execSQL(any()) } answers { executed.add(firstArg()) }

        MIGRATION_12_13.migrate(db)
        return executed
    }
}
