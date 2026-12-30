package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SongSyncDao
import com.jpishimwe.syncplayer.model.Song

/**
 * In-memory raw `songs` table, as sync sees it. [songs] are raw rows: an override or alias
 * living in [FakeSongOverrideDao] / [FakeArtistAliasDao] never reaches them, exactly like the
 * real DAO, so a test can put a display change next to a song and check sync ignores it.
 */
class FakeSongSyncDao : SongSyncDao {
    var songs: List<Song> = emptyList()

    /** playlistId → member song ids in position order. */
    var playlistMembers: Map<Long, List<Long>> = emptyMap()
    var applySyncDeltaCallCount = 0

    /** Called at the start of each write, so a test can see whether a transaction was open. */
    var onWrite: (() -> Unit)? = null

    override suspend fun getLiveRows(): List<Song> = songs.filter { it.deletedAt == 0L }

    override suspend fun getAllRowsForSync(): List<Song> = songs

    override suspend fun getPlaylistSongRows(playlistId: Long): List<Song> =
        playlistMembers[playlistId].orEmpty().mapNotNull { id ->
            songs.find { it.id == id && it.deletedAt == 0L }
        }

    override suspend fun hasPendingSongChanges(lastSync: Long): Boolean =
        songs.any {
            it.deletedAt == 0L &&
                (it.hasMetadataToPush(lastSync) || it.hiddenModifiedAt > lastSync)
        }

    override suspend fun getPlaylistNoteRows(playlistId: Long): List<Song> =
        playlistMembers[playlistId].orEmpty().mapNotNull { id -> songs.find { it.id == id } }

    override suspend fun applySyncDelta(
        songId: Long,
        playCount: Int,
        rating: Int,
        playedAt: Long,
        modifiedAt: Long,
    ) {
        onWrite?.invoke()
        applySyncDeltaCallCount++
        update(songId) {
            it.copy(
                playCount = playCount,
                rating = rating,
                lastPlayed = playedAt,
                lastModified = modifiedAt,
            )
        }
    }

    override suspend fun applyHidden(
        id: Long,
        at: Long,
        modifiedAt: Long,
    ) = update(id) { it.copy(hiddenAt = at, hiddenModifiedAt = modifiedAt) }

    private fun update(
        id: Long,
        change: (Song) -> Song,
    ) {
        songs = songs.map { if (it.id == id) change(it) else it }
    }
}
