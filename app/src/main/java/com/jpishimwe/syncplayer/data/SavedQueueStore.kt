package com.jpishimwe.syncplayer.data

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import com.jpishimwe.syncplayer.data.local.QueueDao
import com.jpishimwe.syncplayer.data.local.QueueEntity
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Saves the queue together with the playlist it was started from (#321). The app and the service
 * both replace the queue, so both go through this one object, and [playlistId] is the only copy of
 * the mark: an open app learns from it that Android Auto has taken the queue over.
 *
 * The rows are in Room and the mark is in DataStore, so no single write covers both. The old mark
 * goes before the rows change and the new one comes after them. A process death in between loses the
 * mark, and never leaves it on another queue. The lock keeps two saves from mixing, and it is fair: a
 * caller that changes the player and then saves, without suspending in between, saves in the order
 * the player changed. So every write of the queue table goes through here.
 */
@Singleton
class SavedQueueStore
    @Inject
    constructor(
        private val queueDao: QueueDao,
        private val dataStore: DataStore<Preferences>,
    ) {
        private val lock = Mutex()

        /** The playlist the saved queue was started from, or null if it was not from one. */
        val playlistId: Flow<Long?>
            get() =
                dataStore.data.map { it[PlaybackStateKeys.PLAYLIST_ID] }.distinctUntilChanged()

        /** Saves [rows] as a new queue, started from [playlistId] if that is not null. */
        suspend fun replace(
            rows: List<QueueEntity>,
            playlistId: Long?,
        ) = saving {
            forgetPlaylistUnless(playlistId)
            queueDao.replaceQueue(rows)
            if (playlistId != null) {
                dataStore.edit { it[PlaybackStateKeys.PLAYLIST_ID] = playlistId }
            }
        }

        /** Saves [rows] after a change within the same queue. An emptied queue has no playlist. */
        suspend fun update(
            rows: List<QueueEntity>,
            keepPlaylist: Boolean,
        ) = saving {
            if (!keepPlaylist || rows.isEmpty()) forgetPlaylistUnless(null)
            queueDao.replaceQueue(rows)
        }

        /**
         * Adds [rows] to the end of the saved queue, whatever position they carry. Only the new rows
         * are written, and the ones of missing songs stay.
         */
        suspend fun append(rows: List<QueueEntity>) =
            saving {
                val end = queueDao.getQueue().size
                queueDao.insertList(rows.mapIndexed { i, row -> row.copy(position = end + i) })
            }

        suspend fun forgetPlaylist() = saving { forgetPlaylistUnless(null) }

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
