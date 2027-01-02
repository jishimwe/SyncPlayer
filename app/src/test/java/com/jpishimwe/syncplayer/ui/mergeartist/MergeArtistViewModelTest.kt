package com.jpishimwe.syncplayer.ui.mergeartist

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class MergeArtistViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()

        private const val KOREAN = "(여자)아이들"
        private const val LATIN = "(G)I-DLE"
    }

    private val repository =
        FakeSongRepository().apply {
            artistsFlow.value =
                listOf(artist("Stromae", 34, 3), artist(KOREAN, 6, 1), artist(LATIN, 26, 10))
        }

    // Lazy: uiState starts on Dispatchers.Main, which the rule sets after this class is built.
    private val viewModel by lazy { MergeArtistViewModel(repository, Dispatchers.Unconfined) }

    private fun test(block: suspend TestScope.() -> Unit) =
        runTest(UnconfinedTestDispatcher()) {
            backgroundScope.launch { viewModel.uiState.collect {} }
            block()
        }

    private fun send(vararg events: MergeArtistEvent) = events.forEach(viewModel::onEvent)

    private val picking get() = viewModel.uiState.value as MergeArtistUiState.Picking
    private val choosing get() = viewModel.uiState.value as MergeArtistUiState.Choosing
    private val merges
        get() = repository.aliasesFlow.value.associate { it.variant to it.canonical }

    @Test
    fun `opening lists every other artist by name`() =
        test {
            send(MergeArtistEvent.Open(KOREAN))

            assertEquals(KOREAN, picking.opened)
            assertEquals(listOf(LATIN, "Stromae"), picking.artists.map { it.name })
        }

    @Test
    fun `another spelling of the same name is not offered`() =
        test {
            repository.artistsFlow.value = listOf(artist("Jay-Z", 1, 1), artist("B", 1, 1))
            send(MergeArtistEvent.Open("JAY-Z"))

            assertEquals(listOf("B"), picking.artists.map { it.name })
        }

    @Test
    fun `searching ignores capitals and outer spaces, and opening again starts afresh`() =
        test {
            send(MergeArtistEvent.Open(KOREAN), MergeArtistEvent.Search(" stro "))
            assertEquals(" stro ", viewModel.query.value)
            assertEquals(listOf("Stromae"), picking.artists.map { it.name })

            send(MergeArtistEvent.Search("nobody"))
            assertTrue(picking.artists.isEmpty())
            assertTrue(picking.isSearching)

            send(MergeArtistEvent.Cancel, MergeArtistEvent.Open(KOREAN))
            assertEquals("", viewModel.query.value)
            assertFalse(picking.isSearching)
            assertEquals(2, picking.artists.size)
        }

    @Test
    fun `picking shows both names, the picked one first and kept, and writes nothing`() =
        test {
            send(MergeArtistEvent.Open(KOREAN), MergeArtistEvent.Pick(LATIN))

            assertEquals(listOf(LATIN, KOREAN), choosing.names.map { it.name })
            assertEquals(LATIN, choosing.kept)
            assertEquals(32, choosing.songCount)
            assertTrue(merges.isEmpty())
        }

    @Test
    fun `an album both names have counts once together`() =
        test {
            repository.albumsFlow.value =
                listOf(album("I am", KOREAN), album("I AM", LATIN), album("I love", LATIN))
            send(MergeArtistEvent.Open(KOREAN), MergeArtistEvent.Pick(LATIN))

            assertEquals(2, choosing.albumCount)
        }

    @Test
    fun `keeping the picked name merges the opened one into it`() =
        test {
            send(
                MergeArtistEvent.Open(KOREAN),
                MergeArtistEvent.Pick(LATIN),
                MergeArtistEvent.Merge,
            )

            assertEquals(mapOf(KOREAN to LATIN), merges)
            assertEquals(MergeArtistUiState.Closed, viewModel.uiState.value)
            assertEquals(LATIN, viewModel.mergedSignal.value?.kept)
        }

    @Test
    fun `keeping the opened name merges the picked one into it`() =
        test {
            send(
                MergeArtistEvent.Open(KOREAN),
                MergeArtistEvent.Pick(LATIN),
                MergeArtistEvent.Keep(KOREAN),
            )
            assertEquals(KOREAN, choosing.kept)
            send(MergeArtistEvent.Merge)

            assertEquals(mapOf(LATIN to KOREAN), merges)
            assertEquals(KOREAN, viewModel.mergedSignal.value?.kept)
        }

    @Test
    fun `cancelling at either step merges nothing`() =
        test {
            send(MergeArtistEvent.Open(KOREAN), MergeArtistEvent.Cancel, MergeArtistEvent.Merge)
            assertEquals(MergeArtistUiState.Closed, viewModel.uiState.value)

            send(
                MergeArtistEvent.Open(KOREAN),
                MergeArtistEvent.Pick(LATIN),
                MergeArtistEvent.Cancel,
                MergeArtistEvent.Merge,
            )
            assertEquals(MergeArtistUiState.Closed, viewModel.uiState.value)
            assertTrue(merges.isEmpty())
            assertNull(viewModel.mergedSignal.value)
        }

    @Test
    fun `a second tap on merge does nothing`() =
        test {
            send(
                MergeArtistEvent.Open(KOREAN),
                MergeArtistEvent.Pick(LATIN),
                MergeArtistEvent.Merge,
            )
            val first = viewModel.mergedSignal.value
            send(MergeArtistEvent.Merge)

            assertEquals(first, viewModel.mergedSignal.value)
        }

    /** Undo names the merge, not the page: the page has moved to the kept name by then. */
    @Test
    fun `undo takes back the last merge, whichever name was kept`() =
        test {
            for (kept in listOf(LATIN, KOREAN)) {
                send(
                    MergeArtistEvent.Open(KOREAN),
                    MergeArtistEvent.Pick(LATIN),
                    MergeArtistEvent.Keep(kept),
                    MergeArtistEvent.Merge,
                    MergeArtistEvent.Undo,
                )

                assertTrue(merges.isEmpty(), "kept $kept")
                assertNull(viewModel.mergedSignal.value)
            }
        }

    @Test
    fun `undo leaves earlier merges alone, and does nothing once the message is gone`() =
        test {
            repository.mergeArtist("Other", LATIN)
            send(
                MergeArtistEvent.Open(KOREAN),
                MergeArtistEvent.Pick(LATIN),
                MergeArtistEvent.Merge,
                MergeArtistEvent.Undo,
            )
            assertEquals(mapOf("Other" to LATIN), merges)

            send(
                MergeArtistEvent.Open(KOREAN),
                MergeArtistEvent.Pick(LATIN),
                MergeArtistEvent.Merge,
                MergeArtistEvent.MessageGone,
                MergeArtistEvent.Undo,
            )
            assertEquals(mapOf("Other" to LATIN, KOREAN to LATIN), merges)
        }

    @Test
    fun `the same merge made twice is two messages`() =
        test {
            val merge =
                arrayOf(
                    MergeArtistEvent.Open(KOREAN),
                    MergeArtistEvent.Pick(LATIN),
                    MergeArtistEvent.Merge,
                )
            send(*merge)
            val first = viewModel.mergedSignal.value
            send(MergeArtistEvent.Undo, *merge)

            assertNotEquals(first, viewModel.mergedSignal.value)
        }

    /** "X feat. Y" is no album artist. Its songs on X's own album are X's already. */
    @Test
    fun `a name that is only a track artist can be merged, and its songs count once`() =
        test {
            val feat = "Stromae feat. Lorde"
            repository.songsFlow.value = listOf(song(1, feat, "Stromae"), song(2, feat, "Various"))
            send(MergeArtistEvent.Open(feat), MergeArtistEvent.Pick("Stromae"))

            assertEquals(Artist(feat, 2, 0, null), choosing.names[1])
            assertEquals(35, choosing.songCount)

            send(MergeArtistEvent.Merge)
            assertEquals(mapOf(feat to "Stromae"), merges)
        }

    @Test
    fun `a picked artist that leaves the library goes back to the list`() =
        test {
            send(MergeArtistEvent.Open(KOREAN), MergeArtistEvent.Pick(LATIN))
            repository.artistsFlow.value = listOf(artist("Stromae", 1, 1))

            assertEquals(listOf("Stromae"), picking.artists.map { it.name })
        }

    private fun artist(
        name: String,
        songs: Int,
        albums: Int,
    ) = Artist(name, songs, albums, artUri = null)

    private fun album(
        name: String,
        artist: String,
    ) = Album(id = 1, name = name, artist = artist, songCount = 1, albumArtUri = null)

    private fun song(
        id: Long,
        artist: String,
        albumArtist: String,
    ) = Song(
        id = id,
        title = "Song $id",
        artist = artist,
        albumArtist = albumArtist,
        album = "Album",
        albumId = 1L,
        duration = 1L,
        trackNumber = 1,
        year = 2024,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
    )
}
