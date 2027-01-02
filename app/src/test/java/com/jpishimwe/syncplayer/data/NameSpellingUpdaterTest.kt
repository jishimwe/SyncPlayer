package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.NameSpellingDao
import com.jpishimwe.syncplayer.model.AlbumSpelling
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.ArtistSpelling
import com.jpishimwe.syncplayer.model.LibraryNames
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** The updater follows the library and writes only when the outcome changed (#168). */
@OptIn(ExperimentalCoroutinesApi::class)
class NameSpellingUpdaterTest {
    private val dao = FakeNameSpellingDao()

    // Shared, not state, flows: Room emits again on every write to `songs`, equal list or not.
    private val aliases = MutableSharedFlow<List<ArtistAliasEntity>>(replay = 1)
    private val aliasDao = mockk<ArtistAliasDao> { every { observeAllRows() } returns aliases }

    @Test
    fun `a new spelling is joined when it arrives`() =
        runTest {
            start()
            dao.names.emit(listOf(names("OrelSan", 2)))
            runCurrent()
            assertEquals(emptyList<ArtistSpelling>(), dao.artists)

            dao.names.emit(listOf(names("OrelSan", 2), names("Orelsan", 1)))
            runCurrent()

            assertEquals(listOf(ArtistSpelling("Orelsan", "OrelSan")), dao.artists)
        }

    @Test
    fun `a play count, or a new song that changes no winner, writes nothing`() =
        runTest {
            start()
            dao.names.emit(listOf(names("OrelSan", 2), names("Orelsan", 1)))
            runCurrent()
            assertEquals(1, dao.writes)

            dao.names.emit(listOf(names("OrelSan", 2), names("Orelsan", 1)))
            runCurrent()
            dao.names.emit(listOf(names("OrelSan", 3), names("Orelsan", 1)))
            runCurrent()

            assertEquals(1, dao.writes)
        }

    @Test
    fun `a restart over an up to date table writes nothing`() =
        runTest {
            dao.artists = listOf(ArtistSpelling("Orelsan", "OrelSan"))
            start()
            dao.names.emit(listOf(names("OrelSan", 2), names("Orelsan", 1)))
            runCurrent()

            assertEquals(0, dao.writes)
        }

    @Test
    fun `a merge by hand is picked up`() =
        runTest {
            start()
            dao.names.emit(listOf(names("OrelSan", 2), names("Orelsan", 1)))
            runCurrent()

            aliases.emit(listOf(ArtistAliasEntity("OrelSan", "Orelsan", lastModified = 1)))
            runCurrent()

            // The alias itself now turns OrelSan into Orelsan, which is already spelled right.
            assertEquals(emptyList<ArtistSpelling>(), dao.artists)
        }

    /** The name only that merge gave may still be on an open page (#154). */
    @Test
    fun `an undone merge keeps its name findable`() =
        runTest {
            start()
            dao.names.emit(listOf(names("A", 1), names("Jay-Z", 1)))
            aliases.emit(listOf(ArtistAliasEntity("A", "JAY-Z", lastModified = 1, deletedAt = 2)))
            runCurrent()

            assertEquals(listOf(ArtistSpelling("JAY-Z", "Jay-Z")), dao.artists)
        }

    @Test
    fun `a failed write is tried again and never reaches the scope`() =
        runTest {
            dao.failures = 1
            start()
            dao.names.emit(listOf(names("OrelSan", 2), names("Orelsan", 1)))
            advanceTimeBy(10_000)
            assertEquals(1, dao.writes)

            dao.failures = Int.MAX_VALUE
            dao.names.emit(listOf(names("OrelSan", 1), names("Orelsan", 2)))
            advanceTimeBy(10_000)
            assertEquals(1, dao.writes)
        }

    private suspend fun TestScope.start() {
        aliases.emit(emptyList())
        NameSpellingUpdater({ dao }, { aliasDao }, backgroundScope).start()
        runCurrent()
    }

    private fun names(
        artist: String,
        songs: Int,
    ) = LibraryNames(artist, artist, "Album", visible = true, songs = songs)
}

private class FakeNameSpellingDao : NameSpellingDao {
    val names = MutableSharedFlow<List<LibraryNames>>(replay = 1)
    var artists = emptyList<ArtistSpelling>()
    var albums = emptyList<AlbumSpelling>()
    var writes = 0
    var failures = 0

    override fun getLibraryNames(): Flow<List<LibraryNames>> = names

    override suspend fun getArtistSpellings() = artists

    override suspend fun getAlbumSpellings() = albums

    override suspend fun clearArtistSpellings() {
        if (failures > 0) {
            failures--
            error("disk full")
        }
        writes++
        artists = emptyList()
    }

    override suspend fun clearAlbumSpellings() {
        albums = emptyList()
    }

    override suspend fun insertArtistSpellings(rows: List<ArtistSpelling>) {
        artists = rows
    }

    override suspend fun insertAlbumSpellings(rows: List<AlbumSpelling>) {
        albums = rows
    }
}
