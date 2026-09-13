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

    @Query(
        "UPDATE song_override SET deletedAt = :at, lastModified = :at WHERE songId = :songId",
    )
    suspend fun tombstone(
        songId: Long,
        at: Long,
    )

    @Query(
        "UPDATE OR REPLACE song_override SET songId = :toId WHERE songId = :fromId",
    )
    suspend fun repointSongId(
        fromId: Long,
        toId: Long,
    )

    @Query("SELECT * FROM song_override WHERE lastModified > :since")
    suspend fun getModifiedSince(since: Long): List<SongOverrideEntity>

    @Query("SELECT * FROM song_override WHERE deletedAt = 0")
    fun getAllLive(): Flow<List<SongOverrideEntity>>
}
