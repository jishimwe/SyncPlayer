package com.jpishimwe.syncplayer.service

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.PlaybackStateKeys
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionWriter
import com.jpishimwe.syncplayer.data.SavedQueueStore
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.data.queueSong
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import java.io.IOException

/**
 * Cold starts without the app's UI, one after the other, with a song missing from the queue. The
 * service saves its place in the shorter queue it was given, so the next start must not read that
 * place in the longer one.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class ColdStartPlaceTest {
    private val dataStore = FakeDataStore()
    private val queueDao =
        mockk<QueueDao>().also { dao ->
            coEvery { dao.getQueue() } returns
                (1..4).map { QueueEntity("q$it", it.toLong(), it - 1) }
        }
    private val songs =
        mockk<SongRepository>().also { repository ->
            every { repository.getSongsByIds(any()) } returns
                flowOf(listOf(1L, 3L, 4L).map(::queueSong))
        }
    private val reader = SavedPlaybackSessionReader(queueDao, songs, dataStore)
    private val writer =
        SavedPlaybackSessionWriter(SavedQueueStore(queueDao, dataStore), dataStore)

    @Test
    fun `the widget resumes the same song on every start`() =
        assertSameSongOnEveryStart {
            var started: Pair<String, Long>? = null
            val player = mockk<Player>(relaxed = true)
            every { player.setMediaItems(any(), any(), any()) } answers {
                started = firstArg<List<MediaItem>>()[secondArg()].mediaId to thirdArg()
                playing = secondArg()
            }
            WidgetPlaybackCommandHandler(
                player,
                reader,
                writer,
            ).handle(WidgetPlaybackCommands.PLAY_PAUSE)
            started
        }

    @Test
    fun `a headset or a car resumes the same song on every start`() =
        assertSameSongOnEveryStart {
            val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))
            val start =
                PlaybackLibrarySessionCallback(
                    mockk(),
                    reader,
                    writer,
                    mockk(relaxed = true),
                    scope,
                ).onPlaybackResumption(mockk(), mockk(), isForPlayback = true)
                    .get()
            playing = start.startIndex
            start.mediaItems[start.startIndex].mediaId to start.startPositionMs
        }

    @Test
    fun `the widget plays also when the queue cannot be saved`() =
        runTest {
            val player = mockk<Player>(relaxed = true)

            WidgetPlaybackCommandHandler(
                player,
                reader,
                fullDisk,
            ).handle(WidgetPlaybackCommands.PLAY_PAUSE)

            verify { player.play() }
            // The service saves again as soon as it plays.
            fullDisk.persist(0, 0L, Player.REPEAT_MODE_OFF, shuffleEnabled = false)
        }

    @Test
    fun `a headset or a car plays also when the queue cannot be saved`() =
        runTest {
            val scope = CoroutineScope(UnconfinedTestDispatcher(testScheduler))

            val start =
                PlaybackLibrarySessionCallback(
                    mockk(),
                    reader,
                    fullDisk,
                    mockk(relaxed = true),
                    scope,
                ).onPlaybackResumption(mockk(), mockk(), isForPlayback = true)
                    .get()

            assertEquals(3, start.mediaItems.size)
        }

    private val fullDisk =
        SavedPlaybackSessionWriter(
            mockk(),
            mockk<DataStore<Preferences>>().also { store ->
                coEvery { store.updateData(any()) } throws IOException("disk full")
            },
        )

    private var playing = 0

    private fun assertSameSongOnEveryStart(coldStart: suspend TestScope.() -> Pair<String, Long>?) =
        runTest {
            dataStore.edit {
                it[PlaybackStateKeys.QUEUE_IDS] = "1,2,3,4"
                it[PlaybackStateKeys.QUEUE_INDEX] = 3
                it[PlaybackStateKeys.POSITION] = 30_000L
            }

            repeat(3) {
                assertEquals("4" to 30_000L, coldStart())
                // What PlaybackService does as soon as playback starts.
                writer.persist(playing, 30_000L, Player.REPEAT_MODE_OFF, shuffleEnabled = false)
            }
        }
}
