package com.jpishimwe.syncplayer.data

import androidx.media3.common.C
import androidx.media3.session.MediaController
import androidx.media3.session.MediaSession
import com.jpishimwe.syncplayer.service.MediaBrowseTree
import com.jpishimwe.syncplayer.service.PlaybackLibrarySessionCallback
import com.jpishimwe.syncplayer.ui.player.PlayerViewModel
import io.mockk.coEvery
import io.mockk.every
import io.mockk.mockk
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent

/** What the playlist rows are given. */
internal fun PlayerViewModel.mark() = uiState.value.currentPlaylistId

/** A new activity: a view model on [repository], which reaches the player through [connect]. */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.openOn(
    repository: PlayerRepositoryImpl,
    connect: suspend () -> MediaController,
): PlayerViewModel {
    val connecting =
        object : PlayerRepository by repository {
            override suspend fun initialize() = repository.connectWith(connect)
        }
    val app = PlayerViewModel(connecting, mockk(relaxed = true))
    backgroundScope.launch { app.uiState.collect {} }
    runCurrent()
    return app
}

/**
 * One song tapped in the car. It is part of [album], or the library does not have it if that is
 * null. The player gets the queue in the step that completes the callback, as Media3 does it.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal fun TestScope.tapInAndroidAuto(
    queue: FakeQueue,
    album: List<Int>?,
) {
    val items = album?.map(queue::mediaItem)
    val session =
        mockk<MediaSession> {
            every { token } returns mockk { every { packageName } returns "app" }
        }
    val auto = mockk<MediaSession.ControllerInfo> { every { packageName } returns "auto" }
    val tree = mockk<MediaBrowseTree>()
    coEvery { tree.getAlbumContext(any()) } returns items?.let { it to 0 }
    val writer = SavedPlaybackSessionWriter(queue.savedQueue, queue.dataStore)
    val result =
        PlaybackLibrarySessionCallback(tree, mockk(), writer, mockk(), backgroundScope)
            .onSetMediaItems(session, auto, listOf(queue.mediaItem(8)), 0, C.TIME_UNSET)
    result.addListener(
        { result.get().run { queue.controller.setMediaItems(mediaItems, startIndex, 0L) } },
        Runnable::run,
    )
    runCurrent()
}
