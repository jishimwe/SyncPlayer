package com.jpishimwe.syncplayer.data.local

import androidx.room.Entity
import androidx.room.PrimaryKey

/** Counts from before the upgrade retain their local display value and are never uploaded. */
@Entity(tableName = "local_song_baselines")
data class LocalSongBaseline(
    @PrimaryKey val fingerprint: String,
    val playCount: Int,
    val lastPlayed: Long,
)
