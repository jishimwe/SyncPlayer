package com.jpishimwe.syncplayer.data

import androidx.datastore.preferences.core.MutablePreferences
import androidx.datastore.preferences.core.edit
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import io.mockk.coEvery
import io.mockk.mockk
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Test

/**
 * The W2 regression guard (widget-plan.md, audit pass 2).
 *
 * Every path that can start playback without the app being opened -- the widget's play button,
 * Android Auto, Bluetooth, the system's resumption notification -- used to rebuild the queue and
 * then start it at item 0, position 0. Measured on device 2026-09-15: a widget showing "Ta reine"
 * paused at 0:52 played track 1 of 1,330 from the top. These tests pin the read that fixes it.
 */
class SavedPlaybackSessionReaderTest {
    private fun song(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 200_000L,
            trackNumber = id.toInt(),
            year = 2020,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )

    /**
     * A reader over [queue], with DataStore seeded by [prefs] through the same `edit {}` path
     * production writes through.
     */
    private suspend fun reader(
        queue: List<QueueEntity>,
        songs: List<Song> = queue.map { song(it.songId) }.distinctBy { it.id },
        prefs: (MutablePreferences) -> Unit = {},
    ): SavedPlaybackSessionReader {
        val queueDao = mockk<QueueDao>()
        coEvery { queueDao.getQueue() } returns queue
        val songRepository = mockk<SongRepository>()
        coEvery { songRepository.getSongsByIds(any()) } returns flowOf(songs)
        val dataStore = FakeDataStore()
        dataStore.edit { prefs(it) }
        return SavedPlaybackSessionReader(queueDao, songRepository, dataStore)
    }

    private fun rows(vararg songIds: Long) =
        songIds.mapIndexed { index, songId ->
            QueueEntity(id = "row-$index", songId = songId, position = index)
        }

    @Test
    fun `resumes at the saved index and position`() =
        runTest {
            val queue = rows(10L, 11L, 12L)
            val saved =
                reader(queue) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,11,12"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 2
                    prefs[PlaybackStateKeys.POSITION] = 52_108L
                }.read()

            assertEquals(3, saved?.mediaItems?.size)
            assertEquals(2, saved?.startIndex)
            assertEquals(52_108L, saved?.startPositionMs)
        }

    @Test
    fun `returns null when there is no queue to resume`() =
        runTest {
            assertNull(reader(emptyList()).read())
        }

    @Test
    fun `returns null when no queued song still exists in the library`() =
        runTest {
            assertNull(reader(rows(10L), songs = emptyList()).read())
        }

    @Test
    fun `falls back to the top when the saved ids describe a different queue`() =
        runTest {
            // Room has moved on since DataStore was written -- a queue edit that raced a process
            // death. The saved index then points at a track that is no longer there, so resuming
            // on it would play the wrong song, which is worse than starting over.
            val saved =
                reader(rows(10L, 11L, 12L)) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "77,88"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 2
                    prefs[PlaybackStateKeys.POSITION] = 52_108L
                }.read()

            assertEquals(0, saved?.startIndex)
            assertEquals(0L, saved?.startPositionMs)
        }

    @Test
    fun `falls back to the top when the saved ids name a song the queue no longer has`() =
        runTest {
            val saved =
                reader(rows(50L, 11L, 51L)) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,11,12"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 0
                    prefs[PlaybackStateKeys.POSITION] = 9_000L
                }.read()

            assertEquals(0, saved!!.startIndex)
            assertEquals(0L, saved.startPositionMs)
        }

    @Test
    fun `an album taken from the old queue keeps its own order`() =
        runTest {
            val saved =
                reader(rows(12L, 10L)) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,11,12"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 1
                }.read()

            assertEquals(listOf("12", "10"), saved!!.mediaItems.map { it.mediaId })
            assertEquals(0, saved.startIndex)
        }

    @Test
    fun `falls back to the top when the saved index is out of range`() =
        runTest {
            val saved =
                reader(rows(10L, 11L)) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,11"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 9
                    prefs[PlaybackStateKeys.POSITION] = 52_108L
                }.read()

            assertEquals(0, saved?.startIndex)
            assertEquals(0L, saved?.startPositionMs)
        }

    @Test
    fun `carries repeat and shuffle across the restore`() =
        runTest {
            val saved =
                reader(rows(10L)) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 0
                    prefs[PlaybackStateKeys.REPEAT_MODE] = RepeatMode.ALL.ordinal
                    prefs[PlaybackStateKeys.SHUFFLE] = true
                }.read()

            assertEquals(Player.REPEAT_MODE_ALL, saved?.repeatMode)
            assertEquals(true, saved?.shuffleEnabled)
        }

    @Test
    fun `defaults to repeat off and no shuffle when nothing was saved`() =
        runTest {
            val saved = reader(rows(10L)).read()

            assertEquals(Player.REPEAT_MODE_OFF, saved?.repeatMode)
            assertEquals(false, saved?.shuffleEnabled)
            assertEquals(0, saved?.startIndex)
        }

    @Test
    fun `a track queued twice restores as two items`() =
        runTest {
            // Walks the queue rows, not the deduped song list -- the rule the app follows,
            // so a duplicate in the queue survives a process death instead of collapsing.
            val saved =
                reader(rows(10L, 10L, 11L)) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,10,11"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 1
                }.read()

            assertEquals(3, saved?.mediaItems?.size)
            assertEquals(1, saved?.startIndex)
        }

    @Test
    fun `orders the restored items by queue position, not by row order`() =
        runTest {
            val shuffledRows =
                listOf(
                    QueueEntity(id = "row-c", songId = 12L, position = 2),
                    QueueEntity(id = "row-a", songId = 10L, position = 0),
                    QueueEntity(id = "row-b", songId = 11L, position = 1),
                )
            val saved =
                reader(shuffledRows, songs = listOf(song(10L), song(11L), song(12L))) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,11,12"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 1
                }.read()

            assertEquals(
                listOf("10", "11", "12"),
                saved?.mediaItems?.map { it.mediaId },
            )
            assertEquals(1, saved?.startIndex)
        }

    @Test
    fun `keeps the place when a song before it is gone`() =
        runTest {
            val saved =
                reader(rows(10L, 11L, 12L), songs = listOf(song(10L), song(12L))) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,11,12"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 2
                    prefs[PlaybackStateKeys.POSITION] = 52_108L
                }.read()

            assertEquals(listOf("10", "12"), saved?.mediaItems?.map { it.mediaId })
            assertEquals(1, saved?.startIndex)
            assertEquals(52_108L, saved?.startPositionMs)
        }

    @Test
    fun `follows the saved ids when an older version saved two rows on one position`() =
        runTest {
            val clashing =
                listOf(
                    QueueEntity(id = "a", songId = 10L, position = 0),
                    QueueEntity(id = "b", songId = 11L, position = 2),
                    QueueEntity(id = "c", songId = 12L, position = 2),
                )
            val saved =
                reader(clashing) { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = "10,12,11"
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = 2
                    prefs[PlaybackStateKeys.POSITION] = 52_108L
                }.read()

            assertEquals(listOf("10", "12", "11"), saved?.mediaItems?.map { it.mediaId })
            assertEquals(2, saved?.startIndex)
        }
}
