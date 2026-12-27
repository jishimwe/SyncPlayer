package com.jpishimwe.syncplayer.data

import android.content.Context
import android.os.Bundle
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import io.mockk.clearMocks
import io.mockk.every
import io.mockk.mockk
import io.mockk.verify
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * #273: a song tapped in Android Auto replaces the queue while the app is open. When it is the song
 * already playing, the app hears of a new timeline and of nothing else, because Media3 finds the
 * two items equal: they differ only in the queue id, which is in their extras.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class PlayerRepositoryImplOutsideQueueTest {
    private var items = listOf(item(1, "a1"), item(2, "a2"), item(3, "a3"))
    private var current = 1
    private val controller =
        mockk<MediaController>(relaxed = true).also { controller ->
            every { controller.mediaItemCount } answers { items.size }
            every { controller.getMediaItemAt(any()) } answers { items[firstArg<Int>()] }
            every { controller.currentMediaItemIndex } answers { current }
            every { controller.currentMediaItem } answers { items[current] }
        }

    @AfterEach
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun item(
        songId: Int,
        queueId: String,
    ): MediaItem {
        val extras = mockk<Bundle>(relaxed = true)
        every { extras.getString(any()) } returns queueId
        val metadata = MediaMetadata.Builder().setTitle("Song $songId").setExtras(extras)
        return MediaItem
            .Builder()
            .setMediaId("$songId")
            .setMediaMetadata(metadata.build())
            .build()
    }

    /** The app, open on the first queue, and the listener the player reports to. */
    private fun TestScope.openApp(): Pair<PlayerRepositoryImpl, Player.Listener> {
        Dispatchers.setMain(StandardTestDispatcher(testScheduler))
        val repository =
            PlayerRepositoryImpl(
                mockk<Context>(relaxed = true),
                mockk(relaxed = true),
                mockk(relaxed = true),
                FakeDataStore(),
            )
        val field = PlayerRepositoryImpl::class.java.getDeclaredField("mediaController")
        field.isAccessible = true
        field.set(repository, controller)
        val listenerField = PlayerRepositoryImpl::class.java.getDeclaredField("playerListener")
        listenerField.isAccessible = true
        val listener = listenerField.get(repository) as Player.Listener
        listener.onMediaItemTransition(
            items[current],
            Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED,
        )
        return repository to listener
    }

    /** A mock, because the unit-test stub behind the real one forgets its flags. */
    private fun events(vararg events: Int) =
        mockk<Player.Events> { every { contains(any()) } answers { firstArg<Int>() in events } }

    @Test
    fun `the app shows a queue that replaced its own around the same song`() =
        runTest {
            val (repository, listener) = openApp()
            items = listOf(item(2, "b1"), item(9, "b2"))
            current = 0

            listener.onEvents(controller, events(Player.EVENT_TIMELINE_CHANGED))

            val state = repository.playbackState.value
            assertEquals(listOf("b1", "b2"), state.queue.map { it.id })
            assertEquals(0, state.currentQueueIndex)
        }

    @Test
    fun `a timeline change that keeps the playing slot does not walk the queue`() =
        runTest {
            val (_, listener) = openApp()
            clearMocks(controller, answers = false)

            listener.onEvents(controller, events(Player.EVENT_TIMELINE_CHANGED))

            verify(exactly = 0) { controller.getMediaItemAt(any()) }
        }
}
