package com.jpishimwe.syncplayer.data

import android.content.Context
import android.os.Bundle
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.emptyPreferences
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.model.Song
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.setMain

/**
 * A queue of [size] slots, and a controller that behaves like a list with a current item.
 *
 * Slot `qN` holds song N. [shuffleOrder] lists slot indices in play order; null is shuffle off.
 */
internal class FakeQueue(
    size: Int,
    var current: Int,
    repeatMode: Int = Player.REPEAT_MODE_OFF,
    shuffleOrder: List<Int>? = null,
) {
    private val items = (1..size).map { mediaItem(it) }.toMutableList()
    private var playOrder = shuffleOrder ?: items.indices.toList()

    /** The slots each controller call took out, in call order. */
    val removals = mutableListOf<List<String>>()

    /** The slots playback was sent to, in call order. */
    val seeks = mutableListOf<String>()

    /** The playing slot was removed and Media3 found nothing to play after it. */
    var ended = false
        private set

    val replacements = mutableListOf<List<QueueEntity>>()
    private val savedPreferences = MutableStateFlow(emptyPreferences())
    var preferences: Preferences by savedPreferences::value
    val dataStore =
        mockk<DataStore<Preferences>>().also { store ->
            every { store.data } returns savedPreferences
            coEvery { store.updateData(any()) } coAnswers {
                preferencesGate?.await()
                preferences = firstArg<suspend (Preferences) -> Preferences>()(preferences)
                preferences
            }
        }

    /** Songs whose file is gone: their rows are still saved, but the library has no such song. */
    var missingSongs: Set<Long> = emptySet()
    var position = 0L

    /** Holds back every read of the saved rows until it completes, as a slow disk would. */
    var readGate: CompletableDeferred<Unit>? = null

    /** The same for every write of the preferences. */
    var preferencesGate: CompletableDeferred<Unit>? = null

    /** The app's listener. Told of each change of the playing slot, as a real controller does. */
    private var listener: Player.Listener? = null
    var repeat = repeatMode
        private set
    var shuffled = shuffleOrder != null
        private set

    val dao =
        mockk<QueueDao>(relaxed = true).also { dao ->
            var rows = (1..size).map { QueueEntity("q$it", it.toLong(), it - 1) }
            coEvery { dao.getQueue() } coAnswers {
                readGate?.await()
                rows.map { it.copy() }
            }
            coEvery { dao.replaceQueue(any()) } answers {
                rows = firstArg<List<QueueEntity>>().sortedBy { it.position }
                replacements.add(rows)
            }
            coEvery { dao.addToQueue(any()) } answers { rows = rows + firstArg<QueueEntity>() }
            coEvery { dao.insertList(any()) } answers
                { rows = rows + firstArg<List<QueueEntity>>() }
        }

    /** The one object that the app and the service share, until the process dies. */
    var savedQueue = SavedQueueStore(dao, dataStore)
        private set

    private val timeline =
        mockk<Timeline>(relaxed = true).also { timeline ->
            every { timeline.windowCount } answers { items.size }
            every { timeline.getNextWindowIndex(any(), any(), any()) } answers {
                next(firstArg(), secondArg(), thirdArg())
            }
        }

    val controller =
        mockk<MediaController>(relaxed = true).also { controller ->
            every { controller.mediaItemCount } answers { items.size }
            every { controller.getMediaItemAt(any()) } answers { items[firstArg<Int>()] }
            every { controller.currentMediaItemIndex } answers { current }
            every { controller.currentTimeline } returns timeline
            every { controller.addListener(any()) } answers { listener = firstArg() }
            every { controller.repeatMode } answers { repeat }
            every { controller.repeatMode = any() } answers { repeat = firstArg() }
            every { controller.shuffleModeEnabled = any() } answers { shuffled = firstArg() }
            every { controller.playbackState } answers {
                if (ended) Player.STATE_ENDED else Player.STATE_READY
            }
            every { controller.shuffleModeEnabled } answers { shuffled }
            every { controller.seekToDefaultPosition(any()) } answers {
                goTo(firstArg(), 0L)
                // As Media3 does: a seek wakes an ended player.
                ended = false
                slots.getOrNull(current)?.let { seeks.add(it) }
            }
            every { controller.removeMediaItem(any()) } answers {
                remove(firstArg<Int>(), firstArg<Int>() + 1)
            }
            every { controller.removeMediaItems(any(), any()) } answers {
                remove(firstArg<Int>(), secondArg<Int>())
            }
            every { controller.currentPosition } answers { position }
            every { controller.currentMediaItem } answers { items.getOrNull(current) }
            every { controller.clearMediaItems() } answers { items.clear() }
            every { controller.setMediaItems(any(), any(), any()) } answers {
                items.clear()
                items.addAll(firstArg<List<MediaItem>>())
                current = secondArg()
                position = thirdArg<Long>().coerceAtLeast(0L)
                transition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            }
            every { controller.addMediaItems(any()) } answers {
                val wasEmpty = items.isEmpty()
                items.addAll(firstArg<List<MediaItem>>())
                if (wasEmpty) transition(Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED)
            }
            every { controller.addMediaItem(any()) } answers { items.add(firstArg()) }
            every { controller.addMediaItem(any(), any()) } answers {
                items.add(firstArg<Int>().coerceAtMost(items.size), secondArg())
                if (firstArg<Int>() <= current) current++
            }
            every { controller.seekTo(any<Int>(), any()) } answers {
                goTo(firstArg(), secondArg())
            }
            every { controller.moveMediaItem(any(), any()) } answers {
                val playing = items.getOrNull(current)
                items.add(secondArg(), items.removeAt(firstArg()))
                current = items.indexOf(playing)
            }
        }

    val slots get() = items.map { "q${it.mediaId}" }
    val currentSlot get() = slots.getOrNull(current)

    /** The process is gone, and with it the player: only the rows and preferences are left. */
    fun die() {
        items.clear()
        current = 0
        position = 0L
        savedQueue = SavedQueueStore(dao, dataStore)
    }

    fun savedSongs() = replacements.last().map { it.songId to it.position }

    fun savedRows() = replacements.last().map { it.id to it.position }

    /** A seek is a transition only when it reaches another slot. */
    private fun goTo(
        index: Int,
        positionMs: Long,
    ) {
        val moved = index != current
        current = index
        position = positionMs
        if (moved) transition(Player.MEDIA_ITEM_TRANSITION_REASON_SEEK)
    }

    private fun transition(reason: Int) {
        listener?.onMediaItemTransition(items.getOrNull(current), reason)
    }

    private fun next(
        index: Int,
        repeatMode: Int,
        shuffled: Boolean,
    ): Int {
        if (repeatMode == Player.REPEAT_MODE_ONE) return index
        val order = if (shuffled) playOrder else items.indices.toList()
        return order.getOrNull(order.indexOf(index) + 1)
            ?: if (repeatMode == Player.REPEAT_MODE_ALL) order.first() else C.INDEX_UNSET
    }

    private fun remove(
        from: Int,
        to: Int,
    ) {
        // Media3 looks for the successor with the current repeat mode: under Repeat One that is
        // the removed item itself, so it finds none (#274).
        val lost = current in from until to
        val hasSuccessor = controller.repeatMode != Player.REPEAT_MODE_ONE && to < items.size
        val range = items.subList(from, to)
        removals.add(range.map { "q${it.mediaId}" })
        range.clear()
        // A MediaController answers a removal with a placeholder timeline in list order.
        playOrder = items.indices.toList()
        when {
            lost && hasSuccessor -> current = from
            lost -> {
                current = 0
                ended = true
            }
            current >= to -> current -= to - from
        }
    }

    fun mediaItem(number: Int): MediaItem {
        val extras = mockk<Bundle>(relaxed = true)
        every { extras.getString(any()) } returns "q$number"
        val metadata =
            MediaMetadata
                .Builder()
                .setTitle("Song $number")
                .setExtras(extras)
                .build()
        return MediaItem
            .Builder()
            .setMediaId(number.toString())
            .setMediaMetadata(metadata)
            .build()
    }
}

/** A repository connected to [queue]'s controller, table and preferences. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.queueRepository(queue: FakeQueue): PlayerRepositoryImpl {
    Dispatchers.setMain(StandardTestDispatcher(testScheduler))
    val songRepository = mockk<SongRepository>(relaxed = true)
    every { songRepository.getSongById(any()) } returns flowOf(null)
    every { songRepository.getSongsByIds(any()) } answers {
        flowOf((firstArg<List<Long>>() - queue.missingSongs).distinct().map { queueSong(it) })
    }
    val repository =
        PlayerRepositoryImpl(
            mockk<Context>(relaxed = true),
            queue.dao,
            songRepository,
            queue.dataStore,
            savedQueue = queue.savedQueue,
        )
    val field = PlayerRepositoryImpl::class.java.getDeclaredField("mediaController")
    field.isAccessible = true
    field.set(repository, queue.controller)
    return repository
}

internal fun queueSong(id: Long) =
    Song(
        id = id,
        title = "Song $id",
        artist = "Artist",
        albumArtist = "Artist",
        album = "Album",
        albumId = 1L,
        duration = 200_000L,
        trackNumber = id.toInt(),
        year = 2024,
        dateAdded = 0L,
        contentUri = null,
        albumArtUri = null,
    )

internal suspend fun PlayerRepositoryImpl.remove(vararg slots: String) =
    removeFromQueue(slots.toSet())
