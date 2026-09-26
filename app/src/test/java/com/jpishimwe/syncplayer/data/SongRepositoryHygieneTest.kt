package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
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
    private val aliasDao = mockk<ArtistAliasDao>(relaxed = true)
    private val overrideDao = mockk<SongOverrideDao>(relaxed = true)
    private val repository =
        SongRepositoryImpl(
            songDao,
            mockk<MediaStoreScanner>(relaxed = true),
            mockk<ListeningHistoryDao>(relaxed = true),
            mockk<LibraryReconciler>(relaxed = true),
            aliasDao,
            overrideDao,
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
}
