package com.jpishimwe.syncplayer.service

import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.session.MediaSession
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * [PlaybackLibrarySessionCallback.onSetMediaItems] expands a lone song into its album for Android
 * Auto, which sends the tapped song and nothing else. The app's own queue must come back untouched:
 * `PlayerRepositoryImpl` has already written that queue to Room, so an expanded one no longer
 * matches it, and the next launch drops the saved track and position.
 */
@OptIn(ExperimentalCoroutinesApi::class)
class SetMediaItemsExpansionTest {
    private val browseTree = mockk<MediaBrowseTree>()
    private val session =
        mockk<MediaSession>(relaxed = true) {
            every { token } returns mockk { every { packageName } returns APP_PACKAGE }
        }

    private fun items(vararg ids: Long) =
        ids.map { MediaItem.Builder().setMediaId(it.toString()).build() }

    private fun TestScope.setMediaItems(
        callerPackage: String,
        mediaItems: List<MediaItem>,
        startIndex: Int,
    ): MediaSession.MediaItemsWithStartPosition {
        // The ids seen on the tablet: song 1929 is the second track of a six-track album.
        coEvery { browseTree.getAlbumContext(1929L) } returns
            Pair(items(886, 1929, 841, 1723, 1271, 1453), 1)
        val callback =
            PlaybackLibrarySessionCallback(
                browseTree = browseTree,
                savedSession = mockk(),
                player = mockk(relaxed = true),
                serviceScope = CoroutineScope(UnconfinedTestDispatcher(testScheduler)),
            )
        val caller =
            mockk<MediaSession.ControllerInfo> { every { packageName } returns callerPackage }
        return callback.onSetMediaItems(session, caller, mediaItems, startIndex, C.TIME_UNSET).get()
    }

    @Test
    fun `a one-song queue from the app stays one song`() =
        runTest {
            val result = setMediaItems(APP_PACKAGE, items(1929), startIndex = 0)

            assertEquals(listOf("1929"), result.mediaItems.map { it.mediaId })
            assertEquals(0, result.startIndex)
        }

    @Test
    fun `a song tapped in Android Auto still plays within its album`() =
        runTest {
            val result = setMediaItems(ANDROID_AUTO_PACKAGE, items(1929), startIndex = 0)

            assertEquals(6, result.mediaItems.size)
            assertEquals(1, result.startIndex)
        }

    private companion object {
        const val APP_PACKAGE = "com.jpishimwe.syncplayer"
        const val ANDROID_AUTO_PACKAGE = "com.google.android.projection.gearhead"
    }
}
