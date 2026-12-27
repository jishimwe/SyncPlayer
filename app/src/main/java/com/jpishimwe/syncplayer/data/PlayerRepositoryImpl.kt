package com.jpishimwe.syncplayer.data

import android.content.ComponentName
import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Timeline
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.model.QueueItem
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.queueItemId
import com.jpishimwe.syncplayer.model.toMediaItem
import com.jpishimwe.syncplayer.model.toSong
import com.jpishimwe.syncplayer.service.PlaybackService
import com.jpishimwe.syncplayer.ui.player.PlaybackState
import com.jpishimwe.syncplayer.ui.player.PlayerUiState
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.guava.await
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.UUID
import javax.inject.Inject

class PlayerRepositoryImpl
    @Inject
    constructor(
        @param:ApplicationContext private val context: Context,
        private val queueDao: QueueDao,
        private val songRepository: SongRepository,
        private val dataStore: DataStore<Preferences>,
        private val shuffleDealer: ShuffleDealer = ShuffleDealer(),
    ) : PlayerRepository {
        private companion object {
            // Defined in PlaybackStateKeys (SavedPlaybackSession.kt) rather than here: the widget
            // and Android Auto restore paths read the same keys without a MediaController, and two
            // copies of the strings is how those paths drift out of step with this one.
            val PREF_QUEUE_INDEX = PlaybackStateKeys.QUEUE_INDEX
            val PREF_QUEUE_IDS = PlaybackStateKeys.QUEUE_IDS
            val PREF_POSITION = PlaybackStateKeys.POSITION
            val PREF_REPEAT_MODE = PlaybackStateKeys.REPEAT_MODE
            val PREF_SHUFFLE = PlaybackStateKeys.SHUFFLE

            // The 500ms position-update loop only persists the playback position every
            // this-many ticks (10 * 500ms = 5s), instead of on every tick (#90 / PERF-A7).
            const val POSITION_PERSIST_INTERVAL_TICKS = 10
        }

        private val _playbackState = MutableStateFlow(PlayerUiState())
        override val playbackState: StateFlow<PlayerUiState> = _playbackState.asStateFlow()

        private var mediaController: MediaController? = null

        private var currentSongJob: Job? = null

        private val playerListener =
            object : Player.Listener {
                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    _playbackState.update {
                        it.copy(
                            playbackState =
                                if (isPlaying) PlaybackState.PLAYING else PlaybackState.PAUSED,
                            // A successful start clears a stale error; a pause leaves it in place.
                            playbackError = if (isPlaying) null else it.playbackError,
                        )
                    }
                    persistCurrentState()
                    if (isPlaying) {
                        startPositionUpdates()
                    } else {
                        stopPositionUpdates()
                    }
                }

                override fun onMediaItemTransition(
                    mediaItem: MediaItem?,
                    reason: Int,
                ) {
                    // Set a placeholder immediately so the UI isn't blank.
                    _playbackState.update {
                        it.copy(
                            currentSong = mediaItem?.toSong(),
                            currentQueueIndex = mediaController?.currentMediaItemIndex ?: -1,
                            // A new track is a fresh start -- drop the previous track's error.
                            playbackError = null,
                        )
                    }
                    // PLAYLIST_CHANGED is the one reason that means the queue's *contents*
                    // actually changed (playSongs()'s clear+add, or removeFromQueue() taking out
                    // the item that was playing) -- every other reason (AUTO, SEEK, REPEAT) is an
                    // ordinary move within the same, unchanged queue (#128 / A10). This is safe to
                    // gate on queueChanged alone because every queue-mutating method (addToQueue,
                    // addSongsToQueue, playNext, insertIntoQueue, removeFromQueue, reorderQueue,
                    // clearQueue) now persists the queue ids itself right after mutating -- this
                    // path no longer needs to lazily heal a mutation on the next transition.
                    val queueChanged =
                        reason == Player.MEDIA_ITEM_TRANSITION_REASON_PLAYLIST_CHANGED
                    persistCurrentState(includeQueueIds = queueChanged)
                    bindCurrentSong(mediaItem)
                    if (queueChanged) {
                        // The queue itself changed -- rebuild the full list.
                        syncQueueState()
                    } else {
                        // currentQueueIndex was already refreshed above; only the neighbour slots
                        // (which skip a shuffled/repeated queue lands on) can have moved, so the
                        // #108 fast path is enough -- no need for syncQueueState()'s
                        // whole-timeline toSong() walk on every ordinary track change.
                        syncNeighbourIndices()
                    }
                }

                override fun onPlaybackStateChanged(playbackState: Int) {
                    _playbackState.update {
                        it.copy(
                            playbackState =
                                when (playbackState) {
                                    Player.STATE_BUFFERING -> PlaybackState.BUFFERING
                                    Player.STATE_IDLE -> PlaybackState.IDLE
                                    Player.STATE_ENDED -> PlaybackState.ENDED
                                    Player.STATE_READY -> PlaybackState.READY
                                    else -> _playbackState.value.playbackState
                                },
                            duration = mediaController?.duration?.coerceAtLeast(0L) ?: 0L,
                        )
                    }
                }

                override fun onPlayerError(error: PlaybackException) {
                    _playbackState.update {
                        it.copy(
                            playbackState = PlaybackState.ERROR,
                            playbackError = playbackErrorFor(error.errorCode),
                        )
                    }
                }

                override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
                    _playbackState.update {
                        it.copy(
                            isShuffleEnabled = shuffleModeEnabled,
                        )
                    }
                    // Shuffle changes which slot a skip lands on without changing the queue.
                    syncNeighbourIndices()
                    persistCurrentState()
                }

                override fun onTimelineChanged(
                    timeline: Timeline,
                    reason: Int,
                ) {
                    // A new shuffle order reaches the controller as a timeline change and nothing
                    // else, so without this the NEXT band and count kept the previous order's
                    // answer until the next track change (#164).
                    syncNeighbourIndices()
                }

                // A song tapped in Android Auto replaces the queue from outside. When it is the song
                // already playing, Media3 reports no transition: two items that differ only in their
                // extras, where the queue id is, are equal to it. One comparison finds that case,
                // so an ordinary timeline change still costs no walk over the queue (#273).
                override fun onEvents(
                    player: Player,
                    events: Player.Events,
                ) {
                    val transitioned = events.contains(Player.EVENT_MEDIA_ITEM_TRANSITION)
                    if (events.contains(Player.EVENT_TIMELINE_CHANGED) && !transitioned) {
                        val shown = _playbackState.value.run { queue.getOrNull(currentQueueIndex) }
                        val currentId = player.currentMediaItem?.queueSlotId()
                        if (currentId != null && currentId != shown?.id) syncQueueState()
                    }
                }

                override fun onRepeatModeChanged(repeatMode: Int) {
                    _playbackState.update {
                        it.copy(
                            repeatMode =
                                when (repeatMode) {
                                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                                    Player.REPEAT_MODE_OFF -> RepeatMode.OFF
                                    else -> _playbackState.value.repeatMode
                                },
                        )
                    }
                    // REPEAT_ALL makes the last slot's next the first one, and back again.
                    syncNeighbourIndices()
                    persistCurrentState()
                }
            }

        // Replaces the placeholder `currentSong` with the live Room row, so that playCount and rating
        // are always up to date.
        private fun bindCurrentSong(mediaItem: MediaItem?) {
            currentSongJob?.cancel()
            val songId = mediaItem?.mediaId?.toLongOrNull()
            currentSongJob =
                if (songId != null) {
                    repositoryScope.launch {
                        songRepository.getSongById(songId).collect { song ->
                            _playbackState.update { state ->
                                if (state.currentSong?.id == songId) {
                                    state.copy(currentSong = song)
                                } else {
                                    state
                                }
                            }
                        }
                    }
                } else {
                    null
                }
        }

        // A var, not a val: release() cancels this scope's Job, and a cancelled Job can never
        // launch again, so a later initialize() (this @Singleton reused by a new Activity, #134 /
        // G4) must rebuild a fresh one rather than resurrect the cancelled one.
        private var repositoryScope = newRepositoryScope()

        private fun newRepositoryScope() = CoroutineScope(SupervisorJob() + Dispatchers.Main)

        // includeQueueIds is false only from onMediaItemTransition's non-PLAYLIST_CHANGED path
        // (#128 / A10): a plain track change doesn't touch the queue, so the ~1,376-element
        // mediaId join is skipped and the previously-persisted PREF_QUEUE_IDS value is left as is.
        private fun persistCurrentState(includeQueueIds: Boolean = true) {
            val controller = mediaController ?: return
            val queueIds =
                if (includeQueueIds) {
                    (0 until controller.mediaItemCount)
                        .joinToString(",") { controller.getMediaItemAt(it).mediaId }
                } else {
                    null
                }
            val queueIndex = controller.currentMediaItemIndex
            val position = controller.currentPosition
            val repeatModeOrdinal =
                when (controller.repeatMode) {
                    Player.REPEAT_MODE_ALL -> RepeatMode.ALL.ordinal
                    Player.REPEAT_MODE_ONE -> RepeatMode.ONE.ordinal
                    else -> RepeatMode.OFF.ordinal
                }
            val shuffle = controller.shuffleModeEnabled
            repositoryScope.launch {
                dataStore.edit { prefs ->
                    if (queueIds != null) {
                        prefs[PREF_QUEUE_IDS] = queueIds
                    }
                    prefs[PREF_QUEUE_INDEX] = queueIndex
                    prefs[PREF_POSITION] = position
                    prefs[PREF_REPEAT_MODE] = repeatModeOrdinal
                    prefs[PREF_SHUFFLE] = shuffle
                }
            }
        }

        // Position-only write: no queue ids/index/repeat/shuffle, since those don't change on a
        // tick and are already persisted by persistCurrentState() from the listener callbacks
        // whenever they actually change (#90 / PERF-A7).
        private fun persistPosition() {
            val controller = mediaController ?: return
            val position = controller.currentPosition
            repositoryScope.launch {
                dataStore.edit { prefs -> prefs[PREF_POSITION] = position }
            }
        }

        private var positionUpdateJob: Job? = null

        private fun startPositionUpdates() {
            positionUpdateJob?.cancel()
            positionUpdateJob =
                repositoryScope.launch {
                    var ticksSinceLastPositionPersist = 0
                    while (isActive && mediaController?.isPlaying == true) {
                        delay(500)
                        _playbackState.value.currentSong?.let {
                            _playbackState.update {
                                it.copy(
                                    currentPosition = mediaController?.currentPosition ?: 0L,
                                    duration =
                                        mediaController?.duration ?: 0L,
                                )
                            }
                        }
                        // Coarse cadence -- ~5s -- instead of a DataStore write on every 500ms
                        // tick. Pause and track-change are covered separately, by the
                        // persistCurrentState() calls in onIsPlayingChanged/onMediaItemTransition.
                        ticksSinceLastPositionPersist++
                        if (ticksSinceLastPositionPersist >= POSITION_PERSIST_INTERVAL_TICKS) {
                            ticksSinceLastPositionPersist = 0
                            persistPosition()
                        }
                    }
                }
        }

        private fun stopPositionUpdates() {
            positionUpdateJob?.cancel()
            positionUpdateJob = null
        }

        override suspend fun initialize() {
            val sessionToken =
                SessionToken(
                    context,
                    ComponentName(
                        context,
                        PlaybackService::class.java,
                    ),
                )

            onControllerConnected(
                MediaController
                    .Builder(context, sessionToken)
                    .buildAsync()
                    .await(),
            )
        }

        /**
         * A service that already holds a queue is the truth -- playback started from the widget,
         * the notification or a headset with no UI alive, or outlived the last Activity -- so its
         * state is adopted and nothing is seeked. Only an empty one is restored from disk (#165).
         */
        internal suspend fun onControllerConnected(controller: MediaController) {
            // release() cancels repositoryScope; a reused singleton needs a fresh one before
            // anything below launches into it.
            if (!repositoryScope.isActive) {
                repositoryScope = newRepositoryScope()
            }
            mediaController = controller
            controller.addListener(playerListener)

            if (controller.mediaItemCount > 0) {
                adoptLiveSession(controller)
            } else {
                restoreQueue()
                restorePlayerState()
            }

            // Published here because no callback will: a listener added after connecting gets no
            // initial state, and the position tick only runs while playing (a paused restore read
            // 0:00).
            _playbackState.update {
                it.copy(
                    currentSong = it.currentSong ?: controller.currentMediaItem?.toSong(),
                    currentPosition = controller.currentPosition.coerceAtLeast(0L),
                    duration = controller.duration.coerceAtLeast(0L),
                    isSessionReady = true,
                )
            }
        }

        private fun adoptLiveSession(controller: MediaController) {
            // A singleton reused by a new Activity may still hold an order dealt for the old one.
            dealtOrder = null
            val mediaItem = controller.currentMediaItem
            val error = controller.playerError
            _playbackState.update {
                it.copy(
                    currentSong = mediaItem?.toSong(),
                    playbackState =
                        when {
                            error != null -> PlaybackState.ERROR
                            controller.isPlaying -> PlaybackState.PLAYING
                            controller.playbackState == Player.STATE_BUFFERING ->
                                PlaybackState.BUFFERING
                            controller.playbackState == Player.STATE_ENDED -> PlaybackState.ENDED
                            controller.playbackState == Player.STATE_IDLE -> PlaybackState.IDLE
                            else -> PlaybackState.PAUSED
                        },
                    playbackError = error?.let { e -> playbackErrorFor(e.errorCode) },
                    isShuffleEnabled = controller.shuffleModeEnabled,
                    repeatMode =
                        when (controller.repeatMode) {
                            Player.REPEAT_MODE_ALL -> RepeatMode.ALL
                            Player.REPEAT_MODE_ONE -> RepeatMode.ONE
                            else -> RepeatMode.OFF
                        },
                )
            }
            bindCurrentSong(mediaItem)
            syncQueueState()
            if (controller.isPlaying) startPositionUpdates()
        }

        // #134 / G4: nothing used to release the MediaController or cancel repositoryScope, so
        // the 500ms position tick outlived the Activity for the life of the process. (#131 later
        // moved play counting off this tick entirely, onto the service's PlayCountTracker -- see
        // its KDoc -- so that count no longer depends on this release() ever running.) Called from
        // PlayerViewModel.onCleared(); idempotent and safe even if initialize() never ran, since
        // every step is a null-safe no-op on a repository that was never (or already) initialized.
        override fun release() {
            stopPositionUpdates()
            currentSongJob?.cancel()
            currentSongJob = null
            mediaController?.removeListener(playerListener)
            mediaController?.release()
            mediaController = null
            repositoryScope.cancel()
            _playbackState.update { it.copy(isSessionReady = false) }
        }

        override fun play() {
            mediaController?.play()
        }

        override fun pause() {
            mediaController?.pause()
        }

        override fun skipToNext() {
            skipRecoveringFromError { seekToNext() }
        }

        override fun skipToPrevious() {
            skipRecoveringFromError { seekToPrevious() }
        }

        /**
         * A skip is the way off a track that will not open, and for a local player a file deleted
         * underneath the library is the ordinary case rather than an edge one.
         *
         * ExoPlayer drops to `STATE_IDLE` on a [PlaybackException] and keeps the timeline, so the
         * seek lands on the neighbouring item but nothing loads until the player is prepared
         * again. Skipping off a failed track without this re-prepare moves the queue and leaves
         * the transport dead, which reads as a broken button rather than a broken file.
         */
        private fun skipRecoveringFromError(seek: MediaController.() -> Unit) {
            val controller = mediaController ?: return
            val hadError = controller.playerError != null
            controller.seek()
            if (hadError) controller.prepare()
        }

        override fun seekTo(positionMs: Long) {
            mediaController?.seekTo(positionMs)
            _playbackState.update { it.copy(currentPosition = positionMs) }
        }

        override suspend fun playSongs(
            songs: List<Song>,
            startIndex: Int,
        ) {
            val queueIds = songs.map { UUID.randomUUID().toString() }
            if (mediaController?.shuffleModeEnabled == true) {
                dealtOrder = PlayOrder(shuffleDealer.deal(songs.size, startIndex))
            }
            // One replace that lands on startIndex, not clear + add + seek: the service's
            // ShuffleReshuffler deals its current-first order on the queue-replacing transition,
            // and with clear + add that transition landed on item 0, before the seek (#164).
            mediaController?.setMediaItems(
                songs.mapIndexed { i, song -> song.toMediaItem(queueIds[i]) },
                startIndex,
                C.TIME_UNSET,
            )
            mediaController?.prepare()
            mediaController?.play()
            _playbackState.update {
                it.copy(
                    queue = songs.mapIndexed { i, song -> QueueItem(song, i, queueIds[i]) },
                    currentSong = songs[startIndex],
                    currentQueueIndex = startIndex,
                    playbackError = null,
                )
            }

            replaceQueueRows(
                songs.mapIndexed { i, song -> QueueEntity(queueIds[i], song.id, i) },
            )
        }

        override suspend fun addToQueue(song: Song) {
            val queueId = UUID.randomUUID().toString()
            mediaController?.addMediaItem(song.toMediaItem(queueId))
            queueDao.addToQueue(QueueEntity(queueId, song.id, queueDao.getQueue().size))
            persistCurrentState()
            syncQueueState()
        }

        // One batched controller call + one Room insert + one syncQueueState(), instead of the
        // per-song addToQueue() fan-out that read the whole queue back and re-synced on every track.
        override suspend fun addSongsToQueue(songs: List<Song>) {
            if (songs.isEmpty()) return
            val basePosition = queueDao.getQueue().size
            val queueIds = songs.map { UUID.randomUUID().toString() }
            mediaController?.addMediaItems(
                songs.mapIndexed { i, song -> song.toMediaItem(queueIds[i]) },
            )
            queueDao.insertList(
                songs.mapIndexed { i, song -> QueueEntity(queueIds[i], song.id, basePosition + i) },
            )
            persistCurrentState()
            syncQueueState()
        }

        override suspend fun playNext(song: Song) {
            val queueId = UUID.randomUUID().toString()
            mediaController?.addMediaItem(
                mediaController?.currentMediaItemIndex?.plus(1) ?: 0,
                song.toMediaItem(queueId),
            )

            val currentQueueItemId = mediaController?.currentMediaItem?.queueItemId()
            val queue = queueDao.getQueue()
            val currentPosition = queue.find { it.id == currentQueueItemId }?.position ?: 0

            insertQueueRowAt(queue, currentPosition + 1, queueId, song.id)
            persistCurrentState()
            syncQueueState()
        }

        override suspend fun insertIntoQueue(
            song: Song,
            index: Int,
        ) {
            val controller = mediaController ?: return
            val queueId = UUID.randomUUID().toString()
            val mediaIndex = index.coerceIn(0, controller.mediaItemCount)
            controller.addMediaItem(mediaIndex, song.toMediaItem(queueId))

            val queue = queueDao.getQueue()
            val position = index.coerceIn(0, queue.size)

            insertQueueRowAt(queue, position, queueId, song.id)
            persistCurrentState()
            syncQueueState()
        }

        override suspend fun removeFromQueue(queueItemId: String) {
            removeFromQueue(setOf(queueItemId))
        }

        // One read, one write and one re-sync however many slots go: a call per slot rewrote the
        // whole table each time, which took minutes on a long queue (#239).
        //
        // Removing the currently-playing item also fires onMediaItemTransition with
        // PLAYLIST_CHANGED (the item Media3 auto-advances to becomes current), which persists the
        // queue ids again on top of this call. Both calls recompute from the controller's
        // then-current state and go through the same persistCurrentState() -> repositoryScope
        // dataStore.edit path, so the pair is at worst a redundant write, never a stale one.
        override suspend fun removeFromQueue(queueItemIds: Set<String>) {
            val queue = queueDao.getQueue()
            // Slots are looked up after the query: the controller can move on while it runs.
            val controller = mediaController ?: return
            val savedIds = queue.mapTo(HashSet()) { it.id }
            val removed =
                (0 until controller.mediaItemCount)
                    .mapNotNull { index ->
                        controller
                            .getMediaItemAt(index)
                            .queueItemId()
                            ?.takeIf { it in queueItemIds && it in savedIds }
                            ?.let { index to it }
                    }.toMap()
            if (removed.isEmpty()) return

            controller.removeSlots(removed.keys)

            val removedIds = removed.values.toHashSet()
            replaceQueueRows(
                queue
                    .filterNot { it.id in removedIds }
                    .mapIndexed { position, row -> row.copy(position = position) },
            )
            persistCurrentState()
            syncQueueState()
        }

        /**
         * Removes the items at [indices], with one controller call per run of neighbours: each call
         * makes a new timeline on both sides of the session.
         *
         * The playing item goes last, on its own, so that playback moves at most once, and never
         * onto an item that is about to go.
         */
        private fun Player.removeSlots(indices: Set<Int>) {
            val current = currentMediaItemIndex
            val runs = mutableListOf<IntRange>()
            indices.filter { it != current }.sorted().forEach { index ->
                val run = runs.lastOrNull()
                if (run != null && run.last == index - 1) {
                    runs[runs.lastIndex] = run.first..index
                } else {
                    runs.add(index..index)
                }
            }
            // From the end, so that the earlier runs keep their indices.
            runs.asReversed().forEach { removeMediaItems(it.first, it.last + 1) }
            if (current in indices) removeMediaItem(current - indices.count { it < current })
        }

        /**
         * Reorders an item within the playback queue and synchronizes the change with the media controller
         * and the local database.
         *
         * @param queueItemId The unique identifier of the queue slot to be moved (see [QueueItem.id]),
         *   not the song it holds -- distinguishes duplicate copies of the same track.
         * @param newPosition The target index in the queue where the item should be placed.
         */
        override suspend fun reorderQueue(
            queueItemId: String,
            newPosition: Int,
        ) {
            val mediaIndex = mediaIndexForQueueItem(queueItemId)
            if (mediaIndex < 0) return

            mediaController?.moveMediaItem(mediaIndex, newPosition)

            val queue = queueDao.getQueue()
            queue.find { it.id == queueItemId }?.let { entity ->
                val oldPosition = entity.position
                if (oldPosition == newPosition) return
                if (oldPosition > newPosition) {
                    moveUp(queue, oldPosition, newPosition)
                } else {
                    moveDown(queue, oldPosition, newPosition)
                }
                entity.position = newPosition
                replaceQueueRows(queue)
            }
            persistCurrentState()
            syncQueueState()
        }

        override fun seekToQueueItem(index: Int) {
            mediaController?.seekToDefaultPosition(index)
            mediaController?.play()
        }

        /**
         * The controller-side index of the queue item tagged [queueItemId] (see [QueueItem.id]),
         * or -1 if it's not currently loaded -- the MediaItem scan behind reorderQueue().
         */
        private fun mediaIndexForQueueItem(queueItemId: String): Int =
            (0 until (mediaController?.mediaItemCount ?: 0)).find {
                mediaController?.getMediaItemAt(it)?.queueItemId() == queueItemId
            } ?: -1

        /**
         * Persists [queue] as the whole queue table. Room has no upsert-by-position batch op, so
         * every position-shifting mutation (insert, remove, reorder) rewrites the table wholesale
         * rather than patching individual rows.
         */
        private suspend fun replaceQueueRows(queue: List<QueueEntity>) {
            queueDao.replaceQueue(queue)
        }

        /**
         * Shifts every row in [queue] at or after [position] down by one slot and persists the
         * whole table with [songId] as a new row at [position] under [queueId], in one replacement
         * -- the shared arithmetic behind playNext() and insertIntoQueue(), which only differ in
         * how they arrive at [position].
         */
        private suspend fun insertQueueRowAt(
            queue: List<QueueEntity>,
            position: Int,
            queueId: String,
            songId: Long,
        ) {
            queue.filter { it.position >= position }.forEach { it.position++ }
            replaceQueueRows(queue + QueueEntity(queueId, songId, position))
        }

        fun moveUp(
            queue: List<QueueEntity>,
            oldPosition: Int,
            newPosition: Int,
        ) {
            queue.filter { it.position in newPosition until oldPosition }.forEach {
                it.position++
            }
        }

        fun moveDown(
            queue: List<QueueEntity>,
            oldPosition: Int,
            newPosition: Int,
        ) {
            queue.filter { it.position in oldPosition until newPosition }.forEach {
                it.position--
            }
        }

        override fun toggleShuffle() {
            mediaController?.let { setShuffle(!it.shuffleModeEnabled) }
        }

        override fun setShuffle(enabled: Boolean) {
            val controller = mediaController ?: return
            if (enabled && !controller.shuffleModeEnabled && controller.mediaItemCount > 0) {
                dealtOrder =
                    PlayOrder(
                        shuffleDealer.deal(
                            controller.mediaItemCount,
                            controller.currentMediaItemIndex,
                        ),
                    )
            }
            controller.shuffleModeEnabled = enabled
        }

        override fun toggleRepeat() {
            val repeatMode = mediaController?.repeatMode ?: Player.REPEAT_MODE_OFF
            mediaController?.setRepeatMode(
                when (repeatMode) {
                    Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
                    Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
                    Player.REPEAT_MODE_ONE -> Player.REPEAT_MODE_OFF
                    else -> Player.REPEAT_MODE_OFF
                },
            )
        }

        private suspend fun restorePlayerState() {
            val prefs = dataStore.data.first()
            val savedIndex = prefs[PREF_QUEUE_INDEX] ?: return
            if (savedIndex < 0) return
            val savedIdsStr = prefs[PREF_QUEUE_IDS] ?: return
            if (savedIdsStr.isEmpty()) return
            val savedIds = savedIdsStr.split(",").mapNotNull { it.toLongOrNull() }
            val roomIds = queueDao.getQueue().sortedBy { it.position }.map { it.songId }
            if (savedIds != roomIds) return
            val positionMs = prefs[PREF_POSITION] ?: 0L
            val repeatModeOrdinal = prefs[PREF_REPEAT_MODE] ?: RepeatMode.OFF.ordinal
            val shuffleEnabled = prefs[PREF_SHUFFLE] ?: false
            val repeatMode = RepeatMode.entries.getOrElse(repeatModeOrdinal) { RepeatMode.OFF }
            restoreSavedState(savedIndex, positionMs, repeatMode, shuffleEnabled)
        }

        private suspend fun restoreQueue() {
            if ((mediaController?.mediaItemCount ?: 0) > 0) return // service alive — don't clobber
            val queue = queueDao.getQueue().sortedBy { it.position }
            val songIdList = queue.map { it.songId }

            val songsFlow = songRepository.getSongsByIds(songIdList)
            val songsById = songsFlow.first().associateBy { it.id }

            // Walk the queue rows (not the deduped song list) so two rows sharing a songId --
            // a duplicate track -- restore as two MediaItems, each stamped with its own row's id.
            val mediaItems =
                queue.mapNotNull { entity ->
                    songsById[entity.songId]?.toMediaItem(entity.id)
                }

            mediaController?.clearMediaItems()
            mediaController?.addMediaItems(mediaItems)
            mediaController?.prepare()
            mediaController?.seekToDefaultPosition(0)
        }

        override suspend fun restoreSavedState(
            queueIndex: Int,
            positionMs: Long,
            repeatMode: RepeatMode,
            shuffleEnabled: Boolean,
        ) {
            val controller = mediaController ?: return
            controller.repeatMode =
                when (repeatMode) {
                    RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                    RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                    RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                }
            if (queueIndex in 0 until controller.mediaItemCount) {
                controller.seekTo(queueIndex, positionMs)
            }
            // After the seek: turning shuffle on deals the service's current-first order (#164),
            // and it must be dealt from the restored track, not from wherever the queue loaded.
            setShuffle(shuffleEnabled)
        }

        override suspend fun clearQueue() {
            val controller = mediaController ?: return
            val currentIndex = controller.currentMediaItemIndex

            // Remove items after the current song (in reverse to keep indices stable)
            for (i in controller.mediaItemCount - 1 downTo currentIndex + 1) {
                controller.removeMediaItem(i)
            }

            queueDao.clearUpcoming(currentIndex)
            persistCurrentState()
            syncQueueState()
        }

        /** See [pendingOrder]. Main thread only, like every controller call here. */
        private var dealtOrder: PlayOrder? = null

        private fun syncQueueState() {
            val controller = mediaController ?: return
            val items =
                (0 until controller.mediaItemCount).mapNotNull { index ->
                    val mediaItem = controller.getMediaItemAt(index)
                    mediaItem.toSong()?.let { QueueItem(it, index, mediaItem.queueSlotId()) }
                }

            val (nextIndex, previousIndex) = controller.neighbourIndices()
            _playbackState.update {
                it.copy(
                    queue = items,
                    currentQueueIndex = controller.currentMediaItemIndex,
                    nextQueueIndex = nextIndex,
                    previousQueueIndex = previousIndex,
                    upNextCount = controller.upNextCount(),
                )
            }
        }

        /**
         * The id the queue list knows this item by. Falls back to the (stable, but
         * song-id-collision-prone) mediaId only for MediaItems that never went through
         * Song.toMediaItem() -- e.g. a queue of several songs sent by another app. Either way the id
         * is read, never regenerated, so an unchanged queue rebuilds into an equal PlayerUiState
         * (QUE-01).
         */
        private fun MediaItem.queueSlotId(): String = queueItemId() ?: mediaId

        /**
         * Refresh only the neighbour slots.
         *
         * Shuffle and repeat change which item a skip lands on without changing the queue or the
         * current index, so their callbacks cannot go through [syncQueueState] -- rebuilding the
         * whole list to move two ints would be waste, and an unchanged list produces an equal
         * [PlayerUiState] that the StateFlow drops anyway.
         */
        private fun syncNeighbourIndices() {
            val controller = mediaController ?: return
            val (nextIndex, previousIndex) = controller.neighbourIndices()
            _playbackState.update {
                it.copy(
                    nextQueueIndex = nextIndex,
                    previousQueueIndex = previousIndex,
                    upNextCount = controller.upNextCount(),
                )
            }
        }

        /**
         * The slots a skip would actually land on, as `next to previous`.
         *
         * Not `currentMediaItemIndex +/- 1`. [syncQueueState] builds the queue in **timeline**
         * order, and Media3 shuffle reorders auto-advance without touching the timeline, so index
         * arithmetic names the wrong track whenever shuffle is on -- which is what made
         * `NowPlayingUpNextStrip` announce the wrong song. `getNextMediaItemIndex` honours the
         * shuffle order, and maps `REPEAT_MODE_ONE` to `OFF` for navigation, so it is exactly the
         * item a next-press moves to. Both are `C.INDEX_UNSET` (-1) where there is no such item.
         */
        private fun Player.neighbourIndices(): Pair<Int, Int> {
            val order = pendingOrder() ?: return nextMediaItemIndex to previousMediaItemIndex
            val repeat = navigationRepeatMode()
            return order.next(currentMediaItemIndex, repeat) to
                order.previous(currentMediaItemIndex, repeat)
        }

        /**
         * The order this repository dealt ([ShuffleDealer]) while the service's copy of it is still
         * in flight, or null once the controller's own timeline can be trusted.
         *
         * The controller answers a queue replacement or a shuffle toggle at once from a masking
         * timeline -- identity order, or the previous order -- and the service's dealt order
         * arrives ~300ms later (#164). It has arrived when the timeline's shuffled order starts at
         * the current track *and* agrees with ours on the track after it -- the start alone is not
         * enough, since after a toggle the placeholder keeps the previous order, which also began
         * at this track. Dropped too if shuffle went off, the queue changed size, or playback moved
         * off the order's first track (the service then deals its own).
         */
        private fun Player.pendingOrder(): PlayOrder? {
            val order = dealtOrder ?: return null
            val timeline = currentTimeline
            val current = currentMediaItemIndex
            val arrived =
                !timeline.isEmpty &&
                    timeline.getFirstWindowIndex(true) == current &&
                    timeline.getNextWindowIndex(current, Player.REPEAT_MODE_OFF, true) ==
                    order.next(current, Player.REPEAT_MODE_OFF)
            val stale =
                !shuffleModeEnabled || order.size != mediaItemCount || order.first != current
            if (arrived || stale) {
                dealtOrder = null
                return null
            }
            return order
        }

        /** `REPEAT_MODE_ONE` navigates as `OFF`, the way `getNextMediaItemIndex` treats it. */
        private fun Player.navigationRepeatMode(): Int =
            if (repeatMode == Player.REPEAT_MODE_ONE) Player.REPEAT_MODE_OFF else repeatMode

        /**
         * How many tracks follow this one in **play** order.
         *
         * Walks the timeline exactly as a next-press does, so shuffle and repeat are honoured for
         * the count the same way [neighbourIndices] honours them for the slot. `REPEAT_MODE_ONE`
         * is mapped to `OFF` for the walk, as `getNextMediaItemIndex` does -- left alone it would
         * return the current index forever.
         */
        private fun Player.upNextCount(): Int {
            val timeline = currentTimeline
            if (timeline.isEmpty) return 0
            val navigationRepeatMode = navigationRepeatMode()
            val order = pendingOrder()
            return upNextCountInPlayOrder(
                itemCount = timeline.windowCount,
                currentIndex = currentMediaItemIndex,
                nextIndexOf = { index ->
                    order?.next(index, navigationRepeatMode)
                        ?: timeline.getNextWindowIndex(
                            index,
                            navigationRepeatMode,
                            shuffleModeEnabled,
                        )
                },
            )
        }
    }
