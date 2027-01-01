package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_21_22 =
    object : Migration(21, 22) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("UPDATE song_state_progress SET legacyJoined = 0")
            db.execSQL("UPDATE history_sync_progress SET joined = 0, legacyId = NULL")
            db.execSQL("UPDATE playlist_sync_progress SET legacyJoined = 0")
        }
    }
