package com.jpishimwe.syncplayer.ui.songdetails

import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.ui.components.hasUnknownArtist

/** One line of the details panel, still as data: the composable owns the words and the format. */
sealed interface SongFact {
    data class Album(
        val name: String,
    ) : SongFact

    /** [name] is null for a file that names no artist, which is worded rather than left out. */
    data class Artist(
        val name: String?,
    ) : SongFact

    data class Year(
        val year: Int,
    ) : SongFact

    data class TrackNumber(
        val number: Int,
    ) : SongFact

    data class Length(
        val millis: Long,
    ) : SongFact

    /** Zero is worded as never played. */
    data class PlayCount(
        val count: Int,
    ) : SongFact

    data class LastPlayed(
        val at: Long,
    ) : SongFact

    data class FileName(
        val name: String,
    ) : SongFact
}

/** MediaStore's placeholder for a missing tag, which must never reach the screen. */
private const val UNKNOWN_TAG = "<unknown>"

/**
 * What the panel lists about [song], in order. A value the file or the library does not have is
 * left out, except the artist and the play count, whose absence says something in words.
 */
fun songFacts(song: Song): List<SongFact> =
    buildList {
        if (song.album.isNotBlank() && song.album != UNKNOWN_TAG) add(SongFact.Album(song.album))
        add(SongFact.Artist(song.artist.takeUnless { song.hasUnknownArtist }))
        if (song.year > 0) add(SongFact.Year(song.year))
        if (song.trackNumber > 0) add(SongFact.TrackNumber(song.trackNumber))
        if (song.duration > 0) add(SongFact.Length(song.duration))
        add(SongFact.PlayCount(song.playCount.coerceAtLeast(0)))
        if (song.playCount > 0 && song.lastPlayed > 0) add(SongFact.LastPlayed(song.lastPlayed))
        if (song.displayName.isNotBlank()) add(SongFact.FileName(song.displayName))
    }
