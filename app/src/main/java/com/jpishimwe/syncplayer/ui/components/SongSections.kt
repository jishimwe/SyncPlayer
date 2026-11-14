package com.jpishimwe.syncplayer.ui.components

import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.res.stringResource
import com.jpishimwe.syncplayer.R
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.util.LetterRun

/**
 * One headed stretch of a song list: a sticky [title] over [size] rows starting at [startIndex].
 * Letter runs and the play-count split are both expressed as this, so one emitter draws either.
 */
data class SongSection(
    val key: String,
    val title: String,
    val startIndex: Int,
    val size: Int,
)

fun List<LetterRun>.toSections(): List<SongSection> =
    map { SongSection("letter_${it.startIndex}", it.letter.toString(), it.startIndex, it.size) }

/**
 * "Played" / "Never played" for a list already sorted by play count, highest first (list-row plan
 * section 2). The split is a scan, not a `groupBy`, like `letterRuns`: it records the order as it
 * is. A list with no plays at all is one "Never played" section; day one shows no "Played" header
 * over nothing.
 */
@Composable
fun rememberPlayCountSections(songs: List<Song>): List<SongSection> {
    val played = stringResource(R.string.songs_section_played)
    val never = stringResource(R.string.songs_section_never_played)
    return remember(songs, played, never) { playCountSections(songs, played, never) }
}

fun playCountSections(
    songs: List<Song>,
    playedTitle: String,
    neverPlayedTitle: String,
): List<SongSection> {
    if (songs.isEmpty()) return emptyList()

    fun titleOf(played: Boolean) = if (played) playedTitle else neverPlayedTitle
    return buildList {
        var start = 0
        var played = songs[0].playCount > 0
        for (index in 1..songs.lastIndex) {
            val next = songs[index].playCount > 0
            if (next != played) {
                add(SongSection("plays_$start", titleOf(played), start, index - start))
                played = next
                start = index
            }
        }
        add(SongSection("plays_$start", titleOf(played), start, songs.size - start))
    }
}

/** The figure a list sorted by play count shows: the count under "Played", duration under "Never played". */
fun playCountFigure(song: Song): RowFigure =
    if (song.playCount > 0) RowFigure.Plays(song.playCount) else RowFigure.Duration(song.duration)

/**
 * Emits [songs] as rows, under sticky headers when [sections] is non-empty. Both branches walk
 * [songs] in its own order, so the index handed to [row] always addresses the row drawn.
 */
fun LazyListScope.songSections(
    songs: List<Song>,
    sections: List<SongSection>,
    row: @Composable (index: Int) -> Unit,
) {
    if (sections.isEmpty()) {
        items(count = songs.size, key = { songs[it].id }) { index -> row(index) }
        return
    }
    sections.forEach { section ->
        // Keyed on the start index, not the title: a letter can head two runs, and duplicate
        // keys are a crash rather than a cosmetic problem.
        stickyHeader(key = section.key, contentType = LETTER_HEADER_CONTENT_TYPE) {
            SectionHeader(section.title)
        }
        items(
            count = section.size,
            key = { songs[section.startIndex + it].id },
        ) { offset -> row(section.startIndex + offset) }
    }
}
