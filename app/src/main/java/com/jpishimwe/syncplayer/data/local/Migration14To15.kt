package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_14_15 =
    object : Migration(14, 15) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE sync_changes (
                    kind TEXT NOT NULL,
                    itemKey TEXT NOT NULL,
                    changed INTEGER NOT NULL,
                    sent INTEGER NOT NULL,
                    PRIMARY KEY (kind, itemKey)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE playlist_edit_notes (
                    id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL,
                    playlistId INTEGER NOT NULL,
                    revision INTEGER NOT NULL,
                    operation TEXT NOT NULL,
                    value TEXT,
                    retainedForJoin INTEGER NOT NULL DEFAULT 0
                )
                """.trimIndent(),
            )
            db.execSQL(
                "ALTER TABLE listening_history ADD COLUMN syncSent INTEGER NOT NULL DEFAULT 0",
            )
        }
    }
