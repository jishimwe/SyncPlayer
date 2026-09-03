package com.jpishimwe.syncplayer.ui.playlists

import android.content.ContentResolver
import app.cash.turbine.test
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakePlaylistRepository
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.m3u.M3uSongResolver
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.model.Song
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private lateinit var playlistRepository: FakePlaylistRepository
    private lateinit var songRepository: FakeSongRepository
    private lateinit var viewModel: PlaylistViewModel

    @BeforeEach
    fun setup() {
        playlistRepository = FakePlaylistRepository()
        songRepository = FakeSongRepository()
        viewModel =
            PlaylistViewModel(
                playlistRepository,
                songRepository,
                mockk<ContentResolver>(relaxed = true),
                mockk<M3uSongResolver>(relaxed = true),
                UnconfinedTestDispatcher(),
            )
    }

    @Test
    fun `uiState transitions to Loaded with playlists`() =
        runTest {
            playlistRepository.playlistsFlow.value =
                listOf(
                    testPlaylist(1, "Favorites"),
                    testPlaylist(2, "Workout"),
                )

            viewModel.uiState.test {
                val state = awaitItem()
                assertTrue(state is PlaylistUiState.Loaded)
                assertEquals(2, (state as PlaylistUiState.Loaded).playlists.size)
                assertEquals("Favorites", state.playlists[0].name)
                assertEquals("Workout", state.playlists[1].name)
            }
        }

    @Test
    fun `Loaded state with empty list when no playlists`() =
        runTest {
            viewModel.uiState.test {
                val state = awaitItem()
                assertTrue(state is PlaylistUiState.Loaded)
                assertTrue((state as PlaylistUiState.Loaded).playlists.isEmpty())
            }
        }

    @Test
    fun `CreatePlaylist event calls repository`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.CreatePlaylist("My Playlist"))
            advanceUntilIdle()

            assertEquals(1, playlistRepository.createCallCount)
            assertEquals("My Playlist", playlistRepository.lastCreatedName)
        }

    @Test
    fun `CreatePlaylist with blank name does NOT call repository`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.CreatePlaylist("   "))
            advanceUntilIdle()

            assertEquals(0, playlistRepository.createCallCount)
        }

    @Test
    fun `CreatePlaylistWithSongs event creates playlist and populates it`() =
        runTest {
            val songIds = listOf(1L, 2L, 3L)
            viewModel.onEvent(PlaylistEvent.CreatePlaylistWithSongs("My Playlist", songIds))
            advanceUntilIdle()

            assertEquals(1, playlistRepository.createWithSongsCallCount)
            assertEquals("My Playlist", playlistRepository.lastCreatedWithSongsName)
            assertEquals(songIds, playlistRepository.lastCreatedWithSongsIds)
            assertEquals(0, playlistRepository.createCallCount)
        }

    @Test
    fun `CreatePlaylistWithSongs with blank name does NOT call repository`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.CreatePlaylistWithSongs("   ", listOf(1L, 2L)))
            advanceUntilIdle()

            assertEquals(0, playlistRepository.createWithSongsCallCount)
        }

    @Test
    fun `CreatePlaylistWithSongs trims the name before creating`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.CreatePlaylistWithSongs("  Road Trip  ", listOf(5L)))
            advanceUntilIdle()

            assertEquals("Road Trip", playlistRepository.lastCreatedWithSongsName)
        }

    @Test
    fun `RenamePlaylist event calls repository`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.RenamePlaylist(playlistId = 1L, newName = "New Name"))
            advanceUntilIdle()

            assertEquals(1, playlistRepository.renameCallCount)
            assertEquals(1L, playlistRepository.lastRenamedId)
            assertEquals("New Name", playlistRepository.lastRenamedName)
        }

    @Test
    fun `RenamePlaylist with blank name does NOT call repository`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.RenamePlaylist(playlistId = 1L, newName = "   "))
            advanceUntilIdle()

            assertEquals(0, playlistRepository.renameCallCount)
        }

    @Test
    fun `DeletePlaylist event calls repository`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.DeletePlaylist(playlistId = 42L))
            advanceUntilIdle()

            assertEquals(1, playlistRepository.deleteCallCount)
            assertEquals(42L, playlistRepository.lastDeletedId)
        }

    @Test
    fun `AddSongsToPlaylist event calls addSongToPlaylist for each song id`() =
        runTest {
            val songIds = listOf(1L, 2L, 3L)
            viewModel.onEvent(PlaylistEvent.AddSongsToPlaylist(playlistId = 1L, songIds = songIds))
            advanceUntilIdle()

            assertEquals(songIds.size, playlistRepository.addSongCallCount)
        }

    @Test
    fun `RemoveSongFromPlaylist event calls removeSongFromPlaylist with correct ids`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.RemoveSongFromPlaylist(playlistId = 1L, songId = 42L))
            advanceUntilIdle()

            assertEquals(1, playlistRepository.removeSongCallCount)
            assertEquals(42L, playlistRepository.lastRemovedSongId)
        }

    @Test
    fun `RemoveSongsFromPlaylist event calls removeSongFromPlaylist for each song`() =
        runTest {
            val songIds = listOf(1L, 2L, 3L)
            viewModel.onEvent(
                PlaylistEvent.RemoveSongsFromPlaylist(playlistId = 1L, songIds = songIds),
            )
            advanceUntilIdle()

            assertEquals(songIds.size, playlistRepository.removeSongCallCount)
        }

    @Test
    fun `RemoveSongFromPlaylist publishes a removal signal carrying the removed song title`() =
        runTest {
            playlistRepository.songsForPlaylistFlow.value = listOf(song(1L), song(2L))

            viewModel.onEvent(
                PlaylistEvent.RemoveSongFromPlaylist(playlistId = 7L, songId = 2L),
            )
            advanceUntilIdle()

            assertEquals("Song 2", viewModel.songRemovalSignal.value?.title)
        }

    @Test
    fun `UndoSongRemoval re-adds the removed song at its original position`() =
        runTest {
            playlistRepository.songsForPlaylistFlow.value =
                listOf(song(1L), song(2L), song(3L))

            viewModel.onEvent(
                PlaylistEvent.RemoveSongFromPlaylist(playlistId = 7L, songId = 2L),
            )
            advanceUntilIdle()
            assertEquals(listOf(1L, 3L), playlistSongIds())

            viewModel.onEvent(PlaylistEvent.UndoSongRemoval)
            advanceUntilIdle()

            assertEquals(1, playlistRepository.addAtPositionCallCount)
            assertEquals(1, playlistRepository.lastAddedAtPosition)
            assertEquals(2L, playlistRepository.lastAddedAtSongId)
            assertEquals(listOf(1L, 2L, 3L), playlistSongIds())
        }

    @Test
    fun `UndoSongRemoval with no pending removal is a no-op`() =
        runTest {
            viewModel.onEvent(PlaylistEvent.UndoSongRemoval)
            advanceUntilIdle()

            assertEquals(0, playlistRepository.addAtPositionCallCount)
        }

    @Test
    fun `ReorderSongs event calls reorderSongs with correct playlistId and ordered list`() =
        runTest {
            val orderedIds = listOf(3L, 1L, 2L)
            viewModel.onEvent(
                PlaylistEvent.ReorderSongs(playlistId = 1L, orderedSongIds = orderedIds),
            )
            advanceUntilIdle()

            assertEquals(1, playlistRepository.reorderCallCount)
            assertEquals(orderedIds, playlistRepository.lastReorderedIds)
        }

    // ── Art URIs ──────────────────────────────────────────────────────────

    @Test
    fun `Loaded state includes art URIs for playlists`() =
        runTest {
            val playlists = listOf(testPlaylist(1, "Favorites"), testPlaylist(2, "Workout"))
            playlistRepository.playlistsFlow.value = playlists
            playlistRepository.artUrisMap.value =
                mapOf(
                    1L to listOf("uri1", "uri2"),
                    2L to listOf("uri3"),
                )

            viewModel.uiState.test {
                val state = awaitItem()
                assertTrue(state is PlaylistUiState.Loaded)
                val loaded = state as PlaylistUiState.Loaded
                assertEquals(listOf("uri1", "uri2"), loaded.playlistArtUris[1L])
                assertEquals(listOf("uri3"), loaded.playlistArtUris[2L])
            }
        }

    @Test
    fun `empty playlists produce Loaded with empty art URI map`() =
        runTest {
            playlistRepository.playlistsFlow.value = emptyList()

            viewModel.uiState.test {
                val state = awaitItem()
                assertTrue(state is PlaylistUiState.Loaded)
                val loaded = state as PlaylistUiState.Loaded
                assertTrue(loaded.playlists.isEmpty())
                assertTrue(loaded.playlistArtUris.isEmpty())
            }
        }

    @Test
    fun `art URIs default to empty list when none exist for playlist`() =
        runTest {
            playlistRepository.playlistsFlow.value = listOf(testPlaylist(1, "Empty"))
            // artUrisMap left at default empty map

            viewModel.uiState.test {
                val state = awaitItem()
                assertTrue(state is PlaylistUiState.Loaded)
                val loaded = state as PlaylistUiState.Loaded
                assertEquals(emptyList<String>(), loaded.playlistArtUris[1L])
            }
        }

    private fun testPlaylist(
        id: Long,
        name: String,
    ) = Playlist(
        id = id,
        name = name,
        createdAt = 1000L,
        songCount = 0,
    )

    private fun playlistSongIds(): List<Long> {
        val songs = playlistRepository.songsForPlaylistFlow.value
        return songs.map { it.id }
    }

    private fun song(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1,
            duration = 200_000,
            trackNumber = id.toInt(),
            year = 2024,
            dateAdded = 1000L,
            contentUri = null,
            albumArtUri = null,
        )
}
