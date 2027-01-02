package com.jpishimwe.syncplayer.model

/** One artist that other names were merged into by hand (#154), with those [names]. */
data class MergedArtist(
    val name: String,
    val artUri: String?,
    val names: List<MergedName>,
)

/**
 * A name that was merged away, and what it holds by itself. [variants] are its rows in
 * `artist_alias`: more than one when two devices merged two spellings of it, and then all of them
 * have to be undone for the name to come back. [albumCount] is 0 for a name that is only a track
 * artist.
 */
data class MergedName(
    val name: String,
    val variants: List<String>,
    val albumCount: Int,
    val songCount: Int,
)
