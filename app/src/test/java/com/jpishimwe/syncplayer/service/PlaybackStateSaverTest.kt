package com.jpishimwe.syncplayer.service

import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.PlaybackStateKeys
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionWriter
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

@OptIn(ExperimentalCoroutinesApi::class)
class PlaybackStateSaverTest {
    private val dataStore = FakeDataStore()
    private var items = 0
    private var index = 0
    private var repeat = Player.REPEAT_MODE_OFF
    private var shuffle = false
    private var state = Player.STATE_READY
    private val player =
        mockk<Player>().also { player ->
            every { player.mediaItemCount } answers { items }
            every { player.currentMediaItemIndex } answers { index }
            every { player.currentPosition } returns 30_000L
            every { player.repeatMode } answers { repeat }
            every { player.shuffleModeEnabled } answers { shuffle }
            every { player.playbackState } answers { state }
        }

    /** The app's restore reaches the service as three commands: the items, repeat, shuffle. */
    @Test
    fun `repeat and shuffle set after the queue is loaded are saved`() =
        runTest {
            val saver = saver()
            items = 4
            index = 2
            saver.onMediaItemTransition(null, Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)

            repeat = Player.REPEAT_MODE_ALL
            saver.onRepeatModeChanged(repeat)
            assertEquals(RepeatMode.ALL.ordinal, saved()[PlaybackStateKeys.REPEAT_MODE])

            shuffle = true
            saver.onShuffleModeEnabledChanged(true)
            assertEquals(true, saved()[PlaybackStateKeys.SHUFFLE])
            assertEquals(2, saved()[PlaybackStateKeys.QUEUE_INDEX])
        }

    /** A restore from the widget or a headset sets the modes first, on a player without a queue. */
    @Test
    fun `modes set on an empty player do not overwrite the saved place`() =
        runTest {
            dataStore.edit { it[PlaybackStateKeys.QUEUE_INDEX] = 3 }
            val saver = saver()

            saver.onRepeatModeChanged(Player.REPEAT_MODE_ALL)
            saver.onShuffleModeEnabledChanged(true)

            assertEquals(3, saved()[PlaybackStateKeys.QUEUE_INDEX])
        }

    /** What a restart needs to know that the last song is not worth resuming (#321). */
    @Test
    fun `a queue that played to its end is saved as ended, until it plays again`() =
        runTest {
            val saver = saver()
            items = 4
            state = Player.STATE_ENDED
            saver.onPlaybackStateChanged(state)
            assertEquals(true, saved()[PlaybackStateKeys.ENDED])

            state = Player.STATE_READY
            saver.onIsPlayingChanged(true)
            assertEquals(false, saved()[PlaybackStateKeys.ENDED])
        }

    @Test
    fun `an empty player that ends does not overwrite the saved place`() =
        runTest {
            state = Player.STATE_ENDED

            saver().onPlaybackStateChanged(state)

            assertEquals(0, dataStore.writeCount)
        }

    private suspend fun saved(): Preferences = dataStore.data.first()

    private fun TestScope.saver() =
        PlaybackStateSaver(
            player,
            SavedPlaybackSessionWriter(mockk(), dataStore),
            CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
        )
}
