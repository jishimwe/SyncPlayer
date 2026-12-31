package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_16_17 =
    object : Migration(16, 17) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE listening_history ADD COLUMN syncAccount TEXT")
            db.execSQL(
                "ALTER TABLE listening_history ADD COLUMN localOnly INTEGER NOT NULL DEFAULT 0",
            )
            // Legacy rows did not record whether the play came from this device or an account.
            db.execSQL("UPDATE listening_history SET localOnly = 1")
            db.execSQL(
                """
                CREATE TABLE history_sync_device (
                    singleton INTEGER NOT NULL PRIMARY KEY, installation TEXT NOT NULL,
                    deviceId TEXT NOT NULL, account TEXT NOT NULL, legacyLastSync INTEGER NOT NULL,
                    projectedAccount TEXT
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE history_sync_progress (
                    account TEXT NOT NULL PRIMARY KEY, lower INTEGER NOT NULL, upper INTEGER,
                    pageTime INTEGER, pageId TEXT, legacyId TEXT, joined INTEGER NOT NULL,
                    modernJoined INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE history_sync_plays (
                    account TEXT NOT NULL, fingerprint TEXT NOT NULL, playedAt INTEGER NOT NULL,
                    sent INTEGER NOT NULL, PRIMARY KEY (account, fingerprint, playedAt)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE history_sync_retries (
                    account TEXT NOT NULL, documentId TEXT NOT NULL, legacy INTEGER NOT NULL,
                    PRIMARY KEY (account, documentId, legacy)
                )
                """.trimIndent(),
            )
        }
    }
