package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface SongOverrideDao {
    @Upsert
    suspend fun upsert(override: SongOverrideEntity)

    @Query("SELECT * FROM song_override WHERE songId = :songId AND deletedAt = 0")
    fun get(songId: Long): Flow<SongOverrideEntity?>

    /**
     * Clears the override: tombstones the row *and* nulls its four fields (#149), so nothing --
     * a push, a re-link, a later read -- can resurface the values the user just cleared.
     */
    @Query(
        """
        UPDATE song_override SET
            title = NULL, artist = NULL, albumArtist = NULL, album = NULL,
            deletedAt = :at, lastModified = :at
        WHERE songId = :songId
        """,
    )
    suspend fun tombstone(
        songId: Long,
        at: Long,
    )

    /**
     * Moves an override to a re-linked song's new id before the old row is hard-deleted (whose
     * `CASCADE` would otherwise drop it). `OR REPLACE` because the new row could already carry an
     * override -- rare, the user edited the new file before the scan matched it. The old row
     * wins: it is the one with history.
     */
    @Query(
        "UPDATE OR REPLACE song_override SET songId = :toId WHERE songId = :fromId",
    )
    suspend fun repointSongId(
        fromId: Long,
        toId: Long,
    )

    /**
     * The row, tombstone included. Pull must compare a remote override against a local *clear*
     * too, or a newer local clear would lose to an older remote value.
     */
    @Query("SELECT * FROM song_override WHERE songId = :songId")
    suspend fun getRow(songId: Long): SongOverrideEntity?

    @Query("SELECT * FROM song_override WHERE lastModified > :since")
    suspend fun getModifiedSince(since: Long): List<SongOverrideEntity>

    /**
     * Every row, tombstones included -- pull reads this once per sync into a map (#153) instead
     * of one [getRow] per song, and needs the tombstones for the same reason [getRow] does.
     */
    @Query("SELECT * FROM song_override")
    suspend fun getAllRows(): List<SongOverrideEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM song_override WHERE lastModified > :since)")
    suspend fun hasModifiedSince(since: Long): Boolean

    @Query("SELECT * FROM song_override WHERE deletedAt = 0")
    fun getAllLive(): Flow<List<SongOverrideEntity>>
}
