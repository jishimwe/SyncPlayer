package com.jpishimwe.syncplayer.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves the queue together with the playlist it was started from (#321). The app and the service
 * both replace the queue, so both go through this one object. Main thread only.
 *
 * [playlistId] follows the **player**: it changes in the step in which the player's queue does,
 * because a tap on a playlist row acts on it at once. The disk follows later, and is read only once
 * per process. The app changes the player first and calls [replace], [update] or [append] right
 * after, without suspending in between. The lock is fair, so the saves end in the order the player
 * changed. A queue from outside reaches the player after it is saved, see [takeOver].
 *
 * The rows are in Room and the mark is in DataStore, so no single write covers both. The old mark
 * goes before the rows change and the new one comes after them. A process death in between loses the
 * mark, and never leaves it on another queue.
 */
@Singleton
class SavedQueueStore
    @Inject
    constructor(
        private val queueDao: QueueDao,
        private val dataStore: DataStore<Preferences>,
    ) {
        private val lock = Mutex()
        private val _playlistId = MutableStateFlow<Long?>(null)

        /** The disk no longer knows better: it was read, or the mark has changed since the start. */
        private var playlistKnown = false

        /** Counts the saves the app has asked for. */
        private var appSaves = 0

        /** The playlist the player's queue was started from, or null if it was not from one. */
        val playlistId: StateFlow<Long?> = _playlistId.asStateFlow()

        /** Reads the mark that the last process left, unless this one has already set its own. */
        suspend fun loadPlaylist() {
            if (playlistKnown) return
            val saved = dataStore.data.first()[PlaybackStateKeys.PLAYLIST_ID]
            if (!playlistKnown) setPlaylist(saved)
        }

        /** Saves [rows] as a new queue, started from [playlistId] if that is not null. */
        suspend fun replace(
            rows: List<QueueEntity>,
            playlistId: Long?,
        ) {
            setPlaylist(playlistId)
            saveForApp {
                forgetPlaylistUnless(playlistId)
                queueDao.replaceQueue(rows)
                if (playlistId != null) {
                    dataStore.edit { it[PlaybackStateKeys.PLAYLIST_ID] = playlistId }
                }
            }
        }

        /** Saves [rows] after a change within the same queue. An emptied queue has no playlist. */
        suspend fun update(
            rows: List<QueueEntity>,
            keepPlaylist: Boolean,
        ) {
            val forget = !keepPlaylist || rows.isEmpty()
            if (forget) setPlaylist(null)
            saveForApp {
                if (forget) forgetPlaylistUnless(null)
                queueDao.replaceQueue(rows)
            }
        }

        /**
         * Adds [rows] to the end of the saved queue, whatever position they carry. Only the new rows
         * are written, and the ones of missing songs stay.
         */
        suspend fun append(rows: List<QueueEntity>) =
            saveForApp {
                val end = queueDao.getQueue().size
                queueDao.insertList(rows.mapIndexed { i, row -> row.copy(position = end + i) })
            }

        /** For a saved queue that does not come back. */
        suspend fun forgetPlaylist() {
            setPlaylist(null)
            saveForApp { forgetPlaylistUnless(null) }
        }

        /**
         * Saves a queue from outside the app, [rows] and then [savePlace], or only drops the mark if
         * [rows] is null. The caller must give the player that queue as soon as this returns or
         * throws, without suspending.
         *
         * What the app changes in the meantime is on a queue that is about to go, so this saves
         * again after it. The mark goes last, together with the queue it was for.
         */
        suspend fun takeOver(
            rows: List<QueueEntity>?,
            savePlace: suspend () -> Unit = {},
        ) {
            try {
                do {
                    val seen = appSaves
                    saving {
                        forgetPlaylistUnless(null)
                        if (rows != null) {
                            queueDao.replaceQueue(rows)
                            savePlace()
                        }
                    }
                } while (seen != appSaves)
            } finally {
                setPlaylist(null)
            }
        }

        private fun setPlaylist(playlistId: Long?) {
            playlistKnown = true
            _playlistId.value = playlistId
        }

        private suspend fun saveForApp(save: suspend () -> Unit) {
            appSaves++
            saving(save)
        }

        /** Once begun, a save is finished: closing the app cancels the caller, not the music. */
        private suspend fun saving(save: suspend () -> Unit) =
            withContext(NonCancellable) { lock.withLock { save() } }

        private suspend fun forgetPlaylistUnless(playlistId: Long?) {
            val saved = dataStore.data.first()[PlaybackStateKeys.PLAYLIST_ID]
            if (saved != null && saved != playlistId) {
                dataStore.edit { it.remove(PlaybackStateKeys.PLAYLIST_ID) }
            }
        }
    }
