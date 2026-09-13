package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
    @Query("SELECT * FROM songs_resolved WHERE id = :id")
    fun getSongById(id: Long): Flow<Song?>

    @Query("SELECT * FROM songs_resolved WHERE id IN (:idList)")
    fun getSongsByIds(idList: List<Long>): Flow<List<Song>>

    @Query("SELECT * FROM songs_resolved ORDER BY title ASC")
    fun getAllSongs(): Flow<List<Song>>

    /**
     * Live rows only. This is `SyncOrchestrator`'s call site in both directions: `push` stops
     * uploading documents for songs that no longer exist, and `pull` builds its fingerprint map
     * from live rows so a tombstone cannot be resurrected by sync behind the reconciler's back.
     * Resurrection stays the scanner's job -- it is the single source of truth for existence.
     */
    @Query("SELECT * FROM songs_resolved")
    suspend fun getAllSongsList(): List<Song>

    /**
     * Every row including tombstones -- the reconciler's view. Tombstones are re-link candidates
     * and their miss streaks may need clearing, so it must see what [getAllSongsList] hides.
     */
    @Query("SELECT * FROM songs")
    suspend fun getAllSongRowsIncludingDeleted(): List<Song>

    /** Unfiltered totals for the library strip's `n of N` count (task 14c). */
    @Query("SELECT COUNT(*) FROM songs_resolved")
    fun getSongCount(): Flow<Int>

    /**
     * Whether [com.jpishimwe.syncplayer.data.sync.SyncOrchestrator.push] would upload any song
     * metadata for [lastSync] — mirrors that method's predicate exactly (including the
     * first-sync special case) without loading every row to answer a boolean (#94).
     */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM songs_resolved
            WHERE (lastModified > :lastSync OR (:lastSync = 0 AND lastModified = 0))
        )
        """,
    )
    suspend fun hasPendingSongChanges(lastSync: Long): Boolean

    /** Mirrors [getAllAlbums]'s `GROUP BY albumId` so the denominator matches the album list. */
    @Query("SELECT COUNT(DISTINCT albumId) FROM songs_resolved")
    fun getAlbumCount(): Flow<Int>

    /** Mirrors [getAllArtists]'s `GROUP BY albumArtist AS name`, not the unrelated `artist` column. */
    @Query("SELECT COUNT(DISTINCT albumArtist) FROM songs_resolved")
    fun getArtistCount(): Flow<Int>

    @Query(
        """
        SELECT albumId AS id, album AS name, artist, COUNT(*) AS songCount, albumArtUri
        FROM songs_resolved
        GROUP BY albumId
        ORDER BY album ASC
        """,
    )
    fun getAllAlbums(): Flow<List<Album>>

    @Query(
        """
        SELECT albumArtist AS name, COUNT(*) AS songCount, COUNT(DISTINCT albumId) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = songs_resolved.artist
                    AND s2.albumArtUri IS NOT NULL
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs_resolved
        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
        GROUP BY name
        ORDER BY name ASC
        """,
    )
    fun getAllArtists(): Flow<List<Artist>>

    @Query(
        """
        SELECT albumArtist AS name, COUNT(*) AS songCount, COUNT(DISTINCT albumId) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = songs_resolved.artist
                    AND s2.albumArtUri IS NOT NULL
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs_resolved
        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
        WHERE albumArtist = :name
        GROUP BY name
        LIMIT 1
        """,
    )
    fun getArtistByName(name: String): Flow<Artist?>

    @Query(
        "SELECT * FROM songs_resolved WHERE albumId = :albumId " +
            "ORDER BY disc ASC, trackNumber ASC",
    )
    fun getSongsByAlbum(albumId: Long): Flow<List<Song>>

    @Query(
        "SELECT * FROM songs_resolved WHERE (artist = :artist OR albumArtist = :artist) " +
            "ORDER BY album ASC, disc ASC, trackNumber ASC",
    )
    fun getSongsByArtist(artist: String): Flow<List<Song>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(songs: List<Song>)

    /** Inserts only songs that don't already exist — preserves rating/playCount on existing rows. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertAllIgnore(songs: List<Song>)

    @Query("DELETE FROM songs")
    suspend fun deleteAll()

    /**
     * Hard-deletes the given rows. Used for one thing only: the old row of a successful re-link,
     * whose user data and both child tables have already been moved to the new id (decision 6).
     * Deleting rather than tombstoning is what keeps tombstone growth bounded -- a whole-library
     * re-index then produces re-links, not one tombstone per track.
     *
     * Callers chunk `ids` to stay under SQLite's bound-variable limit; see R7.
     */
    @Query("DELETE FROM songs WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)

    /**
     * Starts a miss streak: stamps `firstMissedAt` on rows absent from this scan. The row stays
     * live and visible -- nothing is hidden on a first miss, because removable and transient
     * storage routinely drops out for a scan or two.
     *
     * Only stamps rows not already carrying a stamp, so a continuing streak keeps measuring from
     * when the file actually went missing rather than resetting on every scan.
     */
    @Query("UPDATE songs SET firstMissedAt = :at WHERE id IN (:ids) AND firstMissedAt = 0")
    suspend fun markMissing(
        ids: List<Long>,
        at: Long,
    )

    /**
     * Tombstones rows whose miss streak has outlived the grace period. `lastModified` moves too,
     * so the change is visible to sync's last-write-wins comparison.
     */
    @Query("UPDATE songs SET deletedAt = :at, lastModified = :at WHERE id IN (:ids)")
    suspend fun softDeleteSongs(
        ids: List<Long>,
        at: Long,
    )

    /**
     * Ends a miss streak and resurrects a tombstone: a row the scanner reports again is alive
     * again, with its play count and rating intact. The scanner is the single source of truth
     * for existence, so this is the only way back from a tombstone.
     */
    @Query("UPDATE songs SET firstMissedAt = 0, deletedAt = 0 WHERE id IN (:ids)")
    suspend fun clearMissing(ids: List<Long>)

    @Query(
        """
        UPDATE songs SET
            title        = :title,
            artist       = :artist,
            albumArtist  = :albumArtist,
            album        = :album,
            albumId      = :albumId,
            duration     = :duration,
            trackNumber  = :trackNumber,
            disc         = :disc,
            year         = :year,
            dateAdded    = :dateAdded,
            contentUri   = :contentUri,
            albumArtUri  = :albumArtUri,
            displayName  = :displayName
        WHERE id = :id
        """,
    )
    suspend fun updateAudioMetadata(
        id: Long,
        title: String,
        artist: String,
        albumArtist: String,
        album: String,
        albumId: Long,
        duration: Long,
        trackNumber: Int,
        disc: Int,
        year: Int,
        dateAdded: Long,
        contentUri: String?,
        albumArtUri: String?,
        displayName: String,
    )

    @Query(
        """
        UPDATE songs SET 
            playCount = playCount + 1, 
            lastPlayed = :playedAt, 
            lastModified = :modifiedAt 
        WHERE id = :songId
        """,
    )
    suspend fun incrementPlayCount(
        songId: Long,
        playedAt: Long,
        modifiedAt: Long = playedAt,
    )

    @Query("UPDATE songs SET rating = :rating, lastModified = :modifiedAt WHERE id = :songId")
    suspend fun setRating(
        songId: Long,
        rating: Int,
        modifiedAt: Long,
    )

    fun getFavoriteSongs(): Flow<List<Song>> = getSongsByMinRating()

    @Query(
        "SELECT * FROM songs_resolved WHERE rating >= :minRating " +
            "ORDER BY rating DESC, title ASC",
    )
    fun getSongsByMinRating(minRating: Int = 4): Flow<List<Song>>

    @Query(
        "SELECT * FROM songs_resolved WHERE playCount > 0 " +
            "ORDER BY playCount DESC LIMIT :limit",
    )
    fun getMostPlayedSongs(limit: Int = 50): Flow<List<Song>>

    @Query("SELECT rating FROM songs_resolved WHERE id = :songId")
    fun getRating(songId: Long): Flow<Int?>

    @Query(
        """
        UPDATE songs SET
            playCount = :playCount,
            rating = :rating,
            lastPlayed = :playedAt,
            lastModified = :modifiedAt
        WHERE id = :songId
    """,
    )
    suspend fun applySyncDelta(
        songId: Long,
        playCount: Int,
        rating: Int,
        playedAt: Long,
        modifiedAt: Long,
    )

    @Query("UPDATE songs SET hiddenAt = :at WHERE id = :id")
    suspend fun setHiddenAt(
        id: Long,
        at: Long,
    )

    @Query("UPDATE songs SET hiddenAt = :at, lastModified = :modifiedAt WHERE id = :id")
    suspend fun setHidden(
        id: Long,
        at: Long,
        modifiedAt: Long,
    )

    @Query(
        "UPDATE songs SET hiddenAt = :at, lastModified = :modifiedAt WHERE albumId = :albumId AND deletedAt = 0",
    )
    suspend fun hideAllInAlbum(
        albumId: Long,
        at: Long,
        modifiedAt: Long,
    )

    @Query(
        "UPDATE songs SET hiddenAt = :at, lastModified = :modifiedAt WHERE (artist = :name OR albumArtist = :name) AND deletedAt = 0",
    )
    suspend fun hideAllForArtist(
        name: String,
        at: Long,
        modifiedAt: Long,
    )

    @Query("SELECT * FROM songs WHERE hiddenAt != 0 AND deletedAt = 0 ORDER BY title ASC")
    fun getHiddenSongs(): Flow<List<Song>>

    @Query(
        """
            SELECT * FROM songs_resolved
            WHERE (title LIKE '%' || :query || '%' OR
                   artist LIKE '%' || :query || '%' OR
                   album LIKE '%' || :query || '%')
            ORDER BY title ASC
            """,
    )
    fun searchSongs(query: String): Flow<List<Song>>

    @Query(
        """
        SELECT albumId AS id, album AS name, artist, COUNT(*) AS songCount, albumArtUri
        FROM songs_resolved
        WHERE (album LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%')
        GROUP BY albumId
        ORDER BY album ASC
    """,
    )
    fun searchAlbums(query: String): Flow<List<Album>>

    /**
     * Mirrors [getAllArtists]'s population exactly -- grouped by `albumArtist`, not `artist`
     * (task 25b). The two used to disagree: `getAllArtists` groups album-artists while this
     * grouped and filtered on the unrelated `artist` column, so filtering the Artists tab
     * silently changed what an artist *was* -- `n` could exceed `N`, compilation/featured
     * artists appeared only while a filter was active, and a result could resolve to a
     * `getArtistByName` lookup (`WHERE albumArtist = :name`) that returned null.
     */
    @Query(
        """
        SELECT albumArtist AS name, COUNT(*) AS songCount, COUNT(DISTINCT albumId) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = songs_resolved.artist
                    AND s2.albumArtUri IS NOT NULL
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs_resolved
        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
        WHERE albumArtist LIKE '%' || :query || '%'
        GROUP BY name
        ORDER BY artist ASC
    """,
    )
    fun searchArtists(query: String): Flow<List<Artist>>

    @Query(
        """
        SELECT albumId AS id, album AS name, albumArtist as artist, COUNT(*) AS songCount, albumArtUri
        FROM songs_resolved
        WHERE (artist = :artist OR albumArtist = :artist)
        GROUP BY albumId
        ORDER BY album ASC
    """,
    )
    fun getAlbumsByArtist(artist: String): Flow<List<Album>>
}
