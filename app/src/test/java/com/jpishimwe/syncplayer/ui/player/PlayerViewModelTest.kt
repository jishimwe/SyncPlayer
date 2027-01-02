package com.jpishimwe.syncplayer.ui.player

import app.cash.turbine.test
import com.jpishimwe.syncplayer.MainDispatcherRule
import com.jpishimwe.syncplayer.data.FakePlayerRepository
import com.jpishimwe.syncplayer.data.FakeSongRepository
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.extension.RegisterExtension

@OptIn(ExperimentalCoroutinesApi::class)
class PlayerViewModelTest {
    companion object {
        @JvmField
        @RegisterExtension
        val mainDispatcherRule = MainDispatcherRule()
    }

    private lateinit var repository: FakePlayerRepository
    private lateinit var songRepository: FakeSongRepository
    private lateinit var viewModel: PlayerViewModel

    @BeforeEach
    fun setup() {
        repository = FakePlayerRepository()
        songRepository = FakeSongRepository()
        viewModel = PlayerViewModel(repository, songRepository)
    }

    // ── The playing playlist ──────────────────────────────────────────────────

    @Test
    fun `PlaySongs and ShuffleSongs mark the playlist they are played as`() =
        runTest {
            viewModel.uiState.test {
                assertNull(awaitItem().currentPlaylistId)

                viewModel.onEvent(PlayerEvent.PlaySongs(listOf(testSong(1)), playlistId = 7L))
                assertEquals(7L, expectMostRecentItem().currentPlaylistId)

                viewModel.onEvent(PlayerEvent.ShuffleSongs(listOf(testSong(1)), playlistId = 8L))
                assertEquals(8L, expectMostRecentItem().currentPlaylistId)
            }
        }

    @Test
    fun `playing songs that are not a playlist clears the mark`() =
        runTest {
            viewModel.uiState.test {
                viewModel.onEvent(PlayerEvent.PlaySongs(listOf(testSong(1)), playlistId = 7L))
                viewModel.onEvent(PlayerEvent.PlaySongs(listOf(testSong(2))))
                assertNull(expectMostRecentItem().currentPlaylistId)

                viewModel.onEvent(PlayerEvent.PlaySongs(listOf(testSong(1)), playlistId = 7L))
                viewModel.onEvent(PlayerEvent.ShuffleSongs(listOf(testSong(2))))
                assertNull(expectMostRecentItem().currentPlaylistId)
            }
        }

    @Test
    fun `pausing and queueing keep the mark, clearing the queue drops it`() =
        runTest {
            viewModel.uiState.test {
                viewModel.onEvent(PlayerEvent.PlaySongs(listOf(testSong(1)), playlistId = 7L))
                viewModel.onEvent(PlayerEvent.PlayPause)
                viewModel.onEvent(PlayerEvent.PlayNext(testSong(2)))
                viewModel.onEvent(PlayerEvent.AddToQueue(testSong(3)))
                assertEquals(7L, expectMostRecentItem().currentPlaylistId)

                viewModel.onEvent(PlayerEvent.ClearQueue)
                assertNull(expectMostRecentItem().currentPlaylistId)
            }
        }

    @Test
    fun `removing the whole queue drops the mark, removing part of it keeps it`() =
        runTest {
            repository.emitState(PlayerUiState(queue = listOf(queueItem(1), queueItem(2))))
            val ids =
                repository.playbackState.value.queue
                    .map { it.id }
            viewModel.uiState.test {
                viewModel.onEvent(PlayerEvent.PlaySongs(listOf(testSong(1)), playlistId = 7L))
                viewModel.onEvent(PlayerEvent.RemoveQueueItems(setOf(ids[0])))
                assertEquals(7L, expectMostRecentItem().currentPlaylistId)

                viewModel.onEvent(PlayerEvent.RemoveQueueItems(setOf(ids[1])))
                assertNull(expectMostRecentItem().currentPlaylistId)
            }
        }

    @Test
    fun `a playlist that played to its end is no longer the current one`() =
        runTest {
            viewModel.uiState.test {
                viewModel.onEvent(PlayerEvent.PlaySongs(listOf(testSong(1)), playlistId = 7L))
                repository.emitState(PlayerUiState(playbackState = PlaybackState.PAUSED))
                assertEquals(7L, expectMostRecentItem().currentPlaylistId)

                repository.emitState(PlayerUiState(playbackState = PlaybackState.ENDED))
                assertNull(expectMostRecentItem().currentPlaylistId)

                // Replaying from the mini player is still that playlist's queue.
                repository.emitState(PlayerUiState(playbackState = PlaybackState.PLAYING))
                assertEquals(7L, expectMostRecentItem().currentPlaylistId)
            }
        }

    // ── PlayPause ─────────────────────────────────────────────────────────────

    @Test
    fun `PlayPause calls play when paused`() =
        runTest {
            repository.emitState(PlayerUiState(playbackState = PlaybackState.PAUSED))

            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(PlayerEvent.PlayPause)

                assertEquals(1, repository.playCallCount)
                assertEquals(0, repository.pauseCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `PlayPause calls pause when playing`() =
        runTest {
            repository.emitState(PlayerUiState(playbackState = PlaybackState.PLAYING))

            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(PlayerEvent.PlayPause)

                assertEquals(1, repository.pauseCallCount)
                assertEquals(0, repository.playCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    // ── Skip / Seek ───────────────────────────────────────────────────────────

    @Test
    fun `SkipToNext calls skipToNext on repository`() {
        viewModel.onEvent(PlayerEvent.SkipToNext)
        assertEquals(1, repository.skipNextCallCount)
    }

    @Test
    fun `SkipToPrevious calls skipToPrevious on repository`() {
        viewModel.onEvent(PlayerEvent.SkipToPrevious)
        assertEquals(1, repository.skipPreviousCallCount)
    }

    @Test
    fun `SkipToPrevious restarts the current track when past the 3s threshold`() {
        repository.emitState(PlayerUiState(currentPosition = 5_000L))

        viewModel.onEvent(PlayerEvent.SkipToPrevious)

        assertEquals(0L, repository.lastSeekPosition)
        assertEquals(0, repository.skipPreviousCallCount)
    }

    @Test
    fun `SkipToPrevious steps to the previous track when within the 3s threshold`() {
        repository.emitState(PlayerUiState(currentPosition = 1_500L))

        viewModel.onEvent(PlayerEvent.SkipToPrevious)

        assertEquals(1, repository.skipPreviousCallCount)
        assertEquals(null, repository.lastSeekPosition)
    }

    @Test
    fun `SeekTo updates seek position on repository`() {
        viewModel.onEvent(PlayerEvent.SeekTo(30000L))
        assertEquals(30000L, repository.lastSeekPosition)
    }

    @Test
    fun `SeekToQueueItem calls seekToQueueItem on repository`() {
        viewModel.onEvent(PlayerEvent.SeekToQueueItem(3))
        assertEquals(3, repository.lastSeekToQueueItemIndex)
    }

    // ── Shuffle / Repeat ──────────────────────────────────────────────────────

    @Test
    fun `ToggleShuffle calls toggleShuffle on repository`() {
        viewModel.onEvent(PlayerEvent.ToggleShuffle)
        assertEquals(1, repository.shuffleToggleCount)
    }

    @Test
    fun `ToggleRepeat calls toggleRepeat on repository`() {
        viewModel.onEvent(PlayerEvent.ToggleRepeat)
        assertEquals(1, repository.repeatToggleCount)
    }

    @Test
    fun `ShuffleSongs hands the player the full list, a random start, and enables shuffle mode`() =
        runTest {
            val songs = listOf(testSong(1L), testSong(2L), testSong(3L))

            viewModel.onEvent(PlayerEvent.ShuffleSongs(songs))
            advanceUntilIdle()

            // Whole list handed to the player, starting on some track in range, and shuffle turned
            // on — the player owns the shuffled ordering and the toggle reflects it.
            assertEquals(songs, repository.lastPlayedSongs)
            assertTrue(repository.lastPlayedStartIndex in songs.indices)
            assertEquals(true, repository.lastSetShuffle)
        }

    @Test
    fun `ShuffleSongs with an empty list is a no-op`() =
        runTest {
            viewModel.onEvent(PlayerEvent.ShuffleSongs(emptyList()))
            advanceUntilIdle()

            assertEquals(null, repository.lastPlayedSongs)
            assertEquals(null, repository.lastSetShuffle)
        }

    // ── Queue management ──────────────────────────────────────────────────────

    @Test
    fun `PlaySongs calls playSongs on repository`() =
        runTest {
            val songs = listOf(testSong(1L))
            viewModel.onEvent(PlayerEvent.PlaySongs(songs))
            advanceUntilIdle()
            assertEquals(songs, repository.lastPlayedSongs)
            assertEquals(0, repository.lastPlayedStartIndex)
        }

    @Test
    fun `PlaySongs passes startIndex to repository`() =
        runTest {
            val songs = listOf(testSong(1L), testSong(2L))
            viewModel.onEvent(PlayerEvent.PlaySongs(songs, startIndex = 1))
            advanceUntilIdle()
            assertEquals(songs, repository.lastPlayedSongs)
            assertEquals(1, repository.lastPlayedStartIndex)
        }

    /** A Songs filter can leave an artist tile without songs, and its menu still offers Play all. */
    @Test
    fun `playing an empty list does nothing`() =
        runTest {
            viewModel.onEvent(PlayerEvent.PlaySongs(emptyList()))
            viewModel.onEvent(PlayerEvent.PlaySongs(emptyList(), playlistId = 7L))
            advanceUntilIdle()
            assertNull(repository.lastPlayedSongs)
        }

    @Test
    fun `AddToQueue event calls playerRepository addToQueue with correct song`() =
        runTest {
            val song = testSong(10L)
            viewModel.onEvent(PlayerEvent.AddToQueue(song))
            advanceUntilIdle()
            assertEquals(song, repository.lastQueuedSong)
        }

    @Test
    fun `AddSongsToQueue event calls playerRepository addSongsToQueue once with all songs`() =
        runTest {
            val songs = listOf(testSong(1L), testSong(2L), testSong(3L))
            viewModel.onEvent(PlayerEvent.AddSongsToQueue(songs))
            advanceUntilIdle()
            assertEquals(1, repository.addSongsToQueueCallCount)
            assertEquals(songs, repository.lastQueuedSongs)
        }

    @Test
    fun `PlayNext event calls playerRepository playNext with correct song`() =
        runTest {
            val song = testSong(11L)
            viewModel.onEvent(PlayerEvent.PlayNext(song))
            advanceUntilIdle()
            assertEquals(song, repository.lastPlayNextSong)
        }

    @Test
    fun `RemoveFromQueue event calls playerRepository removeFromQueue with correct id`() =
        runTest {
            viewModel.onEvent(PlayerEvent.RemoveFromQueue("queue-id-42"))
            advanceUntilIdle()
            assertEquals("queue-id-42", repository.lastRemovedId)
        }

    @Test
    fun `RemoveFromQueue publishes a removal signal carrying the removed song title`() =
        runTest {
            val q0 = queueItem(0L)
            repository.emitState(
                PlayerUiState(queue = listOf(q0), currentQueueIndex = 0),
            )

            viewModel.onEvent(PlayerEvent.RemoveFromQueue(q0.id))

            assertEquals("Song 0", viewModel.queueRemovalSignal.value?.title)
        }

    @Test
    fun `RemoveQueueItems removes the selection in one call and drops any pending Undo`() =
        runTest {
            val q0 = queueItem(0L)
            val q1 = queueItem(1L)
            val q2 = queueItem(2L)
            repository.emitState(
                PlayerUiState(queue = listOf(q0, q1, q2), currentQueueIndex = 0),
            )
            viewModel.onEvent(PlayerEvent.RemoveFromQueue(q0.id))
            advanceUntilIdle()

            viewModel.onEvent(PlayerEvent.RemoveQueueItems(setOf(q1.id, q2.id)))
            viewModel.onEvent(PlayerEvent.UndoQueueRemoval)
            advanceUntilIdle()

            assertEquals(listOf(setOf(q1.id, q2.id)), repository.removedBatches)
            assertEquals(null, viewModel.queueRemovalSignal.value)
            assertEquals(0, repository.insertIntoQueueCallCount)
        }

    @Test
    fun `UndoQueueRemoval re-inserts the removed slot at its original index`() =
        runTest {
            val q0 = queueItem(0L)
            val q1 = queueItem(1L)
            val q2 = queueItem(2L)
            repository.emitState(
                PlayerUiState(queue = listOf(q0, q1, q2), currentQueueIndex = 0),
            )

            viewModel.onEvent(PlayerEvent.RemoveFromQueue(q1.id))
            advanceUntilIdle()
            assertEquals(listOf(0L, 2L), queueSongIds())

            viewModel.onEvent(PlayerEvent.UndoQueueRemoval)
            advanceUntilIdle()

            assertEquals(1, repository.insertIntoQueueCallCount)
            assertEquals(1L, repository.lastInsertedSong?.id)
            assertEquals(1, repository.lastInsertedIndex)
            assertEquals(listOf(0L, 1L, 2L), queueSongIds())
        }

    @Test
    fun `UndoQueueRemoval with no pending removal is a no-op`() =
        runTest {
            viewModel.onEvent(PlayerEvent.UndoQueueRemoval)
            advanceUntilIdle()

            assertEquals(0, repository.insertIntoQueueCallCount)
        }

    @Test
    fun `UndoQueueRemoval only restores the most recent removal once`() =
        runTest {
            val q0 = queueItem(0L)
            val q1 = queueItem(1L)
            repository.emitState(
                PlayerUiState(queue = listOf(q0, q1), currentQueueIndex = 0),
            )

            viewModel.onEvent(PlayerEvent.RemoveFromQueue(q1.id))
            advanceUntilIdle()
            viewModel.onEvent(PlayerEvent.UndoQueueRemoval)
            advanceUntilIdle()
            viewModel.onEvent(PlayerEvent.UndoQueueRemoval)
            advanceUntilIdle()

            assertEquals(1, repository.insertIntoQueueCallCount)
        }

    @Test
    fun `ReorderQueue event calls playerRepository reorderQueue with correct id and position`() =
        runTest {
            viewModel.onEvent(PlayerEvent.ReorderQueue("queue-id-7", newPosition = 3))
            advanceUntilIdle()
            assertEquals("queue-id-7", repository.lastReorderedId)
            assertEquals(3, repository.lastReorderPosition)
        }

    @Test
    fun `ClearQueue event calls playerRepository clearQueue`() =
        runTest {
            viewModel.onEvent(PlayerEvent.ClearQueue)
            advanceUntilIdle()
            assertEquals(1, repository.clearQueueCallCount)
        }

    // ── Rating ────────────────────────────────────────────────────────────────

    @Test
    fun `SetRating calls songRepository setRating with current song id and rating`() =
        runTest {
            val song = testSong(42L)
            repository.emitState(PlayerUiState(currentSong = song))

            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(PlayerEvent.SetRating(Rating.EXCELLENT))
                advanceUntilIdle()

                assertEquals(42L, songRepository.lastSetRatingSongId)
                assertEquals(Rating.EXCELLENT, songRepository.lastSetRating)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `SetRating does nothing when no song is playing`() =
        runTest {
            viewModel.uiState.test {
                awaitItem()
                viewModel.onEvent(PlayerEvent.SetRating(Rating.EXCELLENT))
                advanceUntilIdle()

                assertEquals(0, songRepository.setRatingCallCount)
                cancelAndIgnoreRemainingEvents()
            }
        }

    // ── currentSongRating ─────────────────────────────────────────────────────

    @Test
    fun `currentSongRating is NONE when no song is playing`() =
        runTest {
            viewModel.currentSongRating.test {
                assertEquals(Rating.NONE, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `currentSongRating reflects rating of current song`() =
        runTest {
            val song = testSong(42L)
            songRepository.setRatingForSong(42L, Rating.EXCELLENT)
            repository.emitState(PlayerUiState(currentSong = song))

            viewModel.currentSongRating.test {
                assertEquals(Rating.EXCELLENT, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `currentSongRating updates when current song changes`() =
        runTest {
            val song1 = testSong(1L)
            val song2 = testSong(2L)
            songRepository.setRatingForSong(1L, Rating.GOOD)
            songRepository.setRatingForSong(2L, Rating.EXCELLENT)

            viewModel.currentSongRating.test {
                awaitItem() // initial NONE (no song)
                repository.emitState(PlayerUiState(currentSong = song1))
                assertEquals(Rating.GOOD, awaitItem())
                repository.emitState(PlayerUiState(currentSong = song2))
                assertEquals(Rating.EXCELLENT, awaitItem())
                cancelAndIgnoreRemainingEvents()
            }
        }

    // ── uiState passthrough ───────────────────────────────────────────────────

    @Test
    fun `uiState reflects repository state`() =
        runTest {
            val song = testSong(1L)
            repository.emitState(PlayerUiState(currentSong = song))

            viewModel.uiState.test {
                assertEquals(song, awaitItem().currentSong)
                cancelAndIgnoreRemainingEvents()
            }
        }

    // ── playback error ────────────────────────────────────────────────────────

    @Test
    fun `uiState carries the playbackError reported by the repository`() =
        runTest {
            repository.emitState(
                PlayerUiState(
                    playbackState = PlaybackState.ERROR,
                    playbackError = PlaybackError.FILE_NOT_FOUND,
                ),
            )

            viewModel.uiState.test {
                assertEquals(PlaybackError.FILE_NOT_FOUND, awaitItem().playbackError)
                cancelAndIgnoreRemainingEvents()
            }
        }

    @Test
    fun `uiState clears the playbackError once the repository clears it`() =
        runTest {
            viewModel.uiState.test {
                awaitItem()

                repository.emitState(PlayerUiState(playbackError = PlaybackError.NETWORK))
                assertEquals(PlaybackError.NETWORK, awaitItem().playbackError)

                repository.emitState(
                    PlayerUiState(currentSong = testSong(1L), playbackError = null),
                )
                assertEquals(null, awaitItem().playbackError)

                cancelAndIgnoreRemainingEvents()
            }
        }

    // ── helpers ───────────────────────────────────────────────────────────────

    private fun queueItem(id: Long) =
        QueueItem(song = testSong(id), index = id.toInt(), id = "slot-$id")

    private fun queueSongIds(): List<Long> {
        val queue = repository.playbackState.value.queue
        return queue.map { it.song.id }
    }

    private fun testSong(id: Long) =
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
