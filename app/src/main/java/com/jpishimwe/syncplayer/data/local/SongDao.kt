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
     * Live rows only. This is `SyncOrchestrator`'s call site in both directions: `push` stops
     * uploading documents for songs that no longer exist, and `pull` builds its fingerprint map
     * from live rows so a tombstone cannot be resurrected by sync behind the reconciler's back.
     * Resurrection stays the scanner's job -- it is the single source of truth for existence.
     *
     * Deliberately the raw `songs` table, hidden rows included, not `songs_resolved` (#93): sync
     * fingerprints these rows, and a fingerprint must come from the tags every device's scanner
     * sees identically, never from a local override or alias (#148). A hidden song still syncs
     * (#146) -- hiding is a browse filter, not an existence one.
     */
    @Query("SELECT * FROM songs WHERE deletedAt = 0")
    suspend fun getAllSongsList(): List<Song>

    /**
     * Every row including tombstones -- the reconciler's view. Tombstones are re-link candidates
     * and their miss streaks may need clearing, so it must see what [getAllSongsList] hides.
     */
    @Query("SELECT * FROM songs")
    suspend fun getAllSongRowsIncludingDeleted(): List<Song>

    /** Unfiltered totals for the library strip's `n of N` count (task 14c) -- visible songs. */
    @Query("SELECT COUNT(*) FROM songs_resolved WHERE hiddenAt = 0")
    fun getSongCount(): Flow<Int>

    /**
     * Whether [com.jpishimwe.syncplayer.data.sync.SyncOrchestrator.push] would upload any song
     * metadata for [lastSync] — mirrors that method's predicate exactly (including the
     * first-sync special case) without loading every row to answer a boolean (#94).
     */
    @Query(
        """
        SELECT EXISTS(
            SELECT 1 FROM songs
            WHERE deletedAt = 0
            AND (lastModified > :lastSync OR (:lastSync = 0 AND lastModified = 0))
        )
        """,
    )
    suspend fun hasPendingSongChanges(lastSync: Long): Boolean

    /**
     * Mirrors [Album]'s `album_summaries` view and its `GROUP BY album, albumArtist`, so the
     * denominator matches the album list.
     */
    @Query(
        "SELECT COUNT(*) FROM (SELECT 1 FROM songs_resolved WHERE hiddenAt = 0 " +
            "GROUP BY album, albumArtist)",
    )
    fun getAlbumCount(): Flow<Int>

    /**
     * Mirrors [Artist]'s `artist_summaries` view and its `GROUP BY albumArtist`, not the
     * unrelated `artist` column.
     */
    @Query("SELECT COUNT(DISTINCT albumArtist) FROM songs_resolved WHERE hiddenAt = 0")
    fun getArtistCount(): Flow<Int>

    /**
     * The album projection -- population, `artist` meaning and `GROUP BY` determinism -- lives
     * once, in the `album_summaries` view on [Album]. This is a plain order-over-the-view
     * read; see the class doc for what changed (#158).
     */
    @Query("SELECT * FROM album_summaries ORDER BY name ASC")
    fun getAllAlbums(): Flow<List<Album>>

    /** The artist projection lives once, in the `artist_summaries` view on [Artist] (#158). */
    @Query("SELECT * FROM artist_summaries ORDER BY name ASC")
    fun getAllArtists(): Flow<List<Artist>>

    @Query("SELECT * FROM artist_summaries WHERE name = :name LIMIT 1")
    fun getArtistByName(name: String): Flow<Artist?>

    /**
     * Takes the representative `albumId` from [getAllAlbums] and returns the whole grouped
     * album, not just that one id's share of it (B12, #129) -- without this an album MediaStore
     * split across three ids opens showing a third of its tracks.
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
     * A user hide or un-hide (`at = 0`) of one song. Stamps the hidden group's own clock and,
     * for now, `lastModified` too so sync's song branch picks the change up.
     */
    @Query(
        "UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt, " +
            "lastModified = :modifiedAt WHERE id = :id",
    )
    suspend fun setHidden(
        id: Long,
        at: Long,
        modifiedAt: Long,
    )

    /**
     * Hides (or, with `at = 0`, un-hides) exactly what the album tile shows (N3): the resolved
     * `(album, albumArtist)` group the representative [albumId] belongs to (B12, #129), overrides
     * and aliases applied. Matching raw tags instead would miss every member regrouped by an
     * override. `songs_resolved` keeps hidden rows, so the same query un-hides.
     */
    @Query(
        """
        UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt, lastModified = :modifiedAt
        WHERE id IN (
            SELECT s.id FROM songs_resolved s
            WHERE EXISTS (
                SELECT 1 FROM songs_resolved r
                WHERE r.albumId = :albumId
                AND r.album = s.album
                AND r.albumArtist = s.albumArtist
            )
        )
        """,
    )
    suspend fun hideAllInAlbum(
        albumId: Long,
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
        UPDATE songs SET hiddenAt = :at, hiddenModifiedAt = :modifiedAt, lastModified = :modifiedAt
        WHERE id IN (
            SELECT id FROM songs_resolved WHERE artist = :name OR albumArtist = :name
        )
        """,
    )
    suspend fun hideAllForArtist(
        name: String,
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
            AND (title LIKE '%' || :query || '%' OR
                 artist LIKE '%' || :query || '%' OR
                 album LIKE '%' || :query || '%')
            ORDER BY title ASC
            """,
    )
    fun searchSongs(query: String): Flow<List<Song>>

    /**
     * The projection comes from `album_summaries`, but the *match* deliberately reaches past it
     * into `songs_resolved` (#158). Collapsing the three copied album queries onto the view
     * narrowed this to `albumArtist` alone, which silently dropped a real affordance: typing a
     * guest performer or a compilation contributor used to surface the albums they play on, and
     * post-`GROUP BY` the view no longer carries a per-track `artist` to match against. The
     * subquery restores it -- the same shape [getAlbumsByArtist] uses, and for the same reason --
     * and matches both `artist` and `albumArtist`, so it is a superset of what either version
     * found alone.
     *
     * The subquery ties a song to its tile by the tile's grouping key `(name, artist)`, not by
     * `id` (B12, #129): the tile's `id` is only its lowest member `albumId`, so `id IN (...)`
     * would miss every album whose matching track sits under another of its ids.
     */
    @Query(
        """
        SELECT * FROM album_summaries a
        WHERE a.name LIKE '%' || :query || '%'
        OR EXISTS (
            SELECT 1 FROM songs_resolved r
            WHERE r.album = a.name AND r.albumArtist = a.artist AND r.hiddenAt = 0
            AND (r.artist LIKE '%' || :query || '%' OR r.albumArtist LIKE '%' || :query || '%')
        )
        ORDER BY a.name ASC
        """,
    )
    fun searchAlbums(query: String): Flow<List<Album>>

    /**
     * Mirrors [getAllArtists]'s population and ordering exactly, because both now read the
     * same `artist_summaries` view -- they cannot drift the way the old hand-copied query
     * pair did (task 25b, then #158: `getAllArtists` ordered by the displayed `name`, this
     * ordered by the raw `artist` column, which wasn't even in its own projection).
     */
    @Query(
        """
        SELECT * FROM artist_summaries
        WHERE name LIKE '%' || :query || '%'
        ORDER BY name ASC
        """,
    )
    fun searchArtists(query: String): Flow<List<Artist>>

    /**
     * Albums this artist appears on, whether as the album artist or a featured/guest track
     * artist -- broader than [getSongsByArtist]'s song-level match. The match itself still has
     * to run over `songs_resolved` (a per-track `artist`/`albumArtist` test, not something a
     * post-`GROUP BY` view column can express); the projection for the matched albums comes
     * from `album_summaries` as usual, so `songCount` is always the album's real total rather
     * than just the count of this artist's own tracks within it (#158). Matched on the tile's
     * `(name, artist)` grouping key rather than its representative `id`, as in [searchAlbums].
     */
    @Query(
        """
        SELECT * FROM album_summaries a
        WHERE EXISTS (
            SELECT 1 FROM songs_resolved r
            WHERE r.album = a.name AND r.albumArtist = a.artist AND r.hiddenAt = 0
            AND (r.artist = :artist OR r.albumArtist = :artist)
        )
        ORDER BY a.name ASC
        """,
    )
    fun getAlbumsByArtist(artist: String): Flow<List<Album>>
}
