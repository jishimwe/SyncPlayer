package com.jpishimwe.syncplayer.model

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.PrimaryKey

/**
 * A user's tag correction for one song (#93). A null field means "no override for this column",
 * so the MediaStore value shows through `songs_resolved`.
 *
 * Keyed by local `songs.id`, not the sync fingerprint: a SQL join needs a stored column. The
 * reconciler repoints the row across a re-link before the old song row is hard-deleted, so the
 * `CASCADE` only fires on a song with no surviving replacement.
 *
 * [lastModified] is the whole override bundle's own sync clock (#150) -- the four fields are
 * edited together and synced together, independently of the song's play/rating clock.
 */
@Entity(
    tableName = "song_override",
    foreignKeys = [
        ForeignKey(
            entity = Song::class,
            parentColumns = ["id"],
            childColumns = ["songId"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
)
data class SongOverrideEntity(
    @PrimaryKey val songId: Long,
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val lastModified: Long = 0,
    val deletedAt: Long = 0,
)
