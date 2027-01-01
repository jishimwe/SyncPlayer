package com.jpishimwe.syncplayer.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query

@Entity(tableName = "playlist_edit_notes")
data class PlaylistEditNote(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val revision: Long,
    val operation: String,
    val value: String?,
    @ColumnInfo(defaultValue = "0") val retainedForJoin: Boolean = false,
    val operationId: String? = null,
)

@Dao
interface PlaylistEditDao {
    @Insert
    suspend fun insert(note: PlaylistEditNote)

    @Query("SELECT * FROM playlist_edit_notes WHERE playlistId = :playlistId ORDER BY revision, id")
    suspend fun forPlaylist(playlistId: Long): List<PlaylistEditNote>

    @Query("DELETE FROM playlist_edit_notes WHERE playlistId = :playlistId AND id IN (:ids)")
    suspend fun removeRecovered(
        playlistId: Long,
        ids: List<Long>,
    )

    @Query(
        """
        DELETE FROM playlist_edit_notes
        WHERE playlistId = :playlistId AND revision <= :revision AND retainedForJoin = 0
        """,
    )
    suspend fun acknowledge(
        playlistId: Long,
        revision: Long,
    )

    @Query(
        "UPDATE playlist_edit_notes SET retainedForJoin = 1 WHERE playlistId = :playlistId AND revision <= :revision",
    )
    suspend fun retainForJoin(
        playlistId: Long,
        revision: Long,
    )
}
