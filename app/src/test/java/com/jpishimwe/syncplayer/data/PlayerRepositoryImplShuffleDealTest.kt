package com.jpishimwe.syncplayer.data

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.model.Song
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test
import kotlin.random.Random

/**
 * #164: between the app replacing the queue (or turning shuffle on) and the service's dealt order
 * reaching the controller, the controller answers from a masking timeline -- identity order, or
 * the previous order. The NEXT band and count must come from the order the repository dealt, not
 * from that placeholder, and switch back to the timeline once the real order has arrived.
 *
 * The timeline is a mock whose shuffled order is swappable, standing in for the placeholder and
 * then the arrived order. Drives the private `playerListener` the way the other
 * PlayerRepositoryImpl tests do.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplShuffleDealTest {
    private val itemCount = 50
    private val startIndex = 30
    private val seed = 11

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    /** A timeline whose shuffled play order is [order] (a permutation of `0 until itemCount`). */
    private fun timelineWithOrder(order: IntArray): Timeline {
        val playOrder = PlayOrder(order)
        val timeline = mockk<Timeline>(relaxed = true)
        every { timeline.isEmpty } returns false
        every { timeline.windowCount } returns itemCount
        every { timeline.getFirstWindowIndex(true) } returns order.first()
        every { timeline.getNextWindowIndex(any(), any(), true) } answers {
            playOrder.next(firstArg(), secondArg())
        }
        return timeline
    }

    private val identity = IntArray(itemCount) { it }

    private class Fixture(
        val repository: PlayerRepositoryImpl,
        val listener: Player.Listener,
        var timeline: Timeline,
        var shuffle: Boolean,
    )

    private fun fixture(
        shuffle: Boolean,
        initialOrder: IntArray,
    ): Fixture {
        val songRepository = mockk<SongRepository>(relaxed = true)
        every { songRepository.getSongById(any()) } returns flowOf(null)
        val dataStore = mockk<DataStore<Preferences>>(relaxed = true)
        coEvery { dataStore.updateData(any()) } returns emptyPreferences()
        val repository =
            PlayerRepositoryImpl(
                mockk<Context>(relaxed = true),
                mockk<QueueDao>(relaxed = true),
                songRepository,
                dataStore,
                ShuffleDealer(Random(seed)),
            )
        val listener = field<Player.Listener>(repository, "playerListener")
        val fixture = Fixture(repository, listener, timelineWithOrder(initialOrder), shuffle)

        val controller = mockk<MediaController>(relaxed = true)
        every { controller.mediaItemCount } returns itemCount
        every { controller.currentMediaItemIndex } returns startIndex
        every { controller.repeatMode } returns Player.REPEAT_MODE_OFF
        every { controller.shuffleModeEnabled } answers { fixture.shuffle }
        every { controller.shuffleModeEnabled = any() } answers { fixture.shuffle = firstArg() }
        every { controller.currentTimeline } answers { fixture.timeline }
        every { controller.nextMediaItemIndex } answers {
            fixture.timeline.getNextWindowIndex(startIndex, Player.REPEAT_MODE_OFF, true)
        }
        every { controller.previousMediaItemIndex } returns C.INDEX_UNSET
        every { controller.getMediaItemAt(any()) } answers {
            MediaItem.Builder().setMediaId(firstArg<Int>().toString()).build()
        }
        val controllerField = PlayerRepositoryImpl::class.java.getDeclaredField("mediaController")
        controllerField.isAccessible = true
        controllerField.set(repository, controller)
        return fixture
    }

    private fun <T> field(
        repository: PlayerRepositoryImpl,
        name: String,
    ): T {
        val f = PlayerRepositoryImpl::class.java.getDeclaredField(name)
        f.isAccessible = true
        @Suppress("UNCHECKED_CAST")
        return f.get(repository) as T
    }

    /** What ShuffleDealer(Random(seed)) deals first for this queue and start track. */
    private fun expectedDeal() = currentFirstOrder(itemCount, startIndex, Random(seed))

    @Test
    fun `shuffle-playing shows the dealt order while the placeholder is still identity`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val f = fixture(shuffle = true, initialOrder = identity)

            f.repository.playSongs((0 until itemCount).map { song(it.toLong()) }, startIndex)
            f.listener.onTimelineChanged(f.timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            runCurrent()

            val state = f.repository.playbackState.value
            // Identity would say 50 - 30 - 1 = 19 left, with track 31 next.
            assertEquals(itemCount - 1, state.upNextCount)
            assertEquals(expectedDeal()[1], state.nextQueueIndex)
        }

    @Test
    fun `once the service's order arrives the timeline is trusted again`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            val f = fixture(shuffle = true, initialOrder = identity)
            f.repository.playSongs((0 until itemCount).map { song(it.toLong()) }, startIndex)

            f.timeline = timelineWithOrder(expectedDeal())
            f.listener.onTimelineChanged(f.timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            // The same order, now read from the timeline -- then a later reorder must show through.
            val later = currentFirstOrder(itemCount, startIndex, Random(99))
            f.timeline = timelineWithOrder(later)
            f.listener.onTimelineChanged(f.timeline, Player.TIMELINE_CHANGE_REASON_PLAYLIST_CHANGED)
            runCurrent()

            assertEquals(later[1], f.repository.playbackState.value.nextQueueIndex)
        }

    @Test
    fun `turning shuffle on ignores a previous order that also began at this track`() =
        runTest {
            Dispatchers.setMain(StandardTestDispatcher(testScheduler))
            // The placeholder after a toggle keeps the old order -- which started at this track.
            val previous = currentFirstOrder(itemCount, startIndex, Random(5))
            val f = fixture(shuffle = false, initialOrder = previous)

            f.repository.setShuffle(true)
            f.listener.onShuffleModeEnabledChanged(true)
            runCurrent()

            val state = f.repository.playbackState.value
            assertEquals(itemCount - 1, state.upNextCount)
            assertEquals(expectedDeal()[1], state.nextQueueIndex)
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
