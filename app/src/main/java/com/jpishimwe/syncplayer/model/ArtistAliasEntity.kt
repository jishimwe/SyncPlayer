package com.jpishimwe.syncplayer.model

import androidx.room.Entity
import androidx.room.PrimaryKey

/**
 * Folds a [variant] artist name onto a [canonical] one wherever it appears, as `songs.artist` or
 * `songs.albumArtist` (#93). Keyed on the variant so one variant maps to exactly one canonical and
 * a re-merge is an upsert. No FK to `songs`: a variant can name an artist not currently in the
 * library, and the alias should still apply when their files come back.
 *
 * [deletedAt] rather than a hard delete so an un-merge propagates through sync -- a hard-deleted
 * row syncs as "absent", which pull cannot tell apart from "never existed on this device".
 */
@Entity(tableName = "artist_alias")
data class ArtistAliasEntity(
    @PrimaryKey val variant: String,
    val canonical: String,
    val lastModified: Long = 0,
    val deletedAt: Long = 0,
)
