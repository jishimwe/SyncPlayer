package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "listening_history")
data class ListeningHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAt: Long,
)

@Dao
interface ListeningHistoryDao {
    @Insert
    suspend fun insertListeningHistory(history: ListeningHistoryEntity)

    @Query(
        """
        SELECT s.* FROM listening_history
        INNER JOIN songs_resolved s ON s.id = listening_history.songId AND s.hiddenAt = 0
        GROUP BY s.id
        ORDER BY MAX(listening_history.playedAt) DESC
        LIMIT :limit
    """,
    )
    fun getRecentlyPlayed(limit: Int = 50): Flow<List<Song>>

    @Query("DELETE FROM listening_history")
    suspend fun clearAll()

    /**
     * Moves listening history from a re-IDed song's old row to its new one (#91 re-link).
     * Runs inside the reconciler's transaction, before the old row is hard-deleted.
     */
    @Query("UPDATE listening_history SET songId = :toId WHERE songId = :fromId")
    suspend fun repointSongId(
        fromId: Long,
        toId: Long,
    )

    /**
     * Deletes all but the oldest row of each `(songId, playedAt)` pair. One song cannot be played
     * twice in the same millisecond, so a repeat is a sync duplicate (SY-2). Safe to run on every
     * sync: it matches nothing once the table is clean.
     */
    @Query(
        """
        DELETE FROM listening_history
        WHERE id NOT IN (SELECT MIN(id) FROM listening_history GROUP BY songId, playedAt)
        """,
    )
    suspend fun deleteDuplicateHistory()

    @Query("SELECT * FROM listening_history WHERE playedAt > :since ORDER BY playedAt DESC")
    suspend fun getHistorySince(since: Long): List<ListeningHistoryEntity>

    /**
     * Whether [com.jpishimwe.syncplayer.data.sync.SyncOrchestrator.push] would upload any
     * history event since [lastSync], without loading every row to answer a boolean (#94).
     */
    @Query("SELECT EXISTS(SELECT 1 FROM listening_history WHERE playedAt > :lastSync)")
    suspend fun hasPendingHistoryChanges(lastSync: Long): Boolean

    /**
     * Returns the most recently played distinct albums, ordered by last play time.
     *
     * Grouped exactly as `album_summaries` groups (B12, #129): on the resolved `(album,
     * albumArtist)`, with `artist` meaning `albumArtist` (#158) and `id` the lowest member
     * `albumId`. Grouping on `albumId` showed an album MediaStore split across three ids up to
     * three times. The art is picked the way the Albums grid picks it -- lowest `(disc,
     * trackNumber)` member with art -- so a tile shows the same cover in both places.
     */
    @Query(
        """
        SELECT MIN(s.albumId) AS id, s.album AS name, s.albumArtist AS artist,
               COUNT(DISTINCT s.id) AS songCount,
               (SELECT s2.albumArtUri FROM songs_resolved s2
                WHERE s2.album = s.album
                AND s2.albumArtist = s.albumArtist
                AND s2.albumArtUri IS NOT NULL
                AND s2.hiddenAt = 0
                ORDER BY s2.disc ASC, s2.trackNumber ASC, s2.id ASC LIMIT 1) AS albumArtUri
        FROM listening_history h
        INNER JOIN songs_resolved s ON s.id = h.songId AND s.hiddenAt = 0
        GROUP BY s.album, s.albumArtist
        ORDER BY MAX(h.playedAt) DESC
        LIMIT :limit
    """,
    )
    fun getRecentlyPlayedAlbums(limit: Int = 20): Flow<List<Album>>

    /**
     * Returns the most recently played distinct artists, ordered by last play time.
     * artUri mirrors SongDao.getAllArtists(): prefers Deezer image from artist_images,
     * falls back to the most recently added album art for the artist.
     */
    @Query(
        """
        SELECT s.artist AS name,
               COUNT(DISTINCT s.id) AS songCount,
               COUNT(DISTINCT s.album) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT s2.albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = s.artist
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.hiddenAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM listening_history h
        INNER JOIN songs_resolved s ON s.id = h.songId AND s.hiddenAt = 0
        LEFT JOIN artist_images ai ON ai.artistName = s.artist
        GROUP BY s.artist
        ORDER BY MAX(h.playedAt) DESC
        LIMIT :limit
        """,
    )
    fun getRecentlyPlayedArtists(limit: Int = 20): Flow<List<Artist>>
}
