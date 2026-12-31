package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_18_19 =
    object : Migration(18, 19) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE playlists ADD COLUMN accountHidden INTEGER NOT NULL DEFAULT 0")
            db.execSQL("ALTER TABLE playlist_edit_notes ADD COLUMN operationId TEXT")
            db.execSQL(
                """
                CREATE TABLE playlist_state_retry (
                    account TEXT NOT NULL, documentId TEXT NOT NULL, PRIMARY KEY(account, documentId)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE playlist_entry (
                    account TEXT NOT NULL, playlistId TEXT NOT NULL, entryId TEXT NOT NULL, fingerprint TEXT NOT NULL,
                    sortKey TEXT NOT NULL, position INTEGER NOT NULL, songId INTEGER, preferredSongId INTEGER,
                    PRIMARY KEY(account, playlistId, entryId)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE playlist_state (
                    account TEXT NOT NULL, playlistId TEXT NOT NULL, writer TEXT NOT NULL,
                    operations TEXT NOT NULL, revision INTEGER NOT NULL, PRIMARY KEY(account, playlistId, writer)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE playlist_sync_progress (
                    account TEXT NOT NULL PRIMARY KEY, lower INTEGER NOT NULL, upper INTEGER,
                    pageTime INTEGER, pageId TEXT, joined INTEGER NOT NULL, legacyJoined INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE playlist_sync_identity (
                    playlistId TEXT NOT NULL, account TEXT NOT NULL, migratedNotes INTEGER NOT NULL,
                    displayId INTEGER, localOnly INTEGER NOT NULL, PRIMARY KEY(account, playlistId)
                )
                """.trimIndent(),
            )
            db.execSQL(
                "UPDATE playlists SET remoteId = lower(hex(randomblob(16))) WHERE remoteId IS NULL",
            )
            db.execSQL(
                """
                INSERT INTO playlist_sync_identity (playlistId, account, migratedNotes, displayId, localOnly)
                SELECT remoteId, '', 0, id, 1
                FROM playlists
                """.trimIndent(),
            )
        }
    }
