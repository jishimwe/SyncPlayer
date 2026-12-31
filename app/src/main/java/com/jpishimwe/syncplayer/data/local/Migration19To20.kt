package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_19_20 =
    object : Migration(19, 20) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE alias_state (
                    account TEXT NOT NULL, writer TEXT NOT NULL, variant TEXT NOT NULL, canonical TEXT NOT NULL,
                    modifiedAt INTEGER NOT NULL, deleted INTEGER NOT NULL, revision INTEGER NOT NULL,
                    editId TEXT NOT NULL, previousEdits TEXT NOT NULL, legacyOrder INTEGER NOT NULL,
                    PRIMARY KEY(account, writer, variant)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO alias_state
                SELECT '', 'device-baseline', variant, canonical, MAX(lastModified / 1000, 1),
                    deletedAt != 0, 0, '', '', lastModified
                FROM artist_alias
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE alias_sync_ack (
                    account TEXT NOT NULL, writer TEXT NOT NULL, variant TEXT NOT NULL, localRevision INTEGER NOT NULL,
                    serverRevision INTEGER NOT NULL, PRIMARY KEY(account, writer, variant)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE alias_sync_progress (
                    account TEXT NOT NULL PRIMARY KEY, lower INTEGER NOT NULL, upper INTEGER, pageTime INTEGER,
                    pageId TEXT, joined INTEGER NOT NULL, legacyJoined INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE alias_sync_retry (
                    account TEXT NOT NULL, documentId TEXT NOT NULL, PRIMARY KEY(account, documentId)
                )
                """.trimIndent(),
            )
        }
    }
