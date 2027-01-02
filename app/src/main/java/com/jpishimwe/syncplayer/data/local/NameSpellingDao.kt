package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.Query
import androidx.room.Transaction
import com.jpishimwe.syncplayer.model.AlbumSpelling
import com.jpishimwe.syncplayer.model.ArtistSpelling
import com.jpishimwe.syncplayer.model.LibraryNames
import com.jpishimwe.syncplayer.model.SpellingMap
import kotlinx.coroutines.flow.Flow

private const val SPELLED_ARTIST_SQL =
    "COALESCE((SELECT shown FROM artist_spelling WHERE raw = :artist), :artist)"

private const val SPELLED_ALBUM_ARTIST_SQL =
    "COALESCE((SELECT shown FROM artist_spelling WHERE raw = :albumArtist), :albumArtist)"

/**
 * The name now shown for the bound `:artist`, so that a name saved earlier -- in a navigation
 * route or an Android Auto node -- still finds its songs after another spelling won (#168) or after
 * it was merged into another artist (#154). Spelling first, then the merge, as `songs_resolved`
 * does it. Inside the query rather than looked up before it, so the two can never disagree.
 */
const val SHOWN_ARTIST_SQL =
    "COALESCE((SELECT canonical FROM artist_alias WHERE deletedAt = 0 " +
        "AND variant = $SPELLED_ARTIST_SQL), $SPELLED_ARTIST_SQL)"

/** As [SHOWN_ARTIST_SQL], for the bound `:albumArtist` of an album key. */
const val SHOWN_ALBUM_ARTIST_SQL =
    "COALESCE((SELECT canonical FROM artist_alias WHERE deletedAt = 0 " +
        "AND variant = $SPELLED_ALBUM_ARTIST_SQL), $SPELLED_ALBUM_ARTIST_SQL)"

/** As [SHOWN_ARTIST_SQL], for the bound `:album` by `:albumArtist`. */
const val SHOWN_ALBUM_SQL =
    "COALESCE((SELECT shown FROM album_spelling WHERE raw = :album " +
        "AND albumArtist = $SHOWN_ALBUM_ARTIST_SQL), :album)"

/** The derived spelling tables (#168) and the names they are derived from. */
@Dao
interface NameSpellingDao {
    /**
     * Every combination of names the live songs carry, overrides applied and aliases not. Reads
     * the raw tables, never `songs_resolved`, which already shows the outcome.
     */
    @Query(
        """
        SELECT COALESCE(o.artist, s.artist) AS artist,
               COALESCE(o.albumArtist, s.albumArtist) AS albumArtist,
               COALESCE(o.album, s.album) AS album,
               s.hiddenAt = 0 AS visible,
               COUNT(*) AS songs
        FROM songs s
        LEFT JOIN song_override o ON o.songId = s.id AND o.deletedAt = 0
        WHERE s.deletedAt = 0
        GROUP BY 1, 2, 3, 4
        """,
    )
    fun getLibraryNames(): Flow<List<LibraryNames>>

    @Query("SELECT * FROM artist_spelling")
    suspend fun getArtistSpellings(): List<ArtistSpelling>

    @Query("SELECT * FROM album_spelling")
    suspend fun getAlbumSpellings(): List<AlbumSpelling>

    @Query("DELETE FROM artist_spelling")
    suspend fun clearArtistSpellings()

    @Query("DELETE FROM album_spelling")
    suspend fun clearAlbumSpellings()

    @Insert
    suspend fun insertArtistSpellings(rows: List<ArtistSpelling>)

    @Insert
    suspend fun insertAlbumSpellings(rows: List<AlbumSpelling>)

    /**
     * Makes the tables hold exactly [map], in one transaction so that no reader sees a half-built
     * map. Writes nothing when they already do. Returns whether it wrote.
     */
    @Transaction
    suspend fun replaceAll(map: SpellingMap): Boolean {
        val stored = SpellingMap(getArtistSpellings().toSet(), getAlbumSpellings().toSet())
        if (stored == map) return false
        clearArtistSpellings()
        clearAlbumSpellings()
        insertArtistSpellings(map.artists.toList())
        insertAlbumSpellings(map.albums.toList())
        return true
    }
}
