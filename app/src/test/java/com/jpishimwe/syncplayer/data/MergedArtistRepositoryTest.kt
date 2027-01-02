package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.NameSpellingDao
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.LibraryNames
import com.jpishimwe.syncplayer.model.MergedName
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/** What the Merged artists page lists, and what its Undo takes back (#154). */
class MergedArtistRepositoryTest {
    private val songs = FakeSongRepository()

    private fun repository(vararg names: LibraryNames): MergedArtistRepository {
        val dao =
            mockk<NameSpellingDao> {
                every { getLibraryNames() } returns
                    flowOf(names.toList())
            }
        return MergedArtistRepository(songs, dao, Dispatchers.Unconfined)
    }

    @Test
    fun `names are listed under the artist they went into, with what they hold by themselves`() =
        runTest {
            songs.artistsFlow.value = listOf(Artist("B", 8, 3, "art"))
            songs.mergeArtist("A", "B")
            val list =
                repository(names("A", "One", 4), names("A", "Two", 2), names("B", "Three", 2))
                    .getMergedArtists()
                    .first()

            assertEquals("B", list.single().name)
            assertEquals("art", list.single().artUri)
            assertEquals(listOf(MergedName("A", listOf("A"), 2, 6)), list.single().names)
        }

    @Test
    fun `a name that is only a track artist counts songs and no album`() {
        val names = listOf(names("A feat. B", "One", 3, albumArtist = "A"), names("A", "One", 2))
        val merged = mergedArtists(listOf(alias("A feat. B", "A")), names, emptyList())

        assertEquals(MergedName("A feat. B", listOf("A feat. B"), 0, 3), merged.single().names[0])
    }

    @Test
    fun `merges into two spellings of one artist make one group under the spelling shown`() {
        val aliases = listOf(alias("A", "Jay-Z", at = 1), alias("B", "JAY-Z", at = 2))
        val names = listOf(names("A", "One", 1), names("B", "Two", 1))

        val merged = mergedArtists(aliases, names, emptyList()).single()

        assertEquals("JAY-Z", merged.name)
        assertEquals(listOf("A", "B"), merged.names.map { it.name })
    }

    /** Two devices merged two spellings: undoing one of them alone would change nothing. */
    @Test
    fun `two spellings of one merged name are one entry, and one undo takes both back`() =
        runTest {
            songs.mergeArtist("Orelsan", "X")
            songs.mergeArtist("OrelSan", "X")
            val repository = repository(names("OrelSan", "One", 2), names("Orelsan", "Two", 1))

            val name =
                repository
                    .getMergedArtists()
                    .first()
                    .single()
                    .names
                    .single()
            assertEquals(3, name.songCount)
            repository.undo(name)

            assertEquals(emptyList<ArtistAliasEntity>(), songs.aliasesFlow.value)
        }

    @Test
    fun `a merged name whose files are gone is still listed, so it can be undone`() {
        val merged = mergedArtists(listOf(alias("Gone", "B")), emptyList(), emptyList())

        assertEquals("B", merged.single().name)
        assertEquals(0, merged.single().names[0].songCount)
    }

    @Test
    fun `hidden songs are not counted, and an undone merge is not listed`() {
        val names = listOf(names("A", "One", 3).copy(visible = false), names("A", "Two", 1))
        val aliases = listOf(alias("A", "B"), alias("C", "B").copy(deletedAt = 5))

        assertEquals(
            listOf(MergedName("A", listOf("A"), 1, 1)),
            mergedArtists(aliases, names, emptyList()).single().names,
        )
    }

    private fun alias(
        variant: String,
        canonical: String,
        at: Long = 1,
    ) = ArtistAliasEntity(variant, canonical, lastModified = at)

    private fun names(
        artist: String,
        album: String,
        songs: Int,
        albumArtist: String = artist,
    ) = LibraryNames(artist, albumArtist, album, visible = true, songs = songs)
}
