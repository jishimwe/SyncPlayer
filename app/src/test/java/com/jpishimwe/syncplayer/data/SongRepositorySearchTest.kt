package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.LibrarySummaryDao
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.sync.FakeTransactionRunner
import io.mockk.mockk
import io.mockk.verify
import org.junit.jupiter.api.Test

/**
 * The three search queries are `LIKE ... ESCAPE '\'`, so the repository must hand them the typed
 * text escaped (#182). `SongDaoTest` and `LibrarySummaryDaoTest` check the SQL itself on a device.
 */
class SongRepositorySearchTest {
    private val songDao = mockk<SongDao>(relaxed = true)
    private val librarySummaryDao = mockk<LibrarySummaryDao>(relaxed = true)
    private val repository =
        SongRepositoryImpl(
            songDao = songDao,
            librarySummaryDao = librarySummaryDao,
            mediaStoreScanner = mockk(relaxed = true),
            listeningHistoryDao = mockk(relaxed = true),
            reconciler = mockk(relaxed = true),
            artistAliasDao = mockk(relaxed = true),
            songOverrideDao = mockk(relaxed = true),
            songRatingDao = mockk(relaxed = true),
            transactions = FakeTransactionRunner(),
            changes = mockk(relaxed = true),
            stateEdits = mockk(relaxed = true),
        )

    @Test
    fun `every search escapes the LIKE wildcards and the escape character`() {
        val typed = """50%_a\b"""
        val escaped = """50\%\_a\\b"""

        repository.searchSongs(typed)
        repository.searchAlbums(typed)
        repository.searchArtists(typed)

        verify { songDao.searchSongs(escaped) }
        verify { librarySummaryDao.searchAlbums(escaped) }
        verify { librarySummaryDao.searchArtists(escaped) }
    }
}
