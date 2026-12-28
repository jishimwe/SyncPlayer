package com.jpishimwe.syncplayer.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * The spelling to show for one [raw] artist name (#168), used for `artist` and `albumArtist`
 * alike because artist detail matches either column.
 *
 * Only a name shown differently from its tag has a row, so the table stays tiny and a missing row
 * means "show the tag". Derived data: [com.jpishimwe.syncplayer.data.NameSpellingUpdater] rebuilds
 * it from the library, and it is never synced.
 */
@Entity(tableName = "artist_spelling")
data class ArtistSpelling(
    @PrimaryKey val raw: String,
    val shown: String,
)

/**
 * The spelling to show for one [raw] album title by [albumArtist], which is the artist name as
 * `songs_resolved` shows it. Keyed on both, so one title by two artists is never joined. Otherwise
 * as [ArtistSpelling].
 */
@Entity(tableName = "album_spelling", primaryKeys = ["raw", "albumArtist"])
data class AlbumSpelling(
    val raw: String,
    val albumArtist: String,
    val shown: String,
)

/** Everything the two spelling tables should hold. Sets, because the order of rows means nothing. */
data class SpellingMap(
    val artists: Set<ArtistSpelling>,
    val albums: Set<AlbumSpelling>,
)

/** The names [songs] live songs carry, overrides applied: the input to the spelling vote. */
data class LibraryNames(
    val artist: String,
    val albumArtist: String,
    val album: String,
    val visible: Boolean,
    val songs: Int,
)
