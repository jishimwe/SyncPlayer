package com.jpishimwe.syncplayer.data

import android.os.SystemClock
import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.ShuffleOrder.DefaultShuffleOrder
import androidx.media3.exoplayer.source.SilenceMediaSource
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * #274, against a real [ExoPlayer] with silent media: what Media3 does when the playing item is
 * removed under Repeat One, and that [removeSlots] moves to the following item instead.
 *
 * The queue is `a b c d e`, paused, with `b` playing.
 */
@OptIn(UnstableApi::class)
@RunWith(AndroidJUnit4::class)
class QueueSlotRemovalTest {
    private lateinit var player: ExoPlayer

    /** Every playback state reported since the queue was ready. Main thread only. */
    private val states = mutableListOf<Int>()

    @Before
    fun setup() {
        onMain {
            player = ExoPlayer.Builder(ApplicationProvider.getApplicationContext()).build()
            player.setMediaSources(listOf("a", "b", "c", "d", "e").map(::silence), 1, 0L)
            player.repeatMode = Player.REPEAT_MODE_ONE
            player.prepare()
        }
        awaitState(Player.STATE_READY)
        onMain {
            player.addListener(
                object : Player.Listener {
                    override fun onPlaybackStateChanged(playbackState: Int) {
                        states.add(playbackState)
                    }
                },
            )
        }
    }

    @After
    fun tearDown() = onMain { player.release() }

    /** The control: if this fails after a Media3 update, [removeSlots] may not need its seek. */
    @Test
    fun a_plain_removal_of_the_playing_item_ends_playback_at_the_top() {
        onMain { player.removeMediaItem(1) }

        awaitState(Player.STATE_ENDED)
        assertPlaying("a", queue = listOf("a", "c", "d", "e"))
    }

    @Test
    fun removeSlots_moves_to_the_following_item() {
        onMain { player.removeSlots(setOf(1)) }

        awaitReadyWithoutEnding()
        assertPlaying("c", queue = listOf("a", "c", "d", "e"))
    }

    @Test
    fun removeSlots_moves_past_the_rest_of_the_selection() {
        onMain { player.removeSlots(setOf(0, 1, 2, 4)) }

        awaitReadyWithoutEnding()
        assertPlaying("d", queue = listOf("d"))
    }

    @Test
    fun removeSlots_follows_the_shuffled_order() {
        shuffle(3, 1, 4, 0, 2)

        onMain { player.removeSlots(setOf(1)) }

        awaitReadyWithoutEnding()
        assertPlaying("e", queue = listOf("a", "c", "d", "e"))
    }

    @Test
    fun removeSlots_follows_the_shuffled_order_past_the_rest_of_the_selection() {
        shuffle(3, 1, 4, 0, 2)

        onMain { player.removeSlots(setOf(1, 4)) }

        awaitReadyWithoutEnding()
        assertPlaying("a", queue = listOf("a", "c", "d"))
    }

    @Test
    fun removeSlots_does_not_wake_a_player_that_has_ended() {
        onMain {
            player.seekToDefaultPosition(4)
            player.removeSlots(setOf(4))
            player.playWhenReady = true
        }
        awaitState(Player.STATE_ENDED)
        onMain { states.clear() }

        onMain { player.removeSlots(setOf(0)) }

        SystemClock.sleep(SETTLE_MS)
        onMain {
            assertEquals(Player.STATE_ENDED, player.playbackState)
            assertEquals(emptyList<Int>(), states)
            assertEquals(3, player.mediaItemCount)
        }
    }

    private fun shuffle(vararg order: Int) =
        onMain {
            player.setShuffleOrder(DefaultShuffleOrder(order, 0L))
            player.shuffleModeEnabled = true
        }

    private fun silence(id: String): MediaSource =
        SilenceMediaSource
            .Factory()
            .setDurationUs(ITEM_DURATION_US)
            .createMediaSource()
            .apply {
                updateMediaItem(
                    mediaItem
                        .buildUpon()
                        .setMediaId(id)
                        .build(),
                )
            }

    private fun assertPlaying(
        id: String,
        queue: List<String>,
    ) = onMain {
        val ids = (0 until player.mediaItemCount).map { player.getMediaItemAt(it).mediaId }
        assertEquals(queue, ids)
        assertEquals(id, player.currentMediaItem?.mediaId)
        assertEquals(Player.REPEAT_MODE_ONE, player.repeatMode)
        assertFalse(player.playWhenReady)
    }

    private fun awaitReadyWithoutEnding() {
        awaitState(Player.STATE_READY)
        onMain { assertFalse("playback ended on the way", Player.STATE_ENDED in states) }
    }

    private fun awaitState(expected: Int) {
        val deadline = SystemClock.elapsedRealtime() + TIMEOUT_MS
        var actual = -1
        while (SystemClock.elapsedRealtime() < deadline) {
            onMain {
                player.playerError?.let { throw AssertionError("the player failed", it) }
                actual = player.playbackState
            }
            if (actual == expected) return
            SystemClock.sleep(POLL_MS)
        }
        fail("expected playback state $expected within $TIMEOUT_MS ms, was $actual")
    }

    /** Runs [block] on the main thread, and rethrows here: a throw there would kill the process. */
    private fun onMain(block: () -> Unit) {
        var result = Result.success(Unit)
        InstrumentationRegistry.getInstrumentation().runOnMainSync { result = runCatching(block) }
        result.getOrThrow()
    }

    private companion object {
        const val ITEM_DURATION_US = 60_000_000L
        const val TIMEOUT_MS = 10_000L
        const val POLL_MS = 20L
        const val SETTLE_MS = 500L
    }
}
