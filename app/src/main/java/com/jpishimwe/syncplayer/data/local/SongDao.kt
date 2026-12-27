package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import com.jpishimwe.syncplayer.model.Song
import kotlinx.coroutines.flow.Flow

@Dao
interface SongDao {
    /**
     * Deliberately sees hidden rows too (#147): this is the live lookup behind Now Playing, and
     * hiding the playing song must not blank its title and artwork mid-track.
     */
    @Query("SELECT * FROM songs_resolved WHERE id = :id")
    fun getSongById(id: Long): Flow<Song?>

    /** Restores a saved queue, so it sees hidden rows too -- same reasoning as [getSongById]. */
    @Query("SELECT * FROM songs_resolved WHERE id IN (:idList)")
    fun getSongsByIds(idList: List<Long>): Flow<List<Song>>

    @Query("SELECT * FROM songs_resolved WHERE hiddenAt = 0 ORDER BY title ASC")
    fun getAllSongs(): Flow<List<Song>>

    /**
     * Every row including tombstones -- the reconciler's view. Tombstones are re-link candidates
     * and their miss streaks may need clearing, so it must see what sync's
     * [SongSyncDao.getLiveRows] hides.
     */
    @Query("SELECT * FROM songs")
    suspend fun getAllSongRowsIncludingDeleted(): List<Song>

    /** Unfiltered totals for the library strip's `n of N` count (task 14c) -- visible songs. */
    @Query("SELECT COUNT(*) FROM songs_resolved WHERE hiddenAt = 0")
    fun getSongCount(): Flow<Int>

    /**
     * One album tile's songs, by its [com.jpishimwe.syncplayer.model.AlbumKey] (B12, #129): the
     * resolved `(album, albumArtist)` pair `album_summaries` groups on, so this returns exactly
     * what the tile counts -- never one `albumId`'s share of it, and never the union of two tiles
     * that happen to share an `albumId`.
     */
    @Query(
        """
        SELECT * FROM songs_resolved
        WHERE hiddenAt = 0 AND album = $SHOWN_ALBUM_SQL AND albumArtist = $SHOWN_ALBUM_ARTIST_SQL
        ORDER BY disc ASC, trackNumber ASC
        """,
    )
    fun getSongsByAlbumKey(
        album: String,
        albumArtist: String,
    ): Flow<List<Song>>

    /**
     * Every album group any row carrying [albumId] belongs to. **Legacy only**: Android Auto
     * clients can still hold `album:<long>` media ids from before albums were keyed (#129), and
     * this resolves them. Where one `albumId` spans two groups it returns their union, which is
     * why nothing else may use it -- use [getSongsByAlbumKey].
     */
    @Query(
        """
        SELECT * FROM songs_resolved
        WHERE hiddenAt = 0 AND EXISTS (
            SELECT 1 FROM songs_resolved r
            WHERE r.albumId = :albumId
            AND r.album = songs_resolved.album
            AND r.albumArtist = songs_resolved.albumArtist
        )
        ORDER BY disc ASC, trackNumber ASC
        """,
    )
    fun getSongsByAlbum(albumId: Long): Flow<List<Song>>

    @Query(
        "SELECT * FROM songs_resolved WHERE $SHOWN_ARTIST_SQL IN (artist, albumArtist) " +
            "AND hiddenAt = 0 ORDER BY album ASC, disc ASC, trackNumber ASC",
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

    @Query(
        "SELECT * FROM songs_resolved WHERE rating >= :minRating AND hiddenAt = 0 " +
            "ORDER BY rating DESC, title ASC",
    )
    fun getSongsByMinRating(minRating: Int): Flow<List<Song>>

    @Query(
        "SELECT * FROM songs_resolved WHERE playCount > 0 AND hiddenAt = 0 " +
            "ORDER BY playCount DESC LIMIT :limit",
    )
    fun getMostPlayedSongs(limit: Int = 50): Flow<List<Song>>

    /** Deliberately sees hidden rows too (#147) -- the same live lookup as [getSongById]. */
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

    /**
     * Writes the hidden group verbatim -- the flag and its own clock -- without touching
     * `lastModified`. For carrying state across a re-link (#93), where no user edit happened.
     */
    @Query("UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt WHERE id = :id")
    suspend fun setHiddenAt(
        id: Long,
        at: Long,
        modifiedAt: Long,
    )

    /**
     * A user hide or un-hide (`at = 0`) of one song. Stamps the hidden group's own clock only --
     * never `lastModified`, which arbitrates rating, so a hide cannot win a rating conflict (#150).
     */
    @Query("UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt WHERE id = :id")
    suspend fun setHidden(
        id: Long,
        at: Long,
        modifiedAt: Long,
    )

    /**
     * Hides (or, with `at = 0`, un-hides) exactly what the album tile shows (N3): the resolved
     * `(album, albumArtist)` group, by key (B12, #129), overrides and aliases applied. Matching raw
     * tags would miss members regrouped by an override. The view keeps hidden rows, so this un-hides.
     */
    @Query(
        """
        UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt
        WHERE id IN (
            SELECT id FROM songs_resolved
            WHERE album = $SHOWN_ALBUM_SQL AND albumArtist = $SHOWN_ALBUM_ARTIST_SQL
        )
        """,
    )
    suspend fun hideAllInAlbum(
        album: String,
        albumArtist: String,
        at: Long,
        modifiedAt: Long,
    )

    /**
     * Hides (or un-hides) exactly what artist detail lists -- [getSongsByArtist]'s resolved
     * `artist OR albumArtist` match (N3). On a merged artist's canonical name this covers every
     * variant-tagged song, which a raw-tag match would miss.
     */
    @Query(
        """
        UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt
        WHERE id IN (
            SELECT id FROM songs_resolved WHERE $SHOWN_ARTIST_SQL IN (artist, albumArtist)
        )
        """,
    )
    suspend fun hideAllForArtist(
        artist: String,
        at: Long,
        modifiedAt: Long,
    )

    /**
     * The hygiene screen's hidden list (#152): resolved, so an overridden song lists under the
     * title the user gave it rather than the file's. The view keeps hidden rows, so this no
     * longer has to fall back to the raw table.
     */
    @Query("SELECT * FROM songs_resolved WHERE hiddenAt != 0 ORDER BY title ASC")
    fun getHiddenSongs(): Flow<List<Song>>

    @Query(
        """
            SELECT * FROM songs_resolved
            WHERE hiddenAt = 0
            AND (title LIKE '%' || :escapedQuery || '%' ESCAPE '\' OR
                 artist LIKE '%' || :escapedQuery || '%' ESCAPE '\' OR
                 album LIKE '%' || :escapedQuery || '%' ESCAPE '\')
            ORDER BY title ASC
            """,
    )
    fun searchSongs(escapedQuery: String): Flow<List<Song>>
}
