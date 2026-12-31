package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongRatingDao
import com.jpishimwe.syncplayer.data.local.SyncChange
import com.jpishimwe.syncplayer.data.local.SyncChangeDao
import com.jpishimwe.syncplayer.data.local.TransactionRunner
import com.jpishimwe.syncplayer.model.AlbumKey

internal class SongEditRecorder(
    private val songs: SongDao,
    private val changes: SyncChangeDao,
    private val transactions: TransactionRunner,
    private val stateEdits: SongStateEdits,
) {
    suspend fun setAlbumHidden(
        key: AlbumKey,
        hidden: Boolean,
    ) = transactions.run {
        val now = System.currentTimeMillis()
        val ids = changes.albumSongIds(key.album, key.albumArtist)
        songs.hideAllInAlbum(key.album, key.albumArtist, if (hidden) now else 0L, now)
        record(SyncChange.SONG_HIDDEN, ids)
    }

    suspend fun setArtistHidden(
        name: String,
        hidden: Boolean,
    ) = transactions.run {
        val now = System.currentTimeMillis()
        val ids = changes.artistSongIds(name)
        songs.hideAllForArtist(name, if (hidden) now else 0L, now)
        record(SyncChange.SONG_HIDDEN, ids)
    }

    suspend fun edit(
        kind: String,
        songId: Long,
        write: suspend () -> Unit,
    ) = transactions.run {
        write()
        record(kind, listOf(songId))
    }

    /** Caller holds the transaction that changed the songs. */
    suspend fun record(
        kind: String,
        ids: Collection<Long>,
    ) {
        ids.chunked(SongRatingDao.ID_CHUNK).forEach { changes.recordSongs(kind, it) }
        if (kind != SyncChange.SONG_METADATA) stateEdits.capture(kind, ids)
    }
}
