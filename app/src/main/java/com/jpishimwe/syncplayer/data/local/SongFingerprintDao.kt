package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Index
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query

/** Last known fingerprint for a MediaStore id, including ids still held by the playback queue. */
@Entity(tableName = "song_fingerprints", indices = [Index("fingerprint")])
data class SongFingerprintRow(
    @PrimaryKey val songId: Long,
    val fingerprint: String,
)

/** The current fingerprint inherits facts from the previous identity through [linkedThrough]. */
@Entity(tableName = "song_tag_links", primaryKeys = ["fingerprint", "previousFingerprint"])
data class SongTagLink(
    val fingerprint: String,
    val previousFingerprint: String,
    val linkedThrough: Long,
)

@Dao
interface SongFingerprintDao {
    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun put(rows: List<SongFingerprintRow>)

    @Query("SELECT fingerprint FROM song_fingerprints WHERE songId = :songId")
    suspend fun get(songId: Long): String?

    @Query(
        """
        SELECT MAX(MAX(s.lastModified, s.lastPlayed))
        FROM songs s JOIN song_fingerprints f ON f.songId = s.id
        WHERE f.fingerprint = :fingerprint
        """,
    )
    suspend fun latestSongFact(fingerprint: String): Long?

    @Query("SELECT MAX(playedAt) FROM listening_history WHERE fingerprint = :fingerprint")
    suspend fun latestPlay(fingerprint: String): Long?

    @Query(
        """
        INSERT INTO song_tag_links (fingerprint, previousFingerprint, linkedThrough)
        VALUES (:fingerprint, :previous, :linkedThrough)
        ON CONFLICT(fingerprint, previousFingerprint) DO UPDATE SET
            linkedThrough = MAX(song_tag_links.linkedThrough, excluded.linkedThrough)
        """,
    )
    suspend fun recordLink(
        fingerprint: String,
        previous: String,
        linkedThrough: Long,
    )

    @Query("SELECT * FROM song_tag_links ORDER BY fingerprint, previousFingerprint")
    suspend fun links(): List<SongTagLink>
}
