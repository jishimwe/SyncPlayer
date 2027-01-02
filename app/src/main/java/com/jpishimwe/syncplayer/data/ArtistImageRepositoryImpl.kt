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
                // No match keeps the picture from before, if there was one. Storing the row either
                // way is what starts the waits above.
                val url = service.fetchArtistImageUrl(artistName) ?: cached?.imageUrl
                dao.insertOrReplace(ArtistImage(artistName, imageUrl = url, fetchedAt = now))
                lastFailure = null
                url
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Not an answer, so nothing is stored and the next launch asks again.
                logD("Failed to fetch image for '$artistName': $e")
                reportFailure(e.javaClass.simpleName)
                cached?.imageUrl
            } finally {
                delay(REQUEST_INTERVAL_MS)
            }
        }

        private fun reportFailure(type: String) {
            if (type == lastFailure) return
            lastFailure = type
            logW(LogTag.IMAGES, "Artist pictures cannot be fetched: $type")
        }

        private companion object {
            /** One request per second, to go easy on Deezer. */
            const val REQUEST_INTERVAL_MS = 1_000L
        }
    }
