package com.jpishimwe.syncplayer.ui.mergeartist

import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.MergedArtistRepository
import com.jpishimwe.syncplayer.model.Artist
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

/** The message after a merge, and what its Undo takes back (#154). */
@OptIn(ExperimentalCoroutinesApi::class)
class MergeArtistUndoTest {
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
    private val viewModel by lazy {
        val merged = MergedArtistRepository(repository, mockk(), Dispatchers.Unconfined)
        MergeArtistViewModel(repository, merged, Dispatchers.Unconfined)
    }

    private fun test(block: suspend TestScope.() -> Unit) =
        runTest(UnconfinedTestDispatcher()) {
            backgroundScope.launch { viewModel.uiState.collect {} }
            block()
        }

    private fun send(vararg events: MergeArtistEvent) = events.forEach(viewModel::onEvent)

    private val merges
        get() = repository.aliasesFlow.value.associate { it.variant to it.canonical }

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
    fun `a second merge while the first message shows is the only one undo takes back`() =
        test {
            send(
                MergeArtistEvent.Open(KOREAN),
                MergeArtistEvent.Pick(LATIN),
                MergeArtistEvent.Merge,
            )
            val first = viewModel.mergedSignal.value
            send(MergeArtistEvent.Open("Stromae"), MergeArtistEvent.Pick(LATIN))
            send(MergeArtistEvent.Merge)
            assertEquals("Stromae", viewModel.mergedSignal.value?.variant)
            assertNotEquals(first, viewModel.mergedSignal.value)

            send(MergeArtistEvent.Undo)

            assertEquals(mapOf(KOREAN to LATIN), merges)
        }

    /** Another device merged another spelling of it: undoing one of the two would change nothing. */
    @Test
    fun `undo takes back every spelling of the merged name, and no other name`() =
        test {
            repository.artistsFlow.value = listOf(artist("OrelSan", 2, 1), artist("X", 1, 1))
            send(MergeArtistEvent.Open("OrelSan"), MergeArtistEvent.Pick("X"))
            send(MergeArtistEvent.Merge)
            repository.mergeArtist("Orelsan", "X")
            repository.mergeArtist("Other", "X")

            send(MergeArtistEvent.Undo)

            assertEquals(mapOf("Other" to "X"), merges)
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

    private fun artist(
        name: String,
        songs: Int,
        albums: Int,
    ) = Artist(name, songs, albums, artUri = null)
}
