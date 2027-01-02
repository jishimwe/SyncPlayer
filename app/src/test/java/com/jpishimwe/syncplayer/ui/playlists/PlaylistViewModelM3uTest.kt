package com.jpishimwe.syncplayer.ui.playlists

import android.content.ContentResolver
import android.net.Uri
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakePlaylistRepository
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.data.m3u.M3uEntry
import com.jpishimwe.syncplayer.data.m3u.M3uSongResolver
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream

@OptIn(ExperimentalCoroutinesApi::class)
class PlaylistViewModelM3uTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private lateinit var playlistRepository: FakePlaylistRepository
    private lateinit var songRepository: FakeSongRepository
    private lateinit var contentResolver: ContentResolver
    private lateinit var m3uSongResolver: M3uSongResolver
    private lateinit var uri: Uri
    private lateinit var viewModel: PlaylistViewModel

    @BeforeEach
    fun setup() {
        playlistRepository = FakePlaylistRepository()
        songRepository = FakeSongRepository()
        contentResolver = mockk(relaxed = true)
        m3uSongResolver = mockk(relaxed = true)
        uri = mockk(relaxed = true)
        viewModel =
            PlaylistViewModel(
                playlistRepository,
                songRepository,
                PlaylistM3uTransfer(
                    playlistRepository,
                    contentResolver,
                    m3uSongResolver,
                    UnconfinedTestDispatcher(),
                ),
            )
    }

    @Test
    fun `ImportM3u with unreadable stream posts Failed result and does not create playlist`() =
        runTest {
            every { contentResolver.openInputStream(any()) } returns null

            viewModel.onEvent(PlaylistEvent.ImportM3u(uri))
            advanceUntilIdle()

            assertEquals(0, playlistRepository.importCallCount)
            assertTrue(viewModel.m3uResult.value is M3uResult.Failed)
        }

    @Test
    fun `ImportM3u with empty file posts Failed result`() =
        runTest {
            every { contentResolver.openInputStream(any()) } answers {
                ByteArrayInputStream(ByteArray(0))
            }

            viewModel.onEvent(PlaylistEvent.ImportM3u(uri))
            advanceUntilIdle()

            assertEquals(0, playlistRepository.importCallCount)
            assertTrue(viewModel.m3uResult.value is M3uResult.Failed)
        }

    @Test
    fun `ImportM3u with resolved songs creates playlist and posts Imported result`() =
        runTest {
            val content =
                """
                #EXTM3U
                #EXTINF:120,Song A
                /music/a.mp3
                #EXTINF:180,Song B
                /music/b.mp3
                """.trimIndent()
            every { contentResolver.openInputStream(any()) } answers {
                ByteArrayInputStream(content.toByteArray())
            }
            val resolvedEntries =
                listOf(
                    M3uEntry("/music/a.mp3", "Song A", 120) to 10L,
                    M3uEntry("/music/b.mp3", "Song B", 180) to 20L,
                )
            coEvery { m3uSongResolver.resolve(any(), any()) } returns
                M3uSongResolver.Result(resolved = resolvedEntries, unresolved = emptyList())

            viewModel.onEvent(PlaylistEvent.ImportM3u(uri))
            advanceUntilIdle()

            assertEquals(1, playlistRepository.importCallCount)
            assertEquals(listOf(10L, 20L), playlistRepository.lastImportSongIds)
            val result = viewModel.m3uResult.value
            assertTrue(result is M3uResult.Imported)
            assertEquals(2, (result as M3uResult.Imported).resolvedCount)
            assertEquals(0, result.unresolvedCount)
        }

    @Test
    fun `ImportM3u that matches no songs says so and makes no playlist`() =
        runTest {
            val content = "#EXTM3U\n/music/missing.mp3\n"
            every { contentResolver.openInputStream(any()) } answers {
                ByteArrayInputStream(content.toByteArray())
            }
            coEvery { m3uSongResolver.resolve(any(), any()) } returns
                M3uSongResolver.Result(
                    resolved = emptyList(),
                    unresolved = listOf(M3uEntry("/music/missing.mp3")),
                )

            viewModel.onEvent(PlaylistEvent.ImportM3u(uri))
            advanceUntilIdle()

            assertEquals(0, playlistRepository.importCallCount)
            assertEquals(
                M3uResult.NothingMatched(fileName = "Imported Playlist", songCount = 1),
                viewModel.m3uResult.value,
            )
        }

    @Test
    fun `ImportM3u that matches some songs counts both`() =
        runTest {
            stubFile("#EXTM3U\n/music/a.mp3\n/music/missing.mp3\n")
            coEvery { m3uSongResolver.resolve(any(), any()) } returns
                M3uSongResolver.Result(
                    resolved = listOf(M3uEntry("/music/a.mp3") to 10L),
                    unresolved = listOf(M3uEntry("/music/missing.mp3")),
                )

            viewModel.onEvent(PlaylistEvent.ImportM3u(uri))
            advanceUntilIdle()

            assertEquals(
                M3uResult.Imported("Imported Playlist", resolvedCount = 1, unresolvedCount = 1),
                viewModel.m3uResult.value,
            )
        }

    @Test
    fun `ImportM3u under a name already taken reports the name it was saved as`() =
        runTest {
            playlistRepository.existingNames += "Imported Playlist"
            stubFile("#EXTM3U\n/music/a.mp3\n")
            coEvery { m3uSongResolver.resolve(any(), any()) } returns
                M3uSongResolver.Result(
                    resolved = listOf(M3uEntry("/music/a.mp3") to 10L),
                    unresolved = emptyList(),
                )

            viewModel.onEvent(PlaylistEvent.ImportM3u(uri))
            advanceUntilIdle()

            assertEquals("Imported Playlist", playlistRepository.lastImportName)
            val result = viewModel.m3uResult.value as M3uResult.Imported
            assertEquals("Imported Playlist (2)", result.playlistName)
        }

    private fun stubFile(content: String) {
        every { contentResolver.openInputStream(any()) } answers {
            ByteArrayInputStream(content.toByteArray())
        }
    }

    @Test
    fun `ExportM3u writes file and posts Exported result`() =
        runTest {
            playlistRepository.songIdsForPlaylist = listOf(1L, 2L)
            val outputStream = ByteArrayOutputStream()
            every { contentResolver.openOutputStream(any()) } returns outputStream
            coEvery { m3uSongResolver.getEntriesForSongIds(any(), any()) } returns
                listOf(
                    M3uEntry("/music/a.mp3", "A", 120),
                    M3uEntry("/music/b.mp3", "B", 180),
                )

            viewModel.onEvent(PlaylistEvent.ExportM3u(playlistId = 10L, uri = uri))
            advanceUntilIdle()

            val result = viewModel.m3uResult.value
            assertTrue(result is M3uResult.Exported)
            assertEquals(2, (result as M3uResult.Exported).songCount)
            val written = outputStream.toString(Charsets.UTF_8.name())
            assertTrue(written.contains("#EXTM3U"))
            assertTrue(written.contains("/music/a.mp3"))
            assertTrue(written.contains("/music/b.mp3"))
        }

    @Test
    fun `ExportM3u on empty playlist posts Failed and does not open stream`() =
        runTest {
            playlistRepository.songIdsForPlaylist = emptyList()

            viewModel.onEvent(PlaylistEvent.ExportM3u(playlistId = 1L, uri = uri))
            advanceUntilIdle()

            assertTrue(viewModel.m3uResult.value is M3uResult.Failed)
        }

    @Test
    fun `DismissM3uResult clears the result state`() =
        runTest {
            playlistRepository.songIdsForPlaylist = emptyList()
            viewModel.onEvent(PlaylistEvent.ExportM3u(playlistId = 1L, uri = uri))
            advanceUntilIdle()
            assertTrue(viewModel.m3uResult.value != null)

            viewModel.onEvent(PlaylistEvent.DismissM3uResult)
            advanceUntilIdle()

            assertNull(viewModel.m3uResult.value)
        }
}
