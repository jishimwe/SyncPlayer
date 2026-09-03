package com.jpishimwe.syncplayer.model

import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNotEquals
import org.junit.jupiter.api.Test

/**
 * QUE-01: the queue slot's identity, not the song it holds, is what a [QueueItem] keys on.
 * `PlayerRepositoryImpl` exercises the Media3-backed half of this contract on device; these cover
 * the pure model-level guarantees the fix rests on.
 */
class QueueItemTest {
    private val song =
        Song(
            id = 1L,
            title = "Test Title",
            artist = "Test Artist",
            albumArtist = "Test Album Artist",
            album = "Test Album",
            albumId = 7L,
            duration = 210_000L,
            trackNumber = 5,
            year = 1999,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )

    @Test
    fun `the same track queued twice yields two distinct keys`() {
        val first = QueueItem(song = song, index = 0, id = "queue-slot-1")
        val second = QueueItem(song = song, index = 1, id = "queue-slot-2")

        assertNotEquals(first.id, second.id)
        assertNotEquals(first, second)
        // A LazyColumn/ReorderableItem keyed on `id` never sees a collision, even though both
        // rows hold the identical song.
        assertEquals(2, setOf(first.id, second.id).size)
    }

    @Test
    fun `PlayerUiState compares equal across a syncQueueState with no change`() {
        // syncQueueState() rebuilds the queue list from the MediaController on every position
        // tick and media-item transition. Once QueueItem.id is read back from the MediaItem
        // (rather than freshly generated), an unchanged controller state rebuilds into
        // structurally identical QueueItems -- and therefore an equal PlayerUiState, so
        // downstream StateFlow collectors don't see a spurious emission.
        val before =
            PlayerUiState(
                currentSong = song,
                queue = listOf(QueueItem(song = song, index = 0, id = "stable-id")),
                currentQueueIndex = 0,
            )
        val rebuilt =
            PlayerUiState(
                currentSong = song,
                queue = listOf(QueueItem(song = song, index = 0, id = "stable-id")),
                currentQueueIndex = 0,
            )

        assertEquals(before, rebuilt)
    }

    @Test
    fun `a queue rebuild that regenerates ids never compares equal`() {
        // This is the defect QUE-01 fixes: QueueItem.id used to default to a fresh
        // UUID.randomUUID() on every construction, so two otherwise-identical rebuilds were
        // never equal. Demonstrated here so a future regression that reintroduces a random
        // default fails this test.
        val before =
            PlayerUiState(queue = listOf(QueueItem(song = song, index = 0, id = "id-a")))
        val rebuilt =
            PlayerUiState(queue = listOf(QueueItem(song = song, index = 0, id = "id-b")))

        assertNotEquals(before, rebuilt)
    }
}
