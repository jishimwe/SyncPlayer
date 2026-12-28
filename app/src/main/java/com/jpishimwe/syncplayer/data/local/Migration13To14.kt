package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.jpishimwe.syncplayer.model.ALBUM_SUMMARIES_VIEW_NAME
import com.jpishimwe.syncplayer.model.ALBUM_SUMMARIES_VIEW_SQL
import com.jpishimwe.syncplayer.model.ARTIST_SUMMARIES_VIEW_NAME
import com.jpishimwe.syncplayer.model.ARTIST_SUMMARIES_VIEW_SQL
import com.jpishimwe.syncplayer.model.SONGS_RESOLVED_VIEW_NAME
import com.jpishimwe.syncplayer.model.SONGS_RESOLVED_VIEW_SQL

/**
 * Names that differ only in capitals show as one (#168).
 *
 * - `artist_spelling` and `album_spelling`, with Room's own generated DDL. They start empty, so
 *   every name shows as it did before until
 *   [com.jpishimwe.syncplayer.data.NameSpellingUpdater] fills them, moments after the first open.
 * - The three views, recreated from their shared constants: both summaries are dropped before the
 *   `songs_resolved` they read, and created after it.
 *
 * Nothing the user saved is read or written.
 */
val MIGRATION_13_14 =
    object : Migration(13, 14) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `artist_spelling` (`raw` TEXT NOT NULL, " +
                    "`shown` TEXT NOT NULL, PRIMARY KEY(`raw`))",
            )
            db.execSQL(
                "CREATE TABLE IF NOT EXISTS `album_spelling` (`raw` TEXT NOT NULL, " +
                    "`albumArtist` TEXT NOT NULL, `shown` TEXT NOT NULL, " +
                    "PRIMARY KEY(`raw`, `albumArtist`))",
            )
            db.execSQL("DROP VIEW IF EXISTS `$ALBUM_SUMMARIES_VIEW_NAME`")
            db.execSQL("DROP VIEW IF EXISTS `$ARTIST_SUMMARIES_VIEW_NAME`")
            db.execSQL("DROP VIEW IF EXISTS `$SONGS_RESOLVED_VIEW_NAME`")
            db.execSQL(createViewSql(SONGS_RESOLVED_VIEW_NAME, SONGS_RESOLVED_VIEW_SQL))
            db.execSQL(createViewSql(ALBUM_SUMMARIES_VIEW_NAME, ALBUM_SUMMARIES_VIEW_SQL))
            db.execSQL(createViewSql(ARTIST_SUMMARIES_VIEW_NAME, ARTIST_SUMMARIES_VIEW_SQL))
        }
    }
