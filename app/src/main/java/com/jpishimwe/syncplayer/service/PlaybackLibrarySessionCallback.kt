package com.jpishimwe.syncplayer.service

import android.os.Bundle
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.session.LibraryResult
import androidx.media3.session.MediaLibraryService.LibraryParams
import androidx.media3.session.MediaLibraryService.MediaLibrarySession
import androidx.media3.session.MediaSession
import androidx.media3.session.MediaSession.ConnectionResult
import androidx.media3.session.SessionCommand
import androidx.media3.session.SessionResult
import com.google.common.collect.ImmutableList
import com.google.common.util.concurrent.Futures
import com.google.common.util.concurrent.ListenableFuture
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionReader
import com.jpishimwe.syncplayer.data.SavedPlaybackSessionWriter
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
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
    private val savedSession: SavedPlaybackSessionReader,
    private val savedSessionWriter: SavedPlaybackSessionWriter,
    private val player: Player,
    private val serviceScope: CoroutineScope,
) : MediaLibrarySession.Callback {
    private var searchResults: List<MediaItem> = emptyList()

    private val widgetCommands =
        WidgetPlaybackCommandHandler(player, savedSession, savedSessionWriter)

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
                ConnectionResult.DEFAULT_SESSION_AND_LIBRARY_COMMANDS
                    .buildUpon()
                    .apply { WidgetPlaybackCommands.sessionCommands().forEach { add(it) } }
                    .build(),
            ).build()
    }

    /**
     * The home-screen widget's transports ([WidgetPlaybackCommands]). Nothing else sends custom
     * commands to this session; the app's own UI drives the player through its `MediaController`.
     */
    @OptIn(UnstableApi::class)
    override fun onCustomCommand(
        session: MediaSession,
        controller: MediaSession.ControllerInfo,
        customCommand: SessionCommand,
        args: Bundle,
    ): ListenableFuture<SessionResult> =
        logged("onCustomCommand") {
            if (widgetCommands.handle(customCommand.customAction)) {
                SessionResult(SessionResult.RESULT_SUCCESS)
            } else {
                SessionResult(SessionResult.RESULT_ERROR_NOT_SUPPORTED)
            }
        }

    /**
     * Resume where the user actually left off, for every surface that can start playback without
     * the app being opened: the car, a Bluetooth or headset play, the system's own
     * playback-resumption notification, and a `MediaController.play()` into an empty timeline --
     * which is how the home-screen widget's play button arrives here
     * (`MediaSessionImpl.handleMediaControllerPlayRequestInternal`).
     *
     * This returned `(items, 0, 0L)` until 2026-09-15, so every one of those surfaces restarted the
     * queue at track 1 from the top no matter what was showing (widget-plan.md, W2). Media3 applies
     * the index and position we return here, so reading the saved ones fixes all of them at once.
     *
     * The 3-arg overload, not the deprecated 2-arg one: when [isForPlayback] is false the caller
     * only wants metadata for the item it would resume -- System UI populating its resumption
     * notification at boot -- so hand back that one item and touch nothing on the player.
     */
    @OptIn(UnstableApi::class)
    override fun onPlaybackResumption(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        isForPlayback: Boolean,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> =
        logged("onPlaybackResumption") {
            val saved =
                savedSession.read()
                    ?: return@logged MediaSession.MediaItemsWithStartPosition(emptyList(), 0, 0L)

            if (!isForPlayback) {
                return@logged MediaSession.MediaItemsWithStartPosition(
                    listOf(saved.mediaItems[saved.startIndex]),
                    0,
                    0L,
                )
            }

            savedSessionWriter.persistRestored(saved)
            // Sanctioned by the callback's contract: "any additional initial setup like setting
            // playback speed, repeat mode or shuffle mode can be done from within this callback".
            player.repeatMode = saved.repeatMode
            player.shuffleModeEnabled = saved.shuffleEnabled
            logD(
                "onPlaybackResumption: ${saved.mediaItems.size} items, " +
                    "index ${saved.startIndex} at ${saved.startPositionMs}ms",
            )
            MediaSession.MediaItemsWithStartPosition(
                saved.mediaItems,
                saved.startIndex,
                saved.startPositionMs,
            )
        }

    override fun onGetLibraryRoot(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        params: LibraryParams?,
    ): ListenableFuture<LibraryResult<MediaItem>> {
        // Android Auto home screen asks for isRecent=true to show a "Recently Played" card.
        // Return the last-played song; if nothing has been played, tell Auto to hide the card.
        if (params?.isRecent == true) {
            return logged("onGetLibraryRoot") {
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
    // next/prev have something to skip through. Never for the app's own controller: its one-song
    // queue (a filtered list, a one-song playlist) is the queue it asked for and has saved to
    // Room, and an expanded one would no longer match those rows on the next restore.
    @OptIn(UnstableApi::class)
    override fun onSetMediaItems(
        mediaSession: MediaSession,
        controller: MediaSession.ControllerInfo,
        mediaItems: List<MediaItem>,
        startIndex: Int,
        startPositionMs: Long,
    ): ListenableFuture<MediaSession.MediaItemsWithStartPosition> {
        val fromThisApp = controller.packageName == mediaSession.token.packageName
        if (fromThisApp) {
            return Futures.immediateFuture(
                MediaSession.MediaItemsWithStartPosition(
                    mediaItems,
                    startIndex,
                    startPositionMs,
                ),
            )
        }
        return logged("onSetMediaItems") {
            val songId = mediaItems.singleOrNull()?.mediaId?.toLongOrNull()
            val context = songId?.let { browseTree.getAlbumContext(it) }
            if (context == null) {
                // Not saved, but it does replace the playlist that was playing (#321).
                saveOrLog { savedSessionWriter.forgetPlaylist() }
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
                // Before the items reach the player: an open app reacts to the new queue at once,
                // and must find its rows already saved (#273).
                saveOrLog { savedSessionWriter.replaceQueue(items, index) }
                MediaSession.MediaItemsWithStartPosition(items, index, 0L)
            }
        }
    }

    /** A queue that cannot be saved (a full disk, for example) must still play. */
    private suspend fun saveOrLog(save: suspend () -> Unit) {
        try {
            save()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logE(LogTag.SESSION, "onSetMediaItems: the new queue was not saved", e)
        }
    }

    /**
     * Media3 turns a failure into an error for the caller, and the car then shows an empty list. So
     * the reason is logged on its way there (#206): the one exception to "do not log and rethrow".
     * Errors too, because a class R8 removed is one. No ids or search text, which can hold names.
     * Nothing may come between the end of [block] and of the future: see `SavedQueueStore.takeOver`.
     */
    private fun <T> logged(
        operation: String,
        block: suspend () -> T,
    ): ListenableFuture<T> =
        serviceScope.future {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Throwable) {
                logE(LogTag.SESSION, "$operation failed", e)
                throw e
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
        logged("onGetChildren") {
            val children = browseTree.getChildren(parentId, player)
            logD("onGetChildren($parentId): ${children.size} items")
            LibraryResult.ofItemList(ImmutableList.copyOf(children), params)
        }

    override fun onGetItem(
        session: MediaLibrarySession,
        browser: MediaSession.ControllerInfo,
        mediaId: String,
    ): ListenableFuture<LibraryResult<MediaItem>> =
        logged("onGetItem") {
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
        logged("onSearch") {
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
