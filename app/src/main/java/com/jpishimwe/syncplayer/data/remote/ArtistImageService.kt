package com.jpishimwe.syncplayer.data.remote

import com.jpishimwe.syncplayer.util.logD
import com.jpishimwe.syncplayer.util.logW
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URI
import java.net.URLEncoder
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
open class ArtistImageService
    @Inject
    constructor() {
        /**
         * The artist's picture, or null when Deezer answered and has none. A request that got no
         * usable answer throws instead, so that being offline is never mistaken for "no picture".
         */
        open suspend fun fetchArtistImageUrl(artistName: String): String? =
            withContext(Dispatchers.IO) {
                val encoded = URLEncoder.encode(artistName, "UTF-8")
                val requestUrl = "https://api.deezer.com/search/artist?q=$encoded&limit=1"
                logD("Fetching image for '$artistName': $requestUrl")
                val connection = URI(requestUrl).toURL().openConnection() as HttpURLConnection
                connection.connectTimeout = 10_000
                connection.readTimeout = 10_000
                connection.requestMethod = "GET"

                try {
                    val responseCode = connection.responseCode
                    if (responseCode != 200) throw IOException("HTTP $responseCode")
                    val body = connection.inputStream.bufferedReader().readText()
                    parseArtistImageUrl(body).also {
                        if (it == null) {
                            logW("No picture for '$artistName'")
                        } else {
                            logD("Got image for '$artistName': $it")
                        }
                    }
                } finally {
                    connection.disconnect()
                }
            }
    }

/**
 * The first match's picture, or null for no match. An answer without a result list is a failure:
 * Deezer answers a request it refuses with a 200 and an `error` object (seen 2026-12-28).
 */
internal fun parseArtistImageUrl(body: String): String? {
    val matches =
        JSONObject(body).optJSONArray("data")
            ?: throw IOException("Deezer sent no result list: ${body.take(200)}")
    return matches.optJSONObject(0)?.optString("picture_xl")?.ifEmpty { null }
}
