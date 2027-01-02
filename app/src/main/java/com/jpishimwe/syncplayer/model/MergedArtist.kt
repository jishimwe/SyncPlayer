package com.jpishimwe.syncplayer.model

/** One artist that other names were merged into by hand (#154), with those [names]. */
data class MergedArtist(
    val name: String,
    val artUri: String?,
    val names: List<MergedName>,
)

/**
 * A name that was merged away, and what it holds by itself. It stands for every spelling of the name
 * that was merged. [albumCount] is 0 for a name that is only a track artist.
 */
data class MergedName(
    val name: String,
    val albumCount: Int,
    val songCount: Int,
)
