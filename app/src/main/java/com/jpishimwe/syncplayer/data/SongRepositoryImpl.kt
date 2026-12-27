package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.LibrarySummaryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.data.local.SongRatingDao
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumKey
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.util.escapedForLike
import com.jpishimwe.syncplayer.util.logD
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import javax.inject.Inject

class SongRepositoryImpl
    @Inject
    constructor(
        private val songDao: SongDao,
        private val librarySummaryDao: LibrarySummaryDao,
        private val mediaStoreScanner: MediaStoreScanner,
        private val listeningHistoryDao: ListeningHistoryDao,
        private val reconciler: LibraryReconciler,
        private val artistAliasDao: ArtistAliasDao,
        private val songOverrideDao: SongOverrideDao,
        private val songRatingDao: SongRatingDao,
    ) : SongRepository {
        // #94: this repository is now a @Singleton shared by the app's own scan trigger and the
        // background sync worker. Without this, two concurrent refreshLibrary() calls could run
        // the reconciler's scan-and-write on interleaved threads against the same tables.
        private val refreshMutex = Mutex()

        override fun getSongById(id: Long): Flow<Song?> = songDao.getSongById(id)

        override fun getSongsByIds(idList: List<Long>): Flow<List<Song>> =
            songDao.getSongsByIds(idList)

        override fun getAllSongs(): Flow<List<Song>> = songDao.getAllSongs()

        override fun getSongCount(): Flow<Int> = songDao.getSongCount()

        override fun getAlbumCount(): Flow<Int> = librarySummaryDao.getAlbumCount()

        override fun getArtistCount(): Flow<Int> = librarySummaryDao.getArtistCount()

        override fun getAllAlbums(): Flow<List<Album>> = librarySummaryDao.getAllAlbums()

        override fun getAllArtists(): Flow<List<Artist>> = librarySummaryDao.getAllArtists()

        override fun getArtistByName(name: String): Flow<Artist?> =
            librarySummaryDao.getArtistByName(name)

        override fun getSongsByAlbum(key: AlbumKey): Flow<List<Song>> =
            songDao.getSongsByAlbumKey(key.album, key.albumArtist)

        override fun getSongsByLegacyAlbumId(albumId: Long): Flow<List<Song>> =
            songDao.getSongsByAlbum(albumId)

        override fun getSongsByArtist(artist: String): Flow<List<Song>> =
            songDao.getSongsByArtist(artist)

        override fun getAlbumsByArtist(artist: String): Flow<List<Album>> =
            librarySummaryDao.getAlbumsByArtist(artist)

        override suspend fun incrementPlayCount(songId: Long) {
            songDao.incrementPlayCount(songId, System.currentTimeMillis())
        }

        override suspend fun setRating(
            songId: Long,
            rating: Rating,
        ) {
            val now = System.currentTimeMillis()
            songDao.setRating(songId, rating.value, modifiedAt = now)
        }

        override suspend fun setRatings(
            songIds: List<Long>,
            rating: Rating,
        ): RatingBatch {
            val now = System.currentTimeMillis()
            val previous = songRatingDao.rateAll(songIds, rating.value, modifiedAt = now)
            return RatingBatch(previous.mapValues { Rating.fromInt(it.value) }, rating, now)
        }

        override suspend fun restoreRatings(batch: RatingBatch) {
            // Strictly later than the batch, even if the wall clock stood still or stepped back:
            // on another device the restored rating has to win over the one it undoes.
            val now = maxOf(System.currentTimeMillis(), batch.ratedAt + 1)
            songRatingDao.restoreAll(
                ratings = batch.previous.mapValues { it.value.value },
                batchRating = batch.rating.value,
                modifiedAt = now,
            )
        }

        // Faves is a rating threshold, not a stored flag (#97) -- the constant is the one place
        // that decides which ratings count.
        override fun getFavoriteSongs(): Flow<List<Song>> =
            songDao.getSongsByMinRating(Rating.FAVES_THRESHOLD.value)

        override fun getMostPlayedSongs(): Flow<List<Song>> = songDao.getMostPlayedSongs()

        override fun getRecentlyPlayed(): Flow<List<Song>> = listeningHistoryDao.getRecentlyPlayed()

        override fun getRating(songId: Long): Flow<Rating> =
            songDao.getRating(songId).map {
                Rating.fromInt(
                    it ?: 0,
                )
            }

        override fun getSongsByMinRating(minRating: Rating): Flow<List<Song>> =
            songDao
                .getSongsByMinRating(minRating.value)

        override suspend fun recordListeningEvent(songId: Long) {
            listeningHistoryDao.insertListeningHistory(
                ListeningHistoryEntity(songId = songId, playedAt = System.currentTimeMillis()),
            )
        }

        override suspend fun refreshLibrary() =
            refreshMutex.withLock {
                // #92's acceptance criterion is a wall-clock number on a real 1,376-track library;
                // no test in the suite can observe it, so the span is measured in production code
                // and read off logcat. Keep it around the whole scan-plus-write, not just the write.
                val startNs = System.nanoTime()
                // The scan stays outside reconcile() and outside its transaction (R5): it already
                // runs on Dispatchers.IO and must not hold a write transaction open for the
                // hundreds of milliseconds it takes on a real library.
                val songs = mediaStoreScanner.scanSongs()
                val summary = reconciler.reconcile(songs)
                val tookMs = (System.nanoTime() - startNs) / 1_000_000
                logD("refreshLibrary: $summary totalMs=$tookMs")
            }

        override fun searchSongs(query: String): Flow<List<Song>> =
            songDao.searchSongs(query.escapedForLike())

        override fun searchAlbums(query: String): Flow<List<Album>> =
            librarySummaryDao.searchAlbums(query.escapedForLike())

        override fun searchArtists(query: String): Flow<List<Artist>> =
            librarySummaryDao.searchArtists(query.escapedForLike())

        override fun getRecentlyPlayedAlbums(): Flow<List<Album>> =
            listeningHistoryDao.getRecentlyPlayedAlbums()

        override fun getRecentlyPlayedArtists(): Flow<List<Artist>> =
            listeningHistoryDao.getRecentlyPlayedArtists()

        // Library hygiene (B5, #93). Every write stamps its own group's clock with `now`.

        override suspend fun setSongTagOverride(
            songId: Long,
            title: String?,
            artist: String?,
            albumArtist: String?,
            album: String?,
        ) {
            val fields =
                listOf(title, artist, albumArtist, album).map { it?.takeIf(String::isNotBlank) }
            if (fields.all { it == null }) return clearSongTagOverride(songId)
            songOverrideDao.upsert(
                SongOverrideEntity(
                    songId = songId,
                    title = fields[0],
                    artist = fields[1],
                    albumArtist = fields[2],
                    album = fields[3],
                    lastModified = System.currentTimeMillis(),
                ),
            )
        }

        override suspend fun clearSongTagOverride(songId: Long) =
            songOverrideDao.tombstone(songId, System.currentTimeMillis())

        override suspend fun hideSong(songId: Long) {
            val now = System.currentTimeMillis()
            songDao.setHidden(songId, at = now, modifiedAt = now)
        }

        override suspend fun unhideSong(songId: Long) =
            songDao.setHidden(songId, at = 0L, modifiedAt = System.currentTimeMillis())

        override suspend fun hideAlbum(key: AlbumKey) {
            val now = System.currentTimeMillis()
            songDao.hideAllInAlbum(key.album, key.albumArtist, at = now, modifiedAt = now)
        }

        override suspend fun unhideAlbum(key: AlbumKey) =
            songDao.hideAllInAlbum(
                key.album,
                key.albumArtist,
                at = 0L,
                modifiedAt = System.currentTimeMillis(),
            )

        override suspend fun hideArtist(name: String) {
            val now = System.currentTimeMillis()
            songDao.hideAllForArtist(name, at = now, modifiedAt = now)
        }

        override suspend fun unhideArtist(name: String) =
            songDao.hideAllForArtist(name, at = 0L, modifiedAt = System.currentTimeMillis())

        /**
         * Flattens rather than rejects (#151): merging B into C while A is merged into B leaves
         * A and B both pointing at C, and merging into a name that is itself a variant follows it
         * to its root. The same normalisation runs after every pull, so a chain or cycle formed
         * across two devices resolves identically on both.
         */
        override suspend fun mergeArtist(
            variant: String,
            canonical: String,
        ) {
            if (variant == canonical) return
            artistAliasDao.merge(
                ArtistAliasEntity(
                    variant = variant,
                    canonical = canonical,
                    lastModified = System.currentTimeMillis(),
                ),
            )
        }

        override suspend fun unmergeArtist(variant: String) =
            artistAliasDao.tombstone(variant, System.currentTimeMillis())

        override fun getArtistAliases(): Flow<List<ArtistAliasEntity>> = artistAliasDao.getAll()

        override fun getHiddenSongs(): Flow<List<Song>> = songDao.getHiddenSongs()

        override fun getSongOverride(songId: Long): Flow<SongOverrideEntity?> =
            songOverrideDao.get(songId)
    }
