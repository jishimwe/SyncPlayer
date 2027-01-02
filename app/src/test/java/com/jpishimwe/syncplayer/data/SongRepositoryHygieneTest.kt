package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.sync.FakeArtistAliasDao
import com.jpishimwe.syncplayer.data.sync.FakeTransactionRunner
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import io.mockk.coVerify
import io.mockk.mockk
import io.mockk.slot
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/** The hygiene write paths' own rules (#93), independent of Room. */
class SongRepositoryHygieneTest {
    private val songDao = mockk<SongDao>(relaxed = true)
    private val aliasDao = FakeArtistAliasDao() // runs the real normalize() default body
    private val overrideDao = mockk<SongOverrideDao>(relaxed = true)
    private val repository =
        SongRepositoryImpl(
            songDao,
            mockk(relaxed = true),
            mockk<MediaStoreScanner>(relaxed = true),
            mockk<ListeningHistoryDao>(relaxed = true),
            mockk<LibraryReconciler>(relaxed = true),
            aliasDao,
            overrideDao,
            mockk(relaxed = true),
            FakeTransactionRunner(),
            mockk(relaxed = true),
            stateEdits = mockk(relaxed = true),
        )

    @Test
    fun `a blank override field is no override for that column`() =
        runTest {
            repository.setSongTagOverride(7L, title = "Fixed", artist = "  ", album = "")

            val written = slot<SongOverrideEntity>()
            coVerify { overrideDao.upsert(capture(written)) }
            assertEquals("Fixed", written.captured.title)
            assertNull(written.captured.artist)
            assertNull(written.captured.album)
        }

    @Test
    fun `an override with every field empty clears the override instead`() =
        runTest {
            repository.setSongTagOverride(7L, title = " ", artist = null)

            coVerify(exactly = 0) { overrideDao.upsert(any()) }
            coVerify { overrideDao.tombstone(7L, any()) }
        }

    @Test
    fun `unhide writes hiddenAt zero with a fresh clock`() =
        runTest {
            repository.unhideSong(3L)

            coVerify { songDao.setHidden(3L, at = 0L, modifiedAt = more(0L)) }
        }

    private fun liveAliases() =
        aliasDao.aliases.filter { it.deletedAt == 0L }.associate {
            it.variant to
                it.canonical
        }

    /** #151: merging B into C while A is merged into B flattens instead of rejecting. */
    @Test
    fun `merging the target of an existing merge flattens the chain`() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity("A", "B", lastModified = 1L))

            repository.mergeArtist("B", "C")

            assertEquals(mapOf("A" to "C", "B" to "C"), liveAliases())
        }

    @Test
    fun `merging into a merged variant follows it to its root`() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity("B", "C", lastModified = 1L))

            repository.mergeArtist("A", "B")

            assertEquals(mapOf("A" to "C", "B" to "C"), liveAliases())
        }

    @Test
    fun `merging back the other way replaces the older merge`() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity("A", "B", lastModified = 1L))

            repository.mergeArtist("B", "A")

            assertEquals(mapOf("B" to "A"), liveAliases())
        }

    /** The path without `AliasStateEdits` means the same: this name, in every spelling. */
    @Test
    fun `unmerging takes back every live spelling of the name and nothing else`() =
        runTest {
            aliasDao.upsert(ArtistAliasEntity("OrelSan", "X", lastModified = 1))
            aliasDao.upsert(ArtistAliasEntity("Orelsan", "X", lastModified = 2))
            aliasDao.upsert(ArtistAliasEntity("ORELSAN", "X", lastModified = 3, deletedAt = 3))
            aliasDao.upsert(ArtistAliasEntity("Other", "X", lastModified = 4))

            repository.unmergeArtist("orelsan")

            val rows = aliasDao.getAllRows()
            assertEquals(listOf("Other"), rows.filter { it.deletedAt == 0L }.map { it.variant })
            assertEquals(3L, rows.single { it.variant == "ORELSAN" }.deletedAt)
        }
}
