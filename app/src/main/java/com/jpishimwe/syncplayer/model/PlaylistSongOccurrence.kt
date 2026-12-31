package com.jpishimwe.syncplayer.model

import androidx.room.Embedded

data class PlaylistSongOccurrence(
    @Embedded val song: Song,
    val occurrenceId: String,
)

data class PlaylistOccurrenceMove(
    val occurrenceId: String,
    val before: String?,
    val after: String?,
)
