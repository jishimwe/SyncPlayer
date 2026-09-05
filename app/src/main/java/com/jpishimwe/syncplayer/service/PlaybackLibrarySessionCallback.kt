package com.jpishimwe.syncplayer.service

import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.jpishimwe.syncplayer.data.SongRepository
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.model.toMediaItem
import com.jpishimwe.syncplayer.util.logD
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.guava.future

/**
 * [PlaybackService]'s [MediaLibrarySession.Callback] -- Android Auto's browse tree, search, and
 * playback resumption. Split out of that file (issue #37): unlike its `Player.Listener`, this
 * callback closes over nothing PlaybackService itself mutates (`searchResults` moves here
 * entirely), so it lifts out cleanly as its own class rather than an anonymous `object`.
 *
 * [player] is passed in rather than read from a `lateinit var` at call time: PlaybackService
 * builds its ExoPlayer before constructing this callback, so the value is already settled by
 * construction -- see the call site in `onCreate()`.
 */
internal class PlaybackLibrarySessionCallback(
    private val browseTree: MediaBrowseTree,
    private val queueDao: QueueDao,
    private val songRepository: SongRepository,
    private val player: Player,
    private val serviceScope: CoroutineScope,
) : MediaLibrarySession.Callback {
    private var searchResults: List<MediaItem> = emptyList()

    // Explicitly accept all connections and expose the full command set so
    // Android Auto's browse UI and hardware buttons both work.
    @OptIn(UnstableApi::class)
    override fun onConnect(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ConnectionResult {
        logD("onConnect: ${controller.packageName}")
        return ConnectionResult
            .AcceptedResultBuilder(session)
            .setAvailableSessionCommands(
                ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS,
            ).build()
    }

    // Called when the car starts up and wants to resume the last session.
    @OptIn(UnstableApi::class)
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        return serviceScope.future {
            val queue = queueDao.getQueue()
            if (queue.isEmpty()) {
                // Nothing to resume — return an empty result
                return@future MediaSession.MediaItemsWithStartPosition(
                    emptyList(),
                    0,
                    0L,
                )
            }
            val songIds = queue.map { it.songId }
            val songs = songRepository.getSongsByIds(songIds).first()
            val songMap = songs.associateBy { it.id }
            val orderedMediaItems =
                queue
                    .sortedBy { it.position }
                    .mapNotNull { entity -> songMap[entity.songId]?.toMediaItem(entity.id) }
            logD("onPlaybackResumption: restoring ${orderedMediaItems.size} items")
            MediaSession.MediaItemsWithStartPosition(orderedMediaItems, 0, 0L)
        }
    }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        // Android Auto home screen asks for isRecent=true to show a "Recently Played" card.
        // Return the last-played song; if nothing has been played, tell Auto to hide the card.
        if (params?.isRecent == true) {
            return serviceScope.future {
                val item = browseTree.getRecentItem()
                if (item == null) {
                    LibraryResult.ofError(LibraryResult.RESULT_ERROR_NOT_SUPPORTED)
                } else {
                    LibraryResult.ofItem(item, params)
                }
            }
        }
        val rootItem =
            MediaItem
                .Builder()
                .setMediaId(MediaBrowseTree.ROOT_ID)
                .setMediaMetadata(
                    androidx.media3.common.MediaMetadata
                        .Builder()
                        .setIsPlayable(false)
                        .setIsBrowsable(true)
                        .setMediaType(
                            androidx.media3.common.MediaMetadata.MEDIA_TYPE_FOLDER_MIXED,
                        ).build(),
                ).build()
        return Futures.immediateFuture(LibraryResult.ofItem(rootItem, params))
    }

    // When Android Auto taps a single song from the browse tree, load the full album so
    // next/prev have something to skip through.
    @OptIn(UnstableApi::class)
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val songId = mediaItems.singleOrNull()?.mediaId?.toLongOrNull()
        if (songId == null) {
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    mediaItems,
                    startIndex,
                    startPositionMs,
                ),
            )
        }
        return serviceScope.future {
            val context = browseTree.getAlbumContext(songId)
            if (context == null) {
                MediaSession.MediaItemsWithStartPosition(
                    mediaItems,
                    startIndex,
                    startPositionMs,
                )
            } else {
                val (items, index) = context
                logD(
                    "onSetMediaItems: expanding song $songId → ${items.size} album tracks, start=$index",
                )
                MediaSession.MediaItemsWithStartPosition(items, index, 0L)
            }
        }
    }

    override fun onGetChildren(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        parentId: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        serviceScope.future {
            val children = browseTree.getChildren(parentId, player)
            logD("onGetChildren($parentId): ${children.size} items")
            LibraryResult.ofItemList(ImmutableList.copyOf(children), params)
        }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        serviceScope.future {
            val allChildren = browseTree.getChildren(MediaBrowseTree.ROOT_ID, player)
            val item = allChildren.find { it.mediaId == mediaId }
            if (item != null) {
                LibraryResult.ofItem(item, null)
            } else {
                LibraryResult.ofError(LibraryResult.RESULT_ERROR_BAD_VALUE)
            }
        }

    override fun onSearch(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<Void>> =
        serviceScope.future {
            searchResults = browseTree.search(query)
            session.notifySearchResultChanged(browser, query, searchResults.size, params)
            LibraryResult.ofVoid(params)
        }

    override fun onGetSearchResult(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        query: String,
        page: Int,
        pageSize: Int,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<ImmutableList<MediaItem>>> =
        Futures.immediateFuture(
            LibraryResult.ofItemList(ImmutableList.copyOf(searchResults), params),
        )
}
