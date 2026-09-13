package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryDao
import com.jpishimwe.syncplayer.data.local.ListeningHistoryEntity
import com.jpishimwe.syncplayer.data.local.SongDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.Rating
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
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
        private val mediaStoreScanner: MediaStoreScanner,
        private val listeningHistoryDao: ListeningHistoryDao,
        private val reconciler: LibraryReconciler,
        private val artistAliasDao: ArtistAliasDao,
        private val songOverrideDao: SongOverrideDao,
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

        override fun getAlbumCount(): Flow<Int> = songDao.getAlbumCount()

        override fun getArtistCount(): Flow<Int> = songDao.getArtistCount()

        override fun getAllAlbums(): Flow<List<Album>> = songDao.getAllAlbums()

        override fun getAllArtists(): Flow<List<Artist>> = songDao.getAllArtists()

        override fun getArtistByName(name: String): Flow<Artist?> = songDao.getArtistByName(name)

        override fun getSongsByAlbum(albumId: Long): Flow<List<Song>> =
            songDao.getSongsByAlbum(albumId)

        override fun getSongsByArtist(artist: String): Flow<List<Song>> =
            songDao.getSongsByArtist(artist)

        override fun getAlbumsByArtist(artist: String): Flow<List<Album>> =
            songDao.getAlbumsByArtist(artist)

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

        override fun getFavoriteSongs(): Flow<List<Song>> = songDao.getFavoriteSongs()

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

        override fun searchSongs(query: String): Flow<List<Song>> = songDao.searchSongs(query)

        override fun searchAlbums(query: String): Flow<List<Album>> = songDao.searchAlbums(query)

        override fun searchArtists(query: String): Flow<List<Artist>> = songDao.searchArtists(query)

        override fun getRecentlyPlayedAlbums(): Flow<List<Album>> =
            listeningHistoryDao.getRecentlyPlayedAlbums()

        override fun getRecentlyPlayedArtists(): Flow<List<Artist>> =
            listeningHistoryDao.getRecentlyPlayedArtists()

        // Library hygiene (B5, #93)
        override suspend fun setSongTagOverride(
            songId: Long,
            title: String?,
            artist: String?,
            albumArtist: String?,
            album: String?,
        ) {
            val now = System.currentTimeMillis()
            songOverrideDao.upsert(
                SongOverrideEntity(
                    songId = songId,
                    title = title,
                    artist = artist,
                    albumArtist = albumArtist,
                    album = album,
                    lastModified = now,
                    deletedAt = 0L,
                ),
            )
        }

        override suspend fun clearSongTagOverride(songId: Long) {
            val now = System.currentTimeMillis()
            songOverrideDao.tombstone(songId, now)
        }

        override suspend fun hideSong(songId: Long) {
            val now = System.currentTimeMillis()
            songDao.setHidden(songId, at = now, modifiedAt = now)
        }

        override suspend fun unhideSong(songId: Long) {
            val now = System.currentTimeMillis()
            songDao.setHidden(songId, at = 0L, modifiedAt = now)
        }

        override suspend fun hideAlbum(albumId: Long) {
            val now = System.currentTimeMillis()
            songDao.hideAllInAlbum(albumId, at = now, modifiedAt = now)
        }

        override suspend fun hideArtist(name: String) {
            val now = System.currentTimeMillis()
            songDao.hideAllForArtist(name, at = now, modifiedAt = now)
        }

        override suspend fun mergeArtist(
            variant: String,
            canonical: String,
        ) {
            // Reject alias chains/cycles:
            // 1. canonical cannot itself be an existing alias variant
            // 2. variant cannot be an existing canonical target
            val canonicalAsVariant = artistAliasDao.getByVariant(canonical)
            require(canonicalAsVariant == null || canonicalAsVariant.deletedAt != 0L) {
                "Cannot merge into '$canonical': it is already a merged variant alias"
            }

            val variantAsCanonical = artistAliasDao.getByCanonical(variant)
            require(variantAsCanonical.isEmpty()) {
                "Cannot merge '$variant': other artists are already merged into it"
            }

            val now = System.currentTimeMillis()
            artistAliasDao.upsert(
                ArtistAliasEntity(
                    variant = variant,
                    canonical = canonical,
                    lastModified = now,
                    deletedAt = 0L,
                ),
            )
        }

        override suspend fun unmergeArtist(variant: String) {
            val now = System.currentTimeMillis()
            artistAliasDao.tombstone(variant, now)
        }

        override fun getArtistAliases(): Flow<List<ArtistAliasEntity>> = artistAliasDao.getAll()

        override fun getHiddenSongs(): Flow<List<Song>> = songDao.getHiddenSongs()

        override fun getSongOverride(songId: Long): Flow<SongOverrideEntity?> =
            songOverrideDao.get(songId)
    }
