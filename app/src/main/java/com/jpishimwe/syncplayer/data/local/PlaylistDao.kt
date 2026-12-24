package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import com.jpishimwe.syncplayer.model.Playlist
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlists", indices = [Index(value = ["remoteId"], unique = true)])
data class PlaylistEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val createdAt: Long,
    val remoteId: String? = null,
    val lastModified: Long = 0,
    val deletedAt: Long = 0,
)

@Entity(tableName = "playlist_songs")
data class PlaylistSongCrossRef(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val playlistId: Long,
    val songId: Long,
    val position: Int,
)

@Dao
interface PlaylistDao {
    // Playlist CRUD

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Update
    suspend fun updatePlaylist(playlist: PlaylistEntity)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Query("SELECT * FROM playlists WHERE deletedAt = 0 ORDER BY name ASC")
    fun getAllPlaylists(): Flow<List<PlaylistEntity>>

    // Song membership
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun addSongToPlaylist(crossRef: PlaylistSongCrossRef)

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId")
    suspend fun removeSongFromPlaylist(
        playlistId: Long,
        songId: Long,
    )

    @Query("DELETE FROM playlist_songs WHERE playlistId = :playlistId")
    suspend fun clearPlaylistSongs(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun replacePlaylistSongs(songs: List<PlaylistSongCrossRef>)

    @Query(
        """
        SELECT s.* FROM songs_resolved s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId AND s.hiddenAt = 0
        ORDER BY ps.position ASC
    """,
    )
    fun getSongsForPlaylist(playlistId: Long): Flow<List<Song>>

    @Query(
        """
        SELECT COUNT(*) FROM playlist_songs ps
        INNER JOIN songs_resolved s ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId AND s.hiddenAt = 0
        """,
    )
    fun getSongCountForPlaylist(playlistId: Long): Flow<Int>

    @Query(
        "SELECT COUNT(*) > 0 FROM playlist_songs WHERE playlistId = :playlistId AND songId = :songId",
    )
    suspend fun isSongInPlaylist(
        playlistId: Long,
        songId: Long,
    ): Boolean

    @Query("SELECT * FROM playlists WHERE id = :playlistId")
    fun getPlaylistById(playlistId: Long): Flow<PlaylistEntity?>

    @Query("UPDATE playlists SET lastModified = :modifiedAT WHERE id = :playlistId")
    suspend fun touchPlaylist(
        playlistId: Long,
        modifiedAT: Long,
    )

    /**
     * Stores the Firestore document id after a playlist's first push, and nothing else (#233).
     * The push takes a while, so writing the whole row back would undo a rename or a deletion
     * made in the meantime.
     */
    @Query("UPDATE playlists SET remoteId = :remoteId WHERE id = :playlistId")
    suspend fun setRemoteId(
        playlistId: Long,
        remoteId: String,
    )

    @Query("SELECT * FROM playlists")
    suspend fun getAllPlaylistsList(): List<PlaylistEntity>

    /**
     * Whether [com.jpishimwe.syncplayer.data.sync.SyncOrchestrator.push] has any playlist to
     * consider for [lastSync] — mirrors that method's local predicate (including the first-sync
     * special case) without loading every row to answer a boolean (#94). The push then also skips
     * a playlist the cloud already holds, which only a pull can tell.
     */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM playlists
            WHERE (lastModified > :lastSync OR (:lastSync = 0 AND lastModified = 0))
        )
        """,
    )
    suspend fun hasPendingPlaylistChanges(lastSync: Long): Boolean

    /**
     * The playlist's full membership, **hidden songs included** (#93) -- unlike the display read
     * [getSongsForPlaylist]. Its callers write the membership back:
     * `addSongToPlaylistAtPosition` clears and rewrites every row from this list, so a
     * hidden-filtered read would silently delete each hidden member, and the hygiene plan
     * promises an un-hide restores a song to its playlists in position.
     */
    @Query(
        """
        SELECT s.* FROM songs_resolved s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId
        ORDER BY ps.position ASC
    """,
    )
    suspend fun getSongsForPlaylistList(playlistId: Long): List<Song>

    @Query(
        """
        SELECT DISTINCT s.albumArtUri FROM songs_resolved s
        INNER JOIN playlist_songs ps ON s.id = ps.songId
        WHERE ps.playlistId = :playlistId AND s.albumArtUri IS NOT NULL AND s.hiddenAt = 0
        ORDER BY ps.position ASC
        LIMIT 4
    """,
    )
    fun getArtUrisForPlaylist(playlistId: Long): Flow<List<String>>

    @Query(
        "UPDATE playlists SET deletedAt = :deletedAt, lastModified = :deletedAt WHERE id = :playlistId",
    )
    suspend fun softDeletePlaylist(
        playlistId: Long,
        deletedAt: Long,
    )

    @Query(
        """
        SELECT p.id, p.name, p.createdAt,
               COUNT(s.id) AS songCount,
               COALESCE(SUM(s.duration), 0) AS totalDuration
        FROM playlists p
        LEFT JOIN playlist_songs ps ON p.id = ps.playlistId
        LEFT JOIN songs_resolved s ON ps.songId = s.id AND s.hiddenAt = 0
        WHERE p.deletedAt = 0
        GROUP BY p.id
        ORDER BY p.name ASC
    """,
    )
    fun getAllPlaylistsWithCount(): Flow<List<Playlist>>

    @Query(
        """
        SELECT p.id, p.name, p.createdAt,
               COUNT(s.id) AS songCount,
               COALESCE(SUM(s.duration), 0) AS totalDuration
        FROM playlists p
        LEFT JOIN playlist_songs ps ON p.id = ps.playlistId
        LEFT JOIN songs_resolved s ON ps.songId = s.id AND s.hiddenAt = 0
        WHERE p.id = :playlistId AND p.deletedAt = 0
        GROUP BY p.id
    """,
    )
    fun getPlaylistByIdWithCount(playlistId: Long): Flow<Playlist?>

    /**
     * Moves playlist membership from a re-IDed song's old row to its new one (#91 re-link).
     * Runs inside the reconciler's transaction, before the old row is hard-deleted, so the
     * membership is never orphaned and no FK cascade is needed.
     */
    @Query("UPDATE playlist_songs SET songId = :toId WHERE songId = :fromId")
    suspend fun repointSongId(
        fromId: Long,
        toId: Long,
    )

    @Transaction
    suspend fun reorderPlaylistSongs(
        playlistId: Long,
        orderedSongs: List<PlaylistSongCrossRef>,
    ) {
        clearPlaylistSongs(playlistId)
        replacePlaylistSongs(orderedSongs)
    }

    @Transaction
    suspend fun createPlaylistWithSongs(
        playlist: PlaylistEntity,
        songIds: List<Long>,
    ): Long {
        val playlistId = insertPlaylist(playlist)
        replacePlaylistSongs(
            songIds.mapIndexed { index, songId ->
                PlaylistSongCrossRef(playlistId = playlistId, songId = songId, position = index)
            },
        )
        return playlistId
    }
}
