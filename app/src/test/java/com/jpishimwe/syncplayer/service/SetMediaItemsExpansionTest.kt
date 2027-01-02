package com.jpishimwe.syncplayer.service

import android.os.Bundle
import androidx.datastore.preferences.core.edit
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaSession
import com.jpishimwe.syncplayer.data.FakeDataStore
import com.jpishimwe.syncplayer.data.PlaybackStateKeys
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionWriter
import com.jpishimwe.syncplayer.data.SavedQueueStore
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.queueItemId
import com.jpishimwe.syncplayer.model.toMediaItem
import io.mockk.coEvery
import io.mockk.coVerify
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.flowOf
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertFalse
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import java.io.IOException
import java.util.concurrent.Future

/**
 * [PlaybackLibrarySessionCallback.onSetMediaItems] expands a lone song into its album for Android
 * Auto, which sends the tapped song and nothing else. The app's own queue must come back untouched:
 * `PlayerRepositoryImpl` has already written that queue to Room, so an expanded one no longer
 * matches it, and the next launch drops the saved track and position.
 *
 * The expanded queue is saved the way the app saves its own, or the app can neither remove from it
 * nor reorder it (#273).
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SetMediaItemsExpansionTest {
    // The ids seen on the tablet: song 1929 is the second track of a six-track album.
    private val album = listOf(886L, 1929L, 841L, 1723L, 1271L, 1453L).map(::song)
    private val songRepository =
        mockk<SongRepository> {
            every { getSongById(any()) } answers {
                flowOf(album.find { it.id == firstArg<Long>() })
            }
            every { getSongsByAlbum(any()) } returns flowOf(album)
            every { getSongsByIds(any()) } returns flowOf(album)
        }

    private var rows = listOf(QueueEntity("old", 7L, 0))
    private val queueDao =
        mockk<QueueDao> {
            coEvery { getQueue() } answers { rows }
            coEvery { replaceQueue(any()) } answers { rows = firstArg() }
        }
    private val dataStore = FakeDataStore()
    private val reader = SavedPlaybackSessionReader(queueDao, songRepository, dataStore)

    private val session =
        mockk<MediaSession>(relaxed = true) {
            every { token } returns mockk { every { packageName } returns APP_PACKAGE }
        }

    /**
     * The unit-test `Bundle` is a stub that forgets what it is given, and the queue id is in one.
     * The id itself still comes from the code under test.
     */
    @BeforeEach
    fun makeExtrasKeepTheQueueId() {
        mockkStatic(SONG_FILE)
        every { any<Song>().toMediaItem(any()) } answers {
            val queueItemId = secondArg<String>()
            val extras = mockk<Bundle>(relaxed = true)
            every { extras.getString(any()) } returns queueItemId
            val item = callOriginal()
            val metadata =
                item.mediaMetadata
                    .buildUpon()
                    .setExtras(extras)
                    .build()
            item.buildUpon().setMediaMetadata(metadata).build()
        }
    }

    @AfterEach
    fun restoreToMediaItem() = unmockkStatic(SONG_FILE)

    private fun song(id: Long) =
        Song(
            id = id,
            title = "Song $id",
            artist = "Artist",
            albumArtist = "Artist",
            album = "Album",
            albumId = 1L,
            duration = 200_000L,
            trackNumber = 1,
            year = 2020,
            dateAdded = 0L,
            contentUri = null,
            albumArtUri = null,
        )

    private fun items(vararg ids: Long) =
        ids.map { MediaItem.Builder().setMediaId(it.toString()).build() }

    private fun TestScope.requestMediaItems(
        callerPackage: String,
        mediaItems: List<MediaItem>,
        startIndex: Int,
    ): Future<MediaSession.MediaItemsWithStartPosition> {
        val callback =
            PlaybackLibrarySessionCallback(
                browseTree = MediaBrowseTree(songRepository, mockk()),
                savedSession = reader,
                savedSessionWriter =
                    SavedPlaybackSessionWriter(
                        SavedQueueStore(queueDao, dataStore),
                        dataStore,
                    ),
                player = mockk(relaxed = true),
                serviceScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            )
        val caller =
            mockk<MediaSession.ControllerInfo> { every { packageName } returns callerPackage }
        return callback.onSetMediaItems(session, caller, mediaItems, startIndex, C.TIME_UNSET)
    }

    private fun TestScope.setMediaItems(
        callerPackage: String,
        mediaItems: List<MediaItem>,
        startIndex: Int,
    ) = requestMediaItems(callerPackage, mediaItems, startIndex).get()

    private fun assertNothingSaved() {
        coVerify(exactly = 0) { queueDao.replaceQueue(any()) }
        assertEquals(0, dataStore.writeCount)
    }

    @Test
    fun `a one-song queue from the app stays one song and is not saved again`() =
        runTest {
            val result = setMediaItems(APP_PACKAGE, items(1929), startIndex = 0)

            assertEquals(listOf("1929"), result.mediaItems.map { it.mediaId })
            assertEquals(0, result.startIndex)
            assertNothingSaved()
        }

    @Test
    fun `a song tapped in Android Auto still plays within its album`() =
        runTest {
            val result = setMediaItems(ANDROID_AUTO_PACKAGE, items(1929), startIndex = 0)

            assertEquals(album.map { "${it.id}" }, result.mediaItems.map { it.mediaId })
            assertEquals(1, result.startIndex)
        }

    @Test
    fun `every song of the expanded album has its own queue id`() =
        runTest {
            val result = setMediaItems(ANDROID_AUTO_PACKAGE, items(1929), startIndex = 0)

            assertEquals(
                6,
                result.mediaItems
                    .mapNotNull { it.queueItemId() }
                    .toSet()
                    .size,
            )
        }

    @Test
    fun `the saved rows are the returned items, in the same order`() =
        runTest {
            val result = setMediaItems(ANDROID_AUTO_PACKAGE, items(1929), startIndex = 0)

            assertEquals(
                result.mediaItems.mapIndexed { position, item ->
                    QueueEntity(item.queueItemId()!!, item.mediaId.toLong(), position)
                },
                rows,
            )
        }

    @Test
    fun `the items are held back until the queue is saved`() =
        runTest {
            val disk = CompletableDeferred<Unit>()
            coEvery { queueDao.replaceQueue(any()) } coAnswers { disk.await() }

            val result = requestMediaItems(ANDROID_AUTO_PACKAGE, items(1929), startIndex = 0)
            assertFalse(result.isDone)

            disk.complete(Unit)
            assertTrue(result.isDone)
            assertEquals(1, dataStore.data.first()[PlaybackStateKeys.QUEUE_INDEX])
        }

    @Test
    fun `a queue that cannot be saved still plays`() =
        runTest {
            coEvery { queueDao.replaceQueue(any()) } throws IOException("disk full")

            val result = setMediaItems(ANDROID_AUTO_PACKAGE, items(1929), startIndex = 0)

            assertEquals(6, result.mediaItems.size)
            assertEquals(1, result.startIndex)
        }

    @Test
    fun `a queue of several songs is passed on and not saved`() =
        runTest {
            val sent = items(886, 1929)

            val result = setMediaItems(ANDROID_AUTO_PACKAGE, sent, startIndex = 1)

            assertEquals(sent, result.mediaItems)
            assertEquals(1, result.startIndex)
            assertNothingSaved()
        }

    @Test
    fun `the saved queue resumes at the start of the tapped song`() =
        runTest {
            // Left by the queue that was playing before.
            dataStore.edit {
                it[PlaybackStateKeys.QUEUE_IDS] = "7"
                it[PlaybackStateKeys.QUEUE_INDEX] = 0
                it[PlaybackStateKeys.POSITION] = 52_108L
            }

            val result = setMediaItems(ANDROID_AUTO_PACKAGE, items(1929), startIndex = 0)

            val saved = reader.read()!!
            assertEquals("1929", saved.mediaItems[saved.startIndex].mediaId)
            assertEquals(0L, saved.startPositionMs)
            assertEquals(
                result.mediaItems.map { it.queueItemId() },
                saved.mediaItems.map { it.queueItemId() },
            )
        }

    private companion object {
        const val SONG_FILE = "com.jpishimwe.syncplayer.model.SongKt"
        const val APP_PACKAGE = "com.jpishimwe.syncplayer"
        const val ANDROID_AUTO_PACKAGE = "com.google.android.projection.gearhead"
    }
}
