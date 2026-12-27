package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Query
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import kotlinx.coroutines.flow.Flow

/**
 * The library's album and artist tiles: every read over the `album_summaries` and
 * `artist_summaries` views (#158) and the counts that must agree with them. Split out of
 * [SongDao], which keeps the per-song reads and writes. Both views sit on `songs_resolved` with
 * their own `hiddenAt = 0` (#93), and albums group on the resolved `(album, albumArtist)`
 * (B12, #129) -- the counts and the `IN` matches below follow the same grouping.
 */
@Dao
interface LibrarySummaryDao {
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

    @Query("SELECT * FROM artist_summaries WHERE name = $SHOWN_ARTIST_SQL LIMIT 1")
    fun getArtistByName(artist: String): Flow<Artist?>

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
     * [searchAlbums] and [searchArtists] take text that has been through
     * [com.jpishimwe.syncplayer.util.escapedForLike], as [SongDao.searchSongs] does.
     *
     * The subquery ties a song to its tile by the tile's grouping key `(name, artist)`, not by
     * `id` (B12, #129): the tile's `id` is only its lowest member `albumId`, so `id IN (...)`
     * would miss every album whose matching track sits under another of its ids. `IN` rather than a
     * correlated `EXISTS`, so the library is read once and not once per album (#168).
     */
    @Query(
        """
        SELECT * FROM album_summaries a
        WHERE a.name LIKE '%' || :escapedQuery || '%' ESCAPE '\'
        OR (a.name, a.artist) IN (
            SELECT r.album, r.albumArtist FROM songs_resolved r
            WHERE r.hiddenAt = 0
            AND (r.artist LIKE '%' || :escapedQuery || '%' ESCAPE '\'
                OR r.albumArtist LIKE '%' || :escapedQuery || '%' ESCAPE '\')
        )
        ORDER BY a.name ASC
        """,
    )
    fun searchAlbums(escapedQuery: String): Flow<List<Album>>

    /**
     * Mirrors [getAllArtists]'s population and ordering exactly, because both now read the
     * same `artist_summaries` view -- they cannot drift the way the old hand-copied query
     * pair did (task 25b, then #158: `getAllArtists` ordered by the displayed `name`, this
     * ordered by the raw `artist` column, which wasn't even in its own projection).
     */
    @Query(
        """
        SELECT * FROM artist_summaries
        WHERE name LIKE '%' || :escapedQuery || '%' ESCAPE '\'
        ORDER BY name ASC
        """,
    )
    fun searchArtists(escapedQuery: String): Flow<List<Artist>>

    /**
     * Albums this artist appears on, whether as the album artist or a featured/guest track
     * artist -- broader than [SongDao.getSongsByArtist]'s song-level match. The match itself still has
     * to run over `songs_resolved` (a per-track `artist`/`albumArtist` test, not something a
     * post-`GROUP BY` view column can express); the projection for the matched albums comes
     * from `album_summaries` as usual, so `songCount` is always the album's real total rather
     * than just the count of this artist's own tracks within it (#158). Matched on the tile's
     * `(name, artist)` grouping key rather than its representative `id`, as in [searchAlbums].
     */
    @Query(
        """
        SELECT * FROM album_summaries a
        WHERE (a.name, a.artist) IN (
            SELECT r.album, r.albumArtist FROM songs_resolved r
            WHERE r.hiddenAt = 0 AND $SHOWN_ARTIST_SQL IN (r.artist, r.albumArtist)
        )
        ORDER BY a.name ASC
        """,
    )
    fun getAlbumsByArtist(artist: String): Flow<List<Album>>
}
