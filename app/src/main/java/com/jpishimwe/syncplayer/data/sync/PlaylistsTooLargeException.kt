package com.jpishimwe.syncplayer.data.sync

/**
 * [shownToUser] names the playlists, for the screen. The exception's own message does not, because
 * release builds print it to the log.
 */
class PlaylistsTooLargeException(
    val shownToUser: String,
    count: Int,
) : IllegalStateException("$count playlist(s) too large to upload")
