package com.jpishimwe.syncplayer.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.MutablePreferences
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
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logE
import kotlinx.coroutines.flow.first
import java.io.IOException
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

    /** The queue had played to its end, so there is nothing in it to resume. */
    val ENDED = booleanPreferencesKey("player_ended")

    /** The playlist the saved queue was started from. Written by [SavedQueueStore] only. */
    val PLAYLIST_ID = longPreferencesKey("player_playlist_id")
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

/** The saved [rows] that can be played, in order, and the [place] to resume from if it is known. */
internal data class ResumableQueue(
    val rows: List<QueueEntity>,
    val place: Place?,
) {
    data class Place(
        val index: Int,
        val positionMs: Long,
    )
}

/**
 * The one rule for what comes back from disk, for the app and for the paths without its UI.
 *
 * [rows] are walked, not the distinct songs, so a track queued twice comes back as two slots, each
 * with its own row id. Rows whose song is not in [playable] are left out, and do not cost the place.
 *
 * The saved ids were read off the player, so when they name the same songs they also decide the
 * order: older versions could save two rows on one position. Rows they do not name, such as a song
 * that was missing and is back, are kept by position. When they name a song that has no row, Room has
 * moved on since (a queue edit that raced a process death): the rows alone decide the order, and there
 * is no place to resume from.
 */
internal fun resumableQueue(
    rows: List<QueueEntity>,
    playable: Set<Long?>,
    prefs: Preferences,
): ResumableQueue {
    val found = rows.filter { it.songId in playable }.sortedBy { it.position }
    // An id that is not a number stays in the list, as null, so that the index still counts it.
    val savedIds =
        prefs[PlaybackStateKeys.QUEUE_IDS]?.split(",")?.map { it.toLongOrNull() }.orEmpty()

    val waiting = found.groupByTo(HashMap()) { it.songId }
    val named = savedIds.filter { it in playable }.map { waiting[it]?.removeFirstOrNull() }
    val queued = rows.mapTo(HashSet()) { it.songId }
    val allHaveRows = null !in named && savedIds.all { it == null || it in queued }
    val ordered = if (allHaveRows && named.size == found.size) named.filterNotNull() else found

    val savedIndex = prefs[PlaybackStateKeys.QUEUE_INDEX] ?: 0
    val playing = savedIds.getOrNull(savedIndex)
    // A playing song that is gone gives its place to the next one, which starts from its beginning.
    val row = named.getOrNull(savedIds.take(savedIndex.coerceAtLeast(0)).count { it in playable })
    val savedMs = prefs[PlaybackStateKeys.POSITION]?.coerceAtLeast(0L) ?: 0L
    val place =
        ResumableQueue
            .Place(ordered.indexOf(row), if (playing in playable) savedMs else 0L)
            .takeIf { allHaveRows && savedIndex in savedIds.indices && row != null }
    return ResumableQueue(ordered.mapIndexed { i, row -> row.copy(position = i) }, place)
}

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
            val rows = queueDao.getQueue()
            if (rows.isEmpty()) return null

            val songsById =
                songRepository
                    .getSongsByIds(rows.map { it.songId })
                    .first()
                    .associateBy { it.id }
            val prefs = dataStore.data.first()
            val saved = resumableQueue(rows, songsById.keys, prefs)
            if (saved.rows.isEmpty()) return null

            val repeatOrdinal = prefs[PlaybackStateKeys.REPEAT_MODE] ?: RepeatMode.OFF.ordinal
            return SavedPlaybackSession(
                mediaItems =
                    saved.rows.map { songsById.getValue(it.songId).toMediaItem(it.id) },
                startIndex = saved.place?.index ?: 0,
                startPositionMs = saved.place?.positionMs ?: 0L,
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
 * [persist] deliberately does not touch `QUEUE_IDS`: it records a move within an unchanged queue. A
 * restore can hand the player a shorter queue than the saved one, so it calls [persistRestored] first,
 * and the index and the ids keep describing the same list. When both writers are live they write
 * from the same player, each after every change, so the last write is up to date.
 *
 * [replaceQueue] is the one place the service changes the queue's *contents*: a song tapped in
 * Android Auto, expanded to its album (#273). The app's own changes are saved by
 * [PlayerRepositoryImpl].
 */
class SavedPlaybackSessionWriter
    @Inject
    constructor(
        private val savedQueue: SavedQueueStore,
        private val dataStore: DataStore<Preferences>,
    ) {
        /**
         * For a queue that another app gives the player and that is not saved: the playlist is no
         * longer what plays, now or after a restart.
         */
        suspend fun forgetPlaylist() = savedQueue.takeOver(rows = null)

        /**
         * Saves [mediaItems] as the whole queue, to resume from the start of the one at
         * [startIndex]. Each item must carry the queue id stamped by [toMediaItem]: the app removes
         * only slots whose id is also a saved row's, and finds the slot to reorder by it.
         *
         * An empty list is not saved, so that it cannot wipe a queue that can still be resumed.
         */
        suspend fun replaceQueue(
            mediaItems: List<MediaItem>,
            startIndex: Int,
        ) {
            if (mediaItems.isEmpty()) return forgetPlaylist()
            val rows =
                mediaItems.mapIndexed { position, item ->
                    QueueEntity(
                        id = requireNotNull(item.queueItemId()) { "no queue id at $position" },
                        songId = item.mediaId.toLong(),
                        position = position,
                    )
                }
            savedQueue.takeOver(rows) {
                // With the rows, not left to the next track change: the reader trusts the saved
                // index only while these ids match Room's.
                dataStore.edit { prefs ->
                    prefs[PlaybackStateKeys.QUEUE_IDS] = rows.joinToString(",") { "${it.songId}" }
                    prefs[PlaybackStateKeys.QUEUE_INDEX] = startIndex
                    prefs[PlaybackStateKeys.POSITION] = 0L
                }
            }
        }

        /** Saves the queue and place that [session] is about to give the player, in one write. */
        suspend fun persistRestored(session: SavedPlaybackSession) {
            editOrLog { prefs ->
                prefs[PlaybackStateKeys.QUEUE_IDS] =
                    session.mediaItems.joinToString(",") { it.mediaId }
                prefs[PlaybackStateKeys.QUEUE_INDEX] = session.startIndex
                prefs[PlaybackStateKeys.POSITION] = session.startPositionMs
            }
        }

        suspend fun persist(
            queueIndex: Int,
            positionMs: Long,
            repeatMode: @Player.RepeatMode Int,
            shuffleEnabled: Boolean,
            ended: Boolean = false,
        ) {
            if (queueIndex < 0) return
            editOrLog { prefs ->
                prefs[PlaybackStateKeys.QUEUE_INDEX] = queueIndex
                prefs[PlaybackStateKeys.POSITION] = positionMs.coerceAtLeast(0L)
                prefs[PlaybackStateKeys.REPEAT_MODE] =
                    when (repeatMode) {
                        Player.REPEAT_MODE_ONE -> RepeatMode.ONE.ordinal
                        Player.REPEAT_MODE_ALL -> RepeatMode.ALL.ordinal
                        else -> RepeatMode.OFF.ordinal
                    }
                prefs[PlaybackStateKeys.SHUFFLE] = shuffleEnabled
                prefs[PlaybackStateKeys.ENDED] = ended
            }
        }

        /** A place that cannot be saved (a full disk, for example) must not stop the music. */
        private suspend fun editOrLog(transform: (MutablePreferences) -> Unit) {
            try {
                dataStore.edit { transform(it) }
            } catch (e: IOException) {
                logE(LogTag.PLAYBACK, "The playback state was not saved", e)
            }
        }
    }
