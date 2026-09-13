package com.jpishimwe.syncplayer.model

import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "artist_alias")
data class ArtistAliasEntity(
    @PrimaryKey val variant: String,
    val canonical: String,
    val lastModified: Long = 0,
    val deletedAt: Long = 0,
)
