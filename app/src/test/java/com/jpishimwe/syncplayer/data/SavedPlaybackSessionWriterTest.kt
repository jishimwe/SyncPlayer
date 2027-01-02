package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.edit
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import io.mockk.coVerify
import io.mockk.mockk
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The follow-on half of W2 (widget-plan.md, audit pass 2).
 *
 * Restoring at the saved index only helps if something saves it while the widget is the one driving
 * playback. `PlayerRepositoryImpl` cannot: it lives with the app's UI. Measured on device
 * 2026-09-15 -- widget skips, then a relaunch, and the player went back to the pre-skip track.
 */
class SavedPlaybackSessionWriterTest {
    private val queueDao = mockk<QueueDao>(relaxed = true)
    private val dataStore = FakeDataStore()
    private val writer = SavedPlaybackSessionWriter(SavedQueueStore(queueDao, dataStore), dataStore)

    @Test
    fun `persists the index, position and modes`() =
        runTest {
            writer.persist(
                queueIndex = 7,
                positionMs = 52_108L,
                repeatMode = Player.REPEAT_MODE_ALL,
                shuffleEnabled = true,
            )

            val prefs = dataStore.data.first()
            assertEquals(7, prefs[PlaybackStateKeys.QUEUE_INDEX])
            assertEquals(52_108L, prefs[PlaybackStateKeys.POSITION])
            assertEquals(RepeatMode.ALL.ordinal, prefs[PlaybackStateKeys.REPEAT_MODE])
            assertEquals(true, prefs[PlaybackStateKeys.SHUFFLE])
        }

    @Test
    fun `leaves the queue ids alone`() =
        runTest {
            // A move within the queue does not change its contents. Writing the ids here could only
            // disagree with Room, and the reader uses them to decide whether the saved index still
            // describes this queue at all. replaceQueue() writes them, together with the rows.
            dataStore.edit { it[PlaybackStateKeys.QUEUE_IDS] = "10,11,12" }

            writer.persist(3, 0L, Player.REPEAT_MODE_OFF, false)

            assertEquals("10,11,12", dataStore.data.first()[PlaybackStateKeys.QUEUE_IDS])
        }

    @Test
    fun `ignores an unset queue index`() =
        runTest {
            // Player.currentMediaItemIndex is C.INDEX_UNSET on an empty player; persisting it would
            // overwrite a good saved index with garbage.
            writer.persist(-1, 0L, Player.REPEAT_MODE_OFF, false)

            assertNull(dataStore.data.first()[PlaybackStateKeys.QUEUE_INDEX])
            assertEquals(0, dataStore.writeCount)
        }

    @Test
    fun `clamps a negative position`() =
        runTest {
            writer.persist(0, -1L, Player.REPEAT_MODE_OFF, false)

            assertEquals(0L, dataStore.data.first()[PlaybackStateKeys.POSITION])
        }

    @Test
    fun `round-trips repeat one`() =
        runTest {
            writer.persist(0, 0L, Player.REPEAT_MODE_ONE, false)

            assertEquals(
                RepeatMode.ONE.ordinal,
                dataStore.data.first()[PlaybackStateKeys.REPEAT_MODE],
            )
        }

    @Test
    fun `an empty queue does not replace the saved one`() =
        runTest {
            writer.replaceQueue(emptyList(), 0)

            coVerify(exactly = 0) { queueDao.replaceQueue(any()) }
            assertEquals(0, dataStore.writeCount)
        }
}
