package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.model.albumKey
import com.jpishimwe.syncplayer.model.inAlbumOrder
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map

class FakeSongRepository : SongRepository {
    val songsFlow = MutableStateFlow<List<Song>>(emptyList())
    val albumsFlow = MutableStateFlow<List<Album>>(emptyList())
    val artistsFlow = MutableStateFlow<List<Artist>>(emptyList())

    /** The live merges. [mergeArtist] and [unmergeArtist] write here and change no song. */
    val aliasesFlow = MutableStateFlow<List<ArtistAliasEntity>>(emptyList())

    // Unfiltered totals (14c) — deliberately independent of songsFlow/albumsFlow/artistsFlow so
    // tests can make `n` (the filtered list size) diverge from `N` (these counts) the same way
    // the real DAO queries diverge from the already-filtered Loaded.songs list.
    val songCountFlow = MutableStateFlow(0)
    val albumCountFlow = MutableStateFlow(0)
    val artistCountFlow = MutableStateFlow(0)
    val songsByIdsFlow = MutableStateFlow<List<Song>>(emptyList())
    val songById = MutableStateFlow<Song?>(null)
    val favoritesFlow = MutableStateFlow<List<Song>>(emptyList())
    val mostPlayedFlow = MutableStateFlow<List<Song>>(emptyList())
    val recentlyPlayedFlow = MutableStateFlow<List<Song>>(emptyList())
    private val ratingsMap = MutableStateFlow<Map<Long, Rating>>(emptyMap())

    var getAllSongsCallCount = 0
    var searchSongsCallCount = 0
    var searchAlbumsCallCount = 0
    var searchArtistsCallCount = 0

    /** What a song search finds. Null finds every song. */
    var songMatches: List<Song>? = null

    /** What the three searches were asked for, in call order. */
    val searchedQueries = mutableListOf<String>()

    var refreshError: Exception? = null
    var refreshCallCount = 0
    var refreshGate: CompletableDeferred<Unit>? = null
    var setRatingCallCount = 0
    var lastSetRatingSongId: Long? = null
    var lastSetRating: Rating? = null
    var lastRequestedSongId: Long? = null
    val setRatingsCalls = mutableListOf<Pair<List<Long>, Rating>>()
    val restoredBatches = mutableListOf<RatingBatch>()
    var setRatingsGate: CompletableDeferred<Unit>? = null
    var incrementPlayCountCallCount = 0
    var lastIncrementPlayCountSongId: Long? = null
    var recordListeningEventCallCount = 0

    fun setRatingForSong(
        songId: Long,
        rating: Rating,
    ) {
        ratingsMap.value = ratingsMap.value + (songId to rating)
    }

    override fun getSongsByIds(idList: List<Long>): Flow<List<Song>> = songsByIdsFlow

    override fun getSongById(id: Long): Flow<Song?> {
        lastRequestedSongId = id
        return songById
    }

    override fun getAllSongs(): Flow<List<Song>> {
        getAllSongsCallCount++
        return songsFlow
    }

    override fun getSongCount(): Flow<Int> = songCountFlow

    override fun getAlbumCount(): Flow<Int> = albumCountFlow

    override fun getArtistCount(): Flow<Int> = artistCountFlow

    override fun getAllAlbums(): Flow<List<Album>> = albumsFlow

    override fun getAllArtists(): Flow<List<Artist>> = artistsFlow

    override fun getArtistByName(name: String): Flow<Artist?> =
        artistsFlow.map { list ->
            list.find {
                it.name ==
                    name
            }
        }

    override fun getSongsByAlbum(key: AlbumKey): Flow<List<Song>> =
        MutableStateFlow(songsFlow.value.filter { it.albumKey == key }.inAlbumOrder())

    override fun getSongsByLegacyAlbumId(albumId: Long): Flow<List<Song>> =
        MutableStateFlow(songsFlow.value.filter { it.albumId == albumId })

    override fun getSongsByArtist(artist: String): Flow<List<Song>> =
        MutableStateFlow(
            songsFlow.value.filter {
                it.artist ==
                    artist
            },
        )

    override suspend fun incrementPlayCount(songId: Long) {
        incrementPlayCountCallCount++
        lastIncrementPlayCountSongId = songId
    }

    override suspend fun setRating(
        songId: Long,
        rating: Rating,
    ) {
        setRatingCallCount++
        lastSetRatingSongId = songId
        lastSetRating = rating
    }

    /** Knows only the songs rated through [setRatingForSong], like rows in a table. */
    override suspend fun setRatings(
        songIds: List<Long>,
        rating: Rating,
    ): RatingBatch {
        setRatingsCalls += songIds to rating
        setRatingsGate?.await()
        val previous = ratingsMap.value.filterKeys { it in songIds }
        ratingsMap.value = ratingsMap.value + previous.mapValues { rating }
        return RatingBatch(previous, rating, ratedAt = setRatingsCalls.size.toLong())
    }

    override suspend fun restoreRatings(batch: RatingBatch) {
        restoredBatches += batch
        ratingsMap.value = ratingsMap.value + batch.previous
    }

    override fun getFavoriteSongs(): Flow<List<Song>> = favoritesFlow

    override fun getMostPlayedSongs(): Flow<List<Song>> = mostPlayedFlow

    override fun getRecentlyPlayed(): Flow<List<Song>> = recentlyPlayedFlow

    override fun getRating(songId: Long): Flow<Rating> =
        ratingsMap.map { it[songId] ?: Rating.NONE }

    override fun getSongsByMinRating(minRating: Rating): Flow<List<Song>> = favoritesFlow

    override suspend fun recordListeningEvent(songId: Long) {
        recordListeningEventCallCount++
    }

    override suspend fun refreshLibrary() {
        refreshCallCount++
        refreshGate?.await()
        refreshError?.let { throw it }
    }

    override fun searchSongs(query: String): Flow<List<Song>> {
        searchSongsCallCount++
        searchedQueries += query
        return songsFlow.map { songs -> songMatches ?: songs }
    }

    override fun searchAlbums(query: String): Flow<List<Album>> {
        searchAlbumsCallCount++
        searchedQueries += query
        return albumsFlow
    }

    override fun searchArtists(query: String): Flow<List<Artist>> {
        searchArtistsCallCount++
        searchedQueries += query
        return artistsFlow
    }

    override fun getAlbumsByArtist(artist: String): Flow<List<Album>> = albumsFlow

    override fun getRecentlyPlayedAlbums(): Flow<List<Album>> = albumsFlow

    override fun getRecentlyPlayedArtists(): Flow<List<Artist>> = artistsFlow

    // Library hygiene stubs (B5, #93)
    override suspend fun setSongTagOverride(
        songId: Long,
        title: String?,
        artist: String?,
        albumArtist: String?,
        album: String?,
    ) {}

    override suspend fun clearSongTagOverride(songId: Long) {}

    override suspend fun hideSong(songId: Long) {}

    override suspend fun unhideSong(songId: Long) {}

    override suspend fun hideAlbum(key: AlbumKey) {}

    override suspend fun unhideAlbum(key: AlbumKey) {}

    override suspend fun hideArtist(name: String) {}

    override suspend fun unhideArtist(name: String) {}

    override suspend fun mergeArtist(
        variant: String,
        canonical: String,
    ) {
        aliasesFlow.value =
            aliasesFlow.value.filter { it.variant != variant } +
            ArtistAliasEntity(variant, canonical, lastModified = 1)
    }

    override suspend fun unmergeArtist(name: String) {
        val folded = NameSpellings.fold(name)
        aliasesFlow.value = aliasesFlow.value.filter { NameSpellings.fold(it.variant) != folded }
    }

    override fun getArtistAliases(): Flow<List<ArtistAliasEntity>> = aliasesFlow

    override fun getHiddenSongs(): Flow<List<Song>> = MutableStateFlow(emptyList())

    override fun getSongOverride(songId: Long): Flow<SongOverrideEntity?> = MutableStateFlow(null)
}
