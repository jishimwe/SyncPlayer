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
    /**
     * Deliberately sees hidden rows too (#147): this is the live lookup behind Now Playing.
     * Hiding the currently-playing song must not blank its title/artist mid-track.
     */
    @Query("SELECT * FROM songs_resolved WHERE id = :id")
    fun getSongById(id: Long): Flow<Song?>

    @Query("SELECT * FROM songs_resolved WHERE id IN (:idList)")
    fun getSongsByIds(idList: List<Long>): Flow<List<Song>>

    @Query("SELECT * FROM songs_resolved WHERE hiddenAt = 0 ORDER BY title ASC")
    fun getAllSongs(): Flow<List<Song>>

    /**
     * Live rows, **including hidden ones** (#146). This is `SyncOrchestrator`'s call site in
     * both directions: `push` stops uploading documents for songs that no longer exist and must
     * still see a hidden song to sync its `hiddenAt`, and `pull` builds its fingerprint map from
     * live rows so a tombstone cannot be resurrected by sync behind the reconciler's back.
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

    /** The library strip's `n of N` count (task 14c) -- visible songs only. */
    @Query("SELECT COUNT(*) FROM songs_resolved WHERE hiddenAt = 0")
    fun getSongCount(): Flow<Int>

    /**
     * Whether [com.jpishimwe.syncplayer.data.sync.SyncOrchestrator.push] would upload any song
     * metadata for [lastSync] — mirrors that method's predicate exactly (including the
     * first-sync special case) without loading every row to answer a boolean (#94). Sees hidden
     * rows too (#146), same reasoning as [getAllSongsList].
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

    /** Mirrors [getAllAlbums]'s `GROUP BY album, albumArtist` so the denominator matches the list. */
    @Query(
        "SELECT COUNT(*) FROM (SELECT 1 FROM songs_resolved WHERE hiddenAt = 0 " +
            "GROUP BY album, albumArtist)",
    )
    fun getAlbumCount(): Flow<Int>

    /** Mirrors [getAllArtists]'s `GROUP BY albumArtist AS name`, not the unrelated `artist` column. */
    @Query("SELECT COUNT(DISTINCT albumArtist) FROM songs_resolved WHERE hiddenAt = 0")
    fun getArtistCount(): Flow<Int>

    /**
     * Grouped by the *resolved* `(album, albumArtist)`, not `albumId` (B12, #129). MediaStore
     * assigns several `albumId`s to one album -- measured on a real 1,330-song library, 29 album
     * titles across 134 songs, including one carrying three ids with overlapping discs. `id` is
     * therefore the lowest member `albumId`, a stable representative for navigation, and
     * [getSongsByAlbum] resolves it back to the whole group.
     *
     * Art is picked by lowest `(disc, trackNumber)` among rows that actually have art, so the
     * choice is deterministic across rescans and a member with no art cannot blank the tile.
     */
    @Query(
        """
        SELECT MIN(albumId) AS id, album AS name, artist, COUNT(*) AS songCount,
               (SELECT s2.albumArtUri FROM songs_resolved s2
                WHERE s2.album = songs_resolved.album
                AND s2.albumArtist = songs_resolved.albumArtist
                AND s2.albumArtUri IS NOT NULL
                AND s2.hiddenAt = 0
                ORDER BY s2.disc ASC, s2.trackNumber ASC LIMIT 1) AS albumArtUri
        FROM songs_resolved
        WHERE hiddenAt = 0
        GROUP BY album, albumArtist
        ORDER BY album ASC
        """,
    )
    fun getAllAlbums(): Flow<List<Album>>

    @Query(
        """
        SELECT albumArtist AS name, COUNT(*) AS songCount, COUNT(DISTINCT album) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = songs_resolved.artist
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.hiddenAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs_resolved
        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
        WHERE hiddenAt = 0
        GROUP BY name
        ORDER BY name ASC
        """,
    )
    fun getAllArtists(): Flow<List<Artist>>

    @Query(
        """
        SELECT albumArtist AS name, COUNT(*) AS songCount, COUNT(DISTINCT album) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = songs_resolved.artist
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.hiddenAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs_resolved
        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
        WHERE albumArtist = :name AND hiddenAt = 0
        GROUP BY name
        LIMIT 1
        """,
    )
    fun getArtistByName(name: String): Flow<Artist?>

    /**
     * Takes the representative `albumId` from [getAllAlbums] and returns the whole grouped album,
     * not just that one id's share of it (B12, #129). Without this an album MediaStore split
     * across three ids opens showing a third of its tracks.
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
        "SELECT * FROM songs_resolved WHERE (artist = :artist OR albumArtist = :artist) " +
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

    fun getFavoriteSongs(): Flow<List<Song>> = getSongsByMinRating()

    @Query(
        "SELECT * FROM songs_resolved WHERE rating >= :minRating AND hiddenAt = 0 " +
            "ORDER BY rating DESC, title ASC",
    )
    fun getSongsByMinRating(minRating: Int = 4): Flow<List<Song>>

    @Query(
        "SELECT * FROM songs_resolved WHERE playCount > 0 AND hiddenAt = 0 " +
            "ORDER BY playCount DESC LIMIT :limit",
    )
    fun getMostPlayedSongs(limit: Int = 50): Flow<List<Song>>

    /** Deliberately sees hidden rows too (#147) -- same live-lookup reasoning as [getSongById]. */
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

    /**
     * Covers the whole grouped album, not one `albumId`'s share of it (B12, #129) -- otherwise
     * "hide all" on an album MediaStore split across three ids hides a third of it.
     *
     * Matches on the *base* table rather than `songs_resolved`: album membership is a base-table
     * property, only display columns need resolving, and this method must also be able to
     * un-hide (`at = 0`).
     */
    @Query(
        """
        UPDATE songs SET hiddenAt = :at, lastModified = :modifiedAt
        WHERE deletedAt = 0 AND EXISTS (
            SELECT 1 FROM songs r
            WHERE r.albumId = :albumId
            AND r.album = songs.album
            AND r.albumArtist = songs.albumArtist
        )
        """,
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
            WHERE hiddenAt = 0 AND (title LIKE '%' || :query || '%' OR
                   artist LIKE '%' || :query || '%' OR
                   album LIKE '%' || :query || '%')
            ORDER BY title ASC
            """,
    )
    fun searchSongs(query: String): Flow<List<Song>>

    @Query(
        """
        SELECT MIN(albumId) AS id, album AS name, artist, COUNT(*) AS songCount,
               (SELECT s2.albumArtUri FROM songs_resolved s2
                WHERE s2.album = songs_resolved.album
                AND s2.albumArtist = songs_resolved.albumArtist
                AND s2.albumArtUri IS NOT NULL
                AND s2.hiddenAt = 0
                ORDER BY s2.disc ASC, s2.trackNumber ASC LIMIT 1) AS albumArtUri
        FROM songs_resolved
        WHERE hiddenAt = 0 AND (album LIKE '%' || :query || '%' OR artist LIKE '%' || :query || '%')
        GROUP BY album, albumArtist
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
        SELECT albumArtist AS name, COUNT(*) AS songCount, COUNT(DISTINCT album) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs_resolved s2
                    WHERE s2.artist = songs_resolved.artist
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.hiddenAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs_resolved
        LEFT JOIN artist_images ai ON ai.artistName = songs_resolved.albumArtist
        WHERE hiddenAt = 0 AND albumArtist LIKE '%' || :query || '%'
        GROUP BY name
        ORDER BY artist ASC
    """,
    )
    fun searchArtists(query: String): Flow<List<Artist>>

    @Query(
        """
        SELECT MIN(albumId) AS id, album AS name, albumArtist as artist, COUNT(*) AS songCount,
               (SELECT s2.albumArtUri FROM songs_resolved s2
                WHERE s2.album = songs_resolved.album
                AND s2.albumArtist = songs_resolved.albumArtist
                AND s2.albumArtUri IS NOT NULL
                AND s2.hiddenAt = 0
                ORDER BY s2.disc ASC, s2.trackNumber ASC LIMIT 1) AS albumArtUri
        FROM songs_resolved
        WHERE (artist = :artist OR albumArtist = :artist) AND hiddenAt = 0
        GROUP BY album, albumArtist
        ORDER BY album ASC
    """,
    )
    fun getAlbumsByArtist(artist: String): Flow<List<Album>>
}
