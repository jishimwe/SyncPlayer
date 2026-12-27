package com.jpishimwe.syncplayer.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import com.jpishimwe.syncplayer.model.queueItemId
import com.jpishimwe.syncplayer.model.toMediaItem
import com.jpishimwe.syncplayer.ui.player.RepeatMode
import kotlinx.coroutines.flow.first
import javax.inject.Inject

/**
 * The DataStore keys describing *where in the queue* playback was. The queue itself lives in Room
 * (`QueueDao`); these say which of its rows was playing and how far in.
 *
 * Shared rather than private to [PlayerRepositoryImpl] because a second reader now exists --
 * [SavedPlaybackSessionReader], for restoring without the app's UI. Two copies of these strings is
 * exactly how a widget ends up resuming a different track from the one the app would have.
 */
internal object PlaybackStateKeys {
    val QUEUE_INDEX = intPreferencesKey("player_queue_index")
    val QUEUE_IDS = stringPreferencesKey("player_queue_ids")
    val POSITION = longPreferencesKey("player_position")
    val REPEAT_MODE = intPreferencesKey("player_repeat_mode")
    val SHUFFLE = booleanPreferencesKey("player_shuffle")
}

/**
 * A playback session recovered from disk: the whole queue as [MediaItem]s, plus the point in it to
 * start from and the modes that were in force.
 *
 * [startIndex] and [startPositionMs] are already validated and in range, so a caller can hand them
 * straight to `Player.setMediaItems(items, startIndex, startPositionMs)`.
 */
data class SavedPlaybackSession(
    val mediaItems: List<MediaItem>,
    val startIndex: Int,
    val startPositionMs: Long,
    val repeatMode: @Player.RepeatMode Int,
    val shuffleEnabled: Boolean,
)

/**
 * Rebuilds the last playback session from Room + DataStore, for the paths that have to restore
 * playback **without the app's UI ever opening**: the home-screen widget's transports, Android
 * Auto, Bluetooth, and the system's own playback-resumption button.
 *
 * Before this existed those paths rebuilt the queue and then started it at item 0, position 0 --
 * so pressing play on a widget showing track 7 played track 1 from the top (widget-plan.md, W2).
 * `PlayerRepositoryImpl` has always read the position keys when the app opens; this is the same
 * read, for callers that have no `MediaController`.
 */
class SavedPlaybackSessionReader
    @Inject
    constructor(
        private val queueDao: QueueDao,
        private val songRepository: SongRepository,
        private val dataStore: DataStore<Preferences>,
    ) {
        /** The saved session, or `null` when there is nothing playable to resume. */
        suspend fun read(): SavedPlaybackSession? {
            val queue = queueDao.getQueue().sortedBy { it.position }
            if (queue.isEmpty()) return null

            val songsById =
                songRepository
                    .getSongsByIds(queue.map { it.songId })
                    .first()
                    .associateBy { it.id }

            // Walk the queue rows, not the deduped song list, so a track queued twice restores as
            // two MediaItems each stamped with its own row id -- the rule restoreQueue() follows.
            val mediaItems = queue.mapNotNull { row -> songsById[row.songId]?.toMediaItem(row.id) }
            if (mediaItems.isEmpty()) return null

            val prefs = dataStore.data.first()
            // The DataStore snapshot only describes *this* queue. If Room has moved on since it was
            // written (a queue edit that raced a process death) the saved index points at a track
            // that is no longer there, so fall back to the top rather than resume the wrong song.
            val savedIds =
                prefs[PlaybackStateKeys.QUEUE_IDS]
                    ?.split(",")
                    ?.mapNotNull { it.toLongOrNull() }
            val describesThisQueue = savedIds != null && savedIds == queue.map { it.songId }

            val savedIndex = prefs[PlaybackStateKeys.QUEUE_INDEX] ?: 0
            val inRange = describesThisQueue && savedIndex in mediaItems.indices
            val startIndex = if (inRange) savedIndex else 0
            val startPositionMs = if (inRange) prefs[PlaybackStateKeys.POSITION] ?: 0L else 0L

            val repeatOrdinal = prefs[PlaybackStateKeys.REPEAT_MODE] ?: RepeatMode.OFF.ordinal
            return SavedPlaybackSession(
                mediaItems = mediaItems,
                startIndex = startIndex,
                startPositionMs = startPositionMs.coerceAtLeast(0L),
                repeatMode =
                    when (RepeatMode.entries.getOrElse(repeatOrdinal) { RepeatMode.OFF }) {
                        RepeatMode.OFF -> Player.REPEAT_MODE_OFF
                        RepeatMode.ONE -> Player.REPEAT_MODE_ONE
                        RepeatMode.ALL -> Player.REPEAT_MODE_ALL
                    },
                shuffleEnabled = prefs[PlaybackStateKeys.SHUFFLE] ?: false,
            )
        }
    }

/**
 * Writes back *where in the queue* playback has reached, from the service, and the queue itself
 * when the service is the one that built it.
 *
 * [PlayerRepositoryImpl] already persists this, but only while the app's UI is alive to own a
 * `MediaController`. Playback driven from the home-screen widget has no UI, so before this existed
 * a widget skip was never recorded: the widget would show track 9, and the next restore -- opening
 * the app, or a cold widget play -- would go back to whatever the app last saw. Measured on device
 * 2026-09-15: three widget skips, then a relaunch, and the player returned to the track from before
 * the skips.
 *
 * [persist] deliberately does not touch `QUEUE_IDS`: it records a move within an unchanged queue,
 * and writing the ids there would only risk disagreeing with Room. When both writers are live they
 * write the same values from the same player, so the pair is at worst redundant, never stale --
 * the property the position-persist path already relies on.
 *
 * [replaceQueue] is the one place the service changes the queue's *contents*: a song tapped in
 * Android Auto, expanded to its album (#273). The app's own changes are saved by
 * [PlayerRepositoryImpl].
 */
class SavedPlaybackSessionWriter
    @Inject
    constructor(
        private val queueDao: QueueDao,
        private val dataStore: DataStore<Preferences>,
    ) {
        /**
         * Saves [mediaItems] as the whole queue, to resume from the start of the one at
         * [startIndex]. Each item must carry the queue id stamped by [toMediaItem]: the app removes
         * and reorders only slots whose id is also a saved row's.
         *
         * An empty list is ignored, so that it cannot wipe a queue that can still be resumed.
         */
        suspend fun replaceQueue(
            mediaItems: List<MediaItem>,
            startIndex: Int,
        ) {
            if (mediaItems.isEmpty()) return
            val rows =
                mediaItems.mapIndexed { position, item ->
                    QueueEntity(
                        id = requireNotNull(item.queueItemId()) { "no queue id at $position" },
                        songId = item.mediaId.toLong(),
                        position = position,
                    )
                }
            queueDao.replaceQueue(rows)
            // With the rows, not left to the next track change: the reader trusts the saved index
            // only while these ids match Room's.
            dataStore.edit { prefs ->
                prefs[PlaybackStateKeys.QUEUE_IDS] = rows.joinToString(",") { "${it.songId}" }
                prefs[PlaybackStateKeys.QUEUE_INDEX] = startIndex
                prefs[PlaybackStateKeys.POSITION] = 0L
            }
        }

        suspend fun persist(
            queueIndex: Int,
            positionMs: Long,
            repeatMode: @Player.RepeatMode Int,
            shuffleEnabled: Boolean,
        ) {
            if (queueIndex < 0) return
            dataStore.edit { prefs ->
                prefs[PlaybackStateKeys.QUEUE_INDEX] = queueIndex
                prefs[PlaybackStateKeys.POSITION] = positionMs.coerceAtLeast(0L)
                prefs[PlaybackStateKeys.REPEAT_MODE] =
                    when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> RepeatMode.ONE.ordinal
                        Player.REPEAT_MODE_ALL -> RepeatMode.ALL.ordinal
                        else -> RepeatMode.OFF.ordinal
                    }
                prefs[PlaybackStateKeys.SHUFFLE] = shuffleEnabled
            }
        }
    }
