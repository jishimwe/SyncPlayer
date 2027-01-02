package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.data.local.ArtistImageDao
import com.jpishimwe.syncplayer.data.remote.ArtistImageService
import com.jpishimwe.syncplayer.model.ArtistImage
import com.jpishimwe.syncplayer.util.LogTag
import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logW
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class ArtistImageRepositoryImpl
    @Inject
    constructor(
        private val dao: ArtistImageDao,
        private val service: ArtistImageService,
    ) : ArtistImageRepository {
        /** So that a pass over the whole artist list while offline writes one release line. */
        private var lastFailure: String? = null

        override suspend fun getArtistImageUrl(artistName: String): String? {
            if (artistName.isBlank()) return null

            val cached = dao.getByArtistName(artistName)
            val now = System.currentTimeMillis()
            val sevenDays = 7 * 24 * 60 * 60 * 1000L

            if (cached != null && cached.imageUrl != null && (now - cached.fetchedAt) < sevenDays) {
                return cached.imageUrl
            }

            // Retry failed lookups (null imageUrl) after 1 day instead of 7
            val oneDay = 24 * 60 * 60 * 1000L
            if (cached != null && cached.imageUrl == null && (now - cached.fetchedAt) < oneDay) {
                return null
            }

            return try {
                // No match keeps the picture from before, if there was one.
                val url = service.fetchArtistImageUrl(artistName) ?: cached?.imageUrl
                store(ArtistImage(artistName, imageUrl = url, fetchedAt = now), cached)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not an answer, so nothing is stored and the next launch asks again.
                logD("Failed to fetch image for '$artistName': $e")
                // No stack: the answer's text can be inside these exceptions.
                reportFailure("Artist pictures cannot be fetched", e)
                cached?.imageUrl
            } finally {
                delay(REQUEST_INTERVAL_MS)
            }
        }

        /** Storing the row is what starts the waits above. */
        private suspend fun store(
            fresh: ArtistImage,
            cached: ArtistImage?,
        ): String? =
            try {
                dao.insertOrReplace(fresh)
                lastFailure = null
                fresh.imageUrl
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                reportFailure("Artist pictures cannot be saved", e, stack = e)
                cached?.imageUrl
            }

        private fun reportFailure(
            what: String,
            failure: Exception,
            stack: Throwable? = null,
        ) {
            val line = "$what: ${failure.javaClass.simpleName}"
            if (line == lastFailure) return
            lastFailure = line
            logW(LogTag.IMAGES, line, stack)
        }

        private companion object {
            /** One request per second, to go easy on Deezer. */
            const val REQUEST_INTERVAL_MS = 1_000L
        }
    }
