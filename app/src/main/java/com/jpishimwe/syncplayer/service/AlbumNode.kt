package com.jpishimwe.syncplayer.service

import com.jpishimwe.syncplayer.model.AlbumKey
import java.net.URLDecoder
import java.net.URLEncoder

/**
 * What the body of an Android Auto `[album]` media id names (#129).
 *
 * An album node is its [AlbumKey], written `<album>/<albumArtist>` with each half URL-encoded, so
 * a `/` inside a tag cannot split it. An `albumId` cannot identify an album tile: one album can
 * carry several, and one id can sit under two tiles.
 */
sealed interface AlbumNode {
    data class Keyed(
        val key: AlbumKey,
    ) : AlbumNode

    /**
     * The pre-#129 body, a bare `albumId`. An Auto client can still hold one from an earlier
     * session, so it is still resolved -- through the legacy lookup, which returns the union of
     * every album that id belongs to.
     */
    data class Legacy(
        val albumId: Long,
    ) : AlbumNode

    companion object {
        // URLEncoder escapes `/`, so the separator only ever appears between the two halves.
        private const val SEPARATOR = '/'

        fun encode(key: AlbumKey): String =
            encodePart(key.album) + SEPARATOR + encodePart(key.albumArtist)

        /** Parses a node body written by [encode], or a legacy bare `albumId`. Null if malformed. */
        fun decode(body: String): AlbumNode? {
            val separator = body.indexOf(SEPARATOR)
            if (separator < 0) return body.toLongOrNull()?.let { Legacy(it) }
            return Keyed(
                AlbumKey(
                    album = decodePart(body.substring(0, separator)),
                    albumArtist = decodePart(body.substring(separator + 1)),
                ),
            )
        }

        private fun encodePart(part: String): String = URLEncoder.encode(part, Charsets.UTF_8)

        private fun decodePart(part: String): String = URLDecoder.decode(part, Charsets.UTF_8)
    }
}
