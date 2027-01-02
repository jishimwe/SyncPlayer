package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.flow.Flow

interface SongRepository {
    fun getSongById(id: Long): Flow<Song?>

    fun getSongsByIds(idList: List<Long>): Flow<List<Song>>

    fun getAllSongs(): Flow<List<Song>>

    /** Unfiltered total song count — the `N` denominator for the library strip's `n of N`. */
    fun getSongCount(): Flow<Int>

    /** Unfiltered total album count, `(album, albumArtist)` groups to match [getAllAlbums]. */
    fun getAlbumCount(): Flow<Int>

    /** Unfiltered total artist count, `GROUP BY albumArtist` to match [getAllArtists]. */
    fun getArtistCount(): Flow<Int>

    fun getAllAlbums(): Flow<List<Album>>

    fun getAllArtists(): Flow<List<Artist>>

    fun getArtistByName(name: String): Flow<Artist?>

    /** One album tile's songs in disc-then-track order -- see [AlbumKey]. */
    fun getSongsByAlbum(key: AlbumKey): Flow<List<Song>>

    /**
     * Legacy: the union of every album group [albumId] belongs to. Only for Android Auto media ids
     * minted before albums were keyed (#129); everything else uses the [AlbumKey] overload.
     */
    fun getSongsByLegacyAlbumId(albumId: Long): Flow<List<Song>>

    fun getSongsByArtist(artist: String): Flow<List<Song>>

    fun getAlbumsByArtist(artist: String): Flow<List<Album>>

    suspend fun incrementPlayCount(songId: Long)

    suspend fun setRating(
        songId: Long,
        rating: Rating,
    )

    /**
     * Gives every song in [songIds] the same [rating], all or nothing, and returns what they had
     * before so [restoreRatings] can put it back (#215).
     */
    suspend fun setRatings(
        songIds: List<Long>,
        rating: Rating,
    ): RatingBatch

    /**
     * Undoes [setRatings]: each song gets its own old rating back, as a newer edit for sync. A song
     * that was rated again since keeps its newer rating.
     */
    suspend fun restoreRatings(batch: RatingBatch)

    fun getFavoriteSongs(): Flow<List<Song>>

    fun getMostPlayedSongs(): Flow<List<Song>>

    fun getRecentlyPlayed(): Flow<List<Song>>

    fun getRating(songId: Long): Flow<Rating>

    fun getSongsByMinRating(minRating: Rating): Flow<List<Song>>

    suspend fun recordListeningEvent(songId: Long)

    suspend fun refreshLibrary()

    fun searchSongs(query: String): Flow<List<Song>>

    fun searchAlbums(query: String): Flow<List<Album>>

    fun searchArtists(query: String): Flow<List<Artist>>

    fun getRecentlyPlayedAlbums(): Flow<List<Album>>

    fun getRecentlyPlayedArtists(): Flow<List<Artist>>

    // Library hygiene (B5, #93). No UI yet -- Phase 6.

    /**
     * Sets the song's tag override. A null or blank field means "no override for this column";
     * with every field empty the override is cleared, like [clearSongTagOverride].
     */
    suspend fun setSongTagOverride(
        songId: Long,
        title: String? = null,
        artist: String? = null,
        albumArtist: String? = null,
        album: String? = null,
    )

    suspend fun clearSongTagOverride(songId: Long)

    suspend fun hideSong(songId: Long)

    suspend fun unhideSong(songId: Long)

    /** Hides every song of the album tile [key] identifies. */
    suspend fun hideAlbum(key: AlbumKey)

    suspend fun unhideAlbum(key: AlbumKey)

    /** Hides every song artist detail lists under [name]. */
    suspend fun hideArtist(name: String)

    suspend fun unhideArtist(name: String)

    suspend fun mergeArtist(
        variant: String,
        canonical: String,
    )

    /**
     * Makes [name] its own artist again: undoes its merges in every spelling, also one that a newer
     * opposite merge hides. Writes nothing for a name that is not merged.
     */
    suspend fun unmergeArtist(name: String)

    fun getArtistAliases(): Flow<List<ArtistAliasEntity>>

    fun getHiddenSongs(): Flow<List<Song>>

    fun getSongOverride(songId: Long): Flow<SongOverrideEntity?>
}
