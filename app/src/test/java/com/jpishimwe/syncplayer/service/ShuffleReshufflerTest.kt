package com.jpishimwe.syncplayer.service

import androidx.annotation.OptIn
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ShuffleOrder
import io.mockk.CapturingSlot
import io.mockk.every
import io.mockk.mockk
import io.mockk.slot
import io.mockk.verify
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotSame
import org.junit.jupiter.api.Test

/**
 * [ShuffleReshuffler] attaches a `Player.Listener` to the service's real [ExoPlayer] and, on every
 * shuffle-off-to-on edge, hands it a fresh [ShuffleOrder]. The listener is captured off the mock
 * player with a slot -- as [PlayCountTrackerTest] does -- so these tests can drive the exact
 * callback Media3 would fire, without a real player.
 */
@OptIn(UnstableApi::class)
class ShuffleReshufflerTest {
    private fun mockPlayer(mediaItemCount: Int = 5): ExoPlayer {
        val player = mockk<ExoPlayer>(relaxed = true)
        every { player.mediaItemCount } returns mediaItemCount
        return player
    }

    private fun captureListener(player: ExoPlayer): CapturingSlot<Player.Listener> {
        val captured = slot<Player.Listener>()
        every { player.addListener(capture(captured)) } returns Unit
        return captured
    }

    @Test
    fun `turning shuffle on sets a fresh shuffle order sized to the playlist`() {
        val player = mockPlayer(mediaItemCount = 7)
        val listener = captureListener(player)
        val reshuffler = ShuffleReshuffler()

        reshuffler.attach(player)
        listener.captured.onShuffleModeEnabledChanged(true)

        val order = slot<ShuffleOrder>()
        verify(exactly = 1) { player.setShuffleOrder(capture(order)) }
        assertEquals(7, order.captured.length)
    }

    @Test
    fun `turning shuffle off does not touch the shuffle order`() {
        val player = mockPlayer()
        val listener = captureListener(player)
        val reshuffler = ShuffleReshuffler()

        reshuffler.attach(player)
        listener.captured.onShuffleModeEnabledChanged(false)

        verify(exactly = 0) { player.setShuffleOrder(any()) }
    }

    @Test
    fun `toggling off then on again reshuffles -- not the same order as last time`() {
        val player = mockPlayer(mediaItemCount = 3)
        val listener = captureListener(player)
        val reshuffler = ShuffleReshuffler()

        reshuffler.attach(player)
        listener.captured.onShuffleModeEnabledChanged(true)
        listener.captured.onShuffleModeEnabledChanged(false)
        listener.captured.onShuffleModeEnabledChanged(true)

        val orders = mutableListOf<ShuffleOrder>()
        verify(exactly = 2) { player.setShuffleOrder(capture(orders)) }
        // #163's bug was the exact same ShuffleOrder instance being reused; this is a new one
        // each time shuffle re-enables.
        assertEquals(2, orders.size)
        assertNotSame(orders[0], orders[1])
        assertEquals(orders[0].length, orders[1].length)
    }

    @Test
    fun `attaching to a new player detaches from the old one first`() {
        val playerA = mockPlayer()
        val playerB = mockPlayer()
        val listenerA = captureListener(playerA)
        captureListener(playerB)
        val reshuffler = ShuffleReshuffler()

        reshuffler.attach(playerA)
        reshuffler.attach(playerB)

        verify(exactly = 1) { playerA.removeListener(listenerA.captured) }
    }

    @Test
    fun `detach stops further reshuffles, and is safe to call twice`() {
        val player = mockPlayer()
        val listener = captureListener(player)
        val reshuffler = ShuffleReshuffler()

        reshuffler.attach(player)
        reshuffler.detach()
        reshuffler.detach() // must not throw

        // The real player would stop delivering callbacks once removeListener() is honoured, but
        // even a stray call on the captured reference must be a no-op post-detach.
        listener.captured.onShuffleModeEnabledChanged(true)

        verify(exactly = 0) { player.setShuffleOrder(any()) }
    }
}
