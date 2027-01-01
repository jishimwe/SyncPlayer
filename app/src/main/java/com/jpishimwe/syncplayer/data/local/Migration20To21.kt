package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/** Adds the indices that the history and playlist joins lacked (#176). It changes no row. */
val MIGRATION_20_21 =
    object : Migration(20, 21) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_listening_history_songId` " +
                    "ON `listening_history` (`songId`)",
            )
            db.execSQL(
                "CREATE INDEX IF NOT EXISTS `index_playlist_songs_playlistId_position` " +
                    "ON `playlist_songs` (`playlistId`, `position`)",
            )
        }
    }
