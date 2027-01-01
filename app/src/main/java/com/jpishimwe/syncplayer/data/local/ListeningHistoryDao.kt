package com.jpishimwe.syncplayer.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.PrimaryKey
import androidx.room.Query
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow

private const val VISIBLE_RECORDING =
    "(recordingAccount IS NULL OR recordingAccount = (SELECT account FROM history_display_account WHERE singleton = 0))"

@Entity(tableName = "listening_history", indices = [Index("fingerprint"), Index("songId")])
data class ListeningHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val songId: Long,
    val playedAt: Long,
    @ColumnInfo(defaultValue = "0") val syncSent: Boolean = false,
    val fingerprint: String? = null,
    val syncAccount: String? = null,
    @ColumnInfo(defaultValue = "0") val localOnly: Boolean = false,
    val recordingAccount: String? = null,
    @ColumnInfo(defaultValue = "0") val counted: Boolean = false,
)

@Dao
interface ListeningHistoryDao {
    @Insert
    suspend fun insertListeningHistory(history: ListeningHistoryEntity)

    @Query(
        """
        INSERT INTO listening_history (songId, playedAt, syncSent, fingerprint)
        VALUES (
            :songId, :playedAt, 0,
            (SELECT fingerprint FROM song_fingerprints WHERE songId = :songId)
        )
        """,
    )
    suspend fun recordLocalPlay(
        songId: Long,
        playedAt: Long,
    )

    @Query(
        """
        SELECT s.* FROM listening_history
        INNER JOIN songs_resolved s ON s.id = listening_history.songId AND s.hiddenAt = 0
        WHERE $VISIBLE_RECORDING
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
        WHERE id NOT IN (
            SELECT MIN(id) FROM listening_history GROUP BY songId, playedAt, recordingAccount, syncAccount
        )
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

    @Query("SELECT * FROM listening_history WHERE syncSent = 0 ORDER BY id")
    suspend fun pendingForSync(): List<ListeningHistoryEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM listening_history WHERE syncSent = 0)")
    suspend fun hasUnsentHistory(): Boolean

    @Query("UPDATE listening_history SET syncSent = 1 WHERE id IN (:ids)")
    suspend fun acknowledgeSync(ids: List<Long>)

    /**
     * Returns the most recently played distinct albums, ordered by last play time.
     *
     * Grouped exactly as `album_summaries` groups (B12, #129): on the resolved `(album,
     * albumArtist)`, with `artist` meaning `albumArtist` (#158) and `id` the lowest member
     * `albumId`. Grouping on `albumId` showed an album MediaStore split across three ids up to
     * three times. The art is the Albums grid's own, so a tile shows the same cover in both places.
     */
    @Query(
        """
        SELECT g.id, g.name, g.artist, g.songCount, a.albumArtUri
        FROM (
            SELECT MIN(s.albumId) AS id, s.album AS name, s.albumArtist AS artist,
                   COUNT(DISTINCT s.id) AS songCount, MAX(h.playedAt) AS lastPlayedAt
            FROM listening_history h
            INNER JOIN songs_resolved s ON s.id = h.songId AND s.hiddenAt = 0
            WHERE $VISIBLE_RECORDING
            GROUP BY s.album, s.albumArtist
            ORDER BY lastPlayedAt DESC
            LIMIT :limit
        ) g
        LEFT JOIN album_summaries a ON a.name = g.name AND a.artist = g.artist
        ORDER BY g.lastPlayedAt DESC
    """,
    )
    fun getRecentlyPlayedAlbums(limit: Int = 20): Flow<List<Album>>

    /**
     * Returns the most recently played distinct artists, ordered by last play time.
     * artUri mirrors SongDao.getAllArtists(): prefers Deezer image from artist_images,
     * falls back to the most recently added album art for the artist. The limit comes first, so
     * that art is looked up only for the artists returned.
     */
    @Query(
        """
        SELECT g.name, g.songCount, g.albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT s2.albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = g.name
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.hiddenAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM (
            SELECT s.artist AS name, COUNT(DISTINCT s.id) AS songCount,
                   COUNT(DISTINCT s.album) AS albumCount, MAX(h.playedAt) AS lastPlayedAt
            FROM listening_history h
            INNER JOIN songs_resolved s ON s.id = h.songId AND s.hiddenAt = 0
            WHERE $VISIBLE_RECORDING
            GROUP BY s.artist
            ORDER BY lastPlayedAt DESC
            LIMIT :limit
        ) g
        LEFT JOIN artist_images ai ON ai.artistName = g.name
        ORDER BY g.lastPlayedAt DESC
        """,
    )
    fun getRecentlyPlayedArtists(limit: Int = 20): Flow<List<Artist>>
}
