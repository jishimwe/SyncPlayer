package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.jpishimwe.syncplayer.data.sync.SongFingerprint

val MIGRATION_15_16 =
    object : Migration(15, 16) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                """
                CREATE TABLE song_fingerprints (
                    songId INTEGER NOT NULL PRIMARY KEY, fingerprint TEXT NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                "CREATE INDEX index_song_fingerprints_fingerprint ON song_fingerprints (fingerprint)",
            )
            db.execSQL(
                """
                CREATE TABLE song_tag_links (
                    fingerprint TEXT NOT NULL,
                    previousFingerprint TEXT NOT NULL,
                    linkedThrough INTEGER NOT NULL,
                    PRIMARY KEY (fingerprint, previousFingerprint)
                )
                """.trimIndent(),
            )
            db.execSQL("ALTER TABLE listening_history ADD COLUMN fingerprint TEXT")
            db.execSQL(
                "CREATE INDEX index_listening_history_fingerprint ON listening_history (fingerprint)",
            )
            db.query("SELECT id, title, artist, album, duration FROM songs").use { songs ->
                db.compileStatement("INSERT INTO song_fingerprints VALUES (?, ?)").use { insert ->
                    while (songs.moveToNext()) {
                        val fingerprint =
                            SongFingerprint.compute(
                                songs.getString(1),
                                songs.getString(2),
                                songs.getString(3),
                                songs.getLong(4),
                            )
                        insert.bindLong(1, songs.getLong(0))
                        insert.bindString(2, fingerprint)
                        insert.executeInsert()
                    }
                }
            }
            db.execSQL(
                """
                UPDATE listening_history SET fingerprint = (
                    SELECT fingerprint FROM song_fingerprints
                    WHERE song_fingerprints.songId = listening_history.songId
                )
                """.trimIndent(),
            )
        }
    }
