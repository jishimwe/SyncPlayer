package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

val MIGRATION_17_18 =
    object : Migration(17, 18) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL("ALTER TABLE listening_history ADD COLUMN recordingAccount TEXT")
            db.execSQL(
                """
                CREATE TABLE song_file_exceptions (
                    songId INTEGER NOT NULL, kind TEXT NOT NULL, PRIMARY KEY(songId, kind)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                WITH duplicates AS (
                    SELECT fingerprint FROM song_fingerprints GROUP BY fingerprint HAVING COUNT(*) > 1
                )
                INSERT INTO song_file_exceptions
                SELECT s.id, 'song_hidden'
                FROM songs s JOIN song_fingerprints f ON f.songId = s.id
                JOIN duplicates d ON d.fingerprint = f.fingerprint
                WHERE s.hiddenAt != 0 OR s.hiddenModifiedAt != 0
                UNION ALL
                SELECT o.songId, 'song_override'
                FROM song_override o JOIN song_fingerprints f ON f.songId = o.songId
                JOIN duplicates d ON d.fingerprint = f.fingerprint
                """.trimIndent(),
            )
            db.execSQL(
                "ALTER TABLE listening_history ADD COLUMN counted INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "ALTER TABLE history_sync_plays ADD COLUMN counted INTEGER NOT NULL DEFAULT 0",
            )
            db.execSQL(
                "CREATE TABLE history_display_account (singleton INTEGER NOT NULL PRIMARY KEY, account TEXT)",
            )
            db.execSQL(
                """
                CREATE TABLE song_state (
                    account TEXT NOT NULL, deviceId TEXT NOT NULL, fingerprint TEXT NOT NULL,
                    revision INTEGER NOT NULL, startingCount INTEGER NOT NULL, startingLastPlayed INTEGER NOT NULL,
                    rating INTEGER NOT NULL, ratingTime INTEGER NOT NULL, hidden INTEGER NOT NULL,
                    hiddenTime INTEGER NOT NULL, title TEXT, artist TEXT, albumArtist TEXT, album TEXT,
                    tagsTime INTEGER NOT NULL, previousTags TEXT NOT NULL,
                    ratingRevision INTEGER NOT NULL, hiddenRevision INTEGER NOT NULL, tagsRevision INTEGER NOT NULL,
                    PRIMARY KEY(account, deviceId, fingerprint)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE song_state_links (
                    account TEXT NOT NULL, fingerprint TEXT NOT NULL, previousFingerprint TEXT NOT NULL,
                    linkedThrough INTEGER NOT NULL, PRIMARY KEY(account, fingerprint, previousFingerprint)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE song_state_ack (
                    account TEXT NOT NULL, deviceId TEXT NOT NULL, fingerprint TEXT NOT NULL,
                    localRevision INTEGER NOT NULL, cloudRevision INTEGER NOT NULL,
                    PRIMARY KEY(account, deviceId, fingerprint)
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE song_state_progress (
                    account TEXT NOT NULL PRIMARY KEY, lower INTEGER NOT NULL, upper INTEGER, pageTime INTEGER,
                    pageId TEXT, joined INTEGER NOT NULL, legacyJoined INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                CREATE TABLE local_song_baselines (
                    fingerprint TEXT NOT NULL PRIMARY KEY, playCount INTEGER NOT NULL,
                    lastPlayed INTEGER NOT NULL
                )
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO song_state
                SELECT '', '', fingerprint, 1, 0, 0, rating, ratingTime,
                    hidden, hiddenTime, title, artist, albumArtist, album, tagsTime, '', ratingEdit, hiddenEdit, tagsEdit
                FROM (
                    SELECT f.fingerprint, s.rating,
                        CASE WHEN c.changed > c.sent THEN MAX(s.lastModified, 1)
                             WHEN s.rating != 0 THEN MAX(s.lastModified / 1000, 1) ELSE 0 END AS ratingTime,
                        CASE WHEN c.changed > c.sent THEN 1 ELSE 0 END AS ratingEdit,
                        CASE WHEN ch.changed > ch.sent THEN 1 ELSE 0 END AS hiddenEdit,
                        CASE WHEN ct.changed > ct.sent THEN 1 ELSE 0 END AS tagsEdit,
                        s.hiddenAt != 0 AND COUNT(*) OVER (PARTITION BY f.fingerprint) = 1 AS hidden,
                        CASE WHEN COUNT(*) OVER (PARTITION BY f.fingerprint) = 1
                             THEN CASE WHEN ch.changed > ch.sent THEN MAX(s.hiddenModifiedAt, 1)
                                       ELSE s.hiddenModifiedAt / 1000 END ELSE 0 END AS hiddenTime,
                        o.title, o.artist, o.albumArtist, o.album,
                        CASE WHEN COUNT(*) OVER (PARTITION BY f.fingerprint) = 1
                             THEN CASE WHEN ct.changed > ct.sent THEN MAX(COALESCE(o.lastModified, 0), 1)
                                       ELSE COALESCE(o.lastModified, 0) / 1000 END ELSE 0 END AS tagsTime,
                        ROW_NUMBER() OVER (PARTITION BY f.fingerprint ORDER BY
                            (CASE WHEN c.changed > c.sent THEN 1 ELSE 0 END) DESC,
                            (s.rating != 0) DESC, s.lastModified DESC, s.rating DESC, s.id ASC) AS chosen
                    FROM songs s
                    JOIN song_fingerprints f ON f.songId = s.id
                    LEFT JOIN song_override o ON o.songId = s.id
                    LEFT JOIN sync_changes c ON c.kind = 'song_rating' AND c.itemKey = CAST(s.id AS TEXT)
                    LEFT JOIN sync_changes ch ON ch.kind = 'song_hidden' AND ch.itemKey = CAST(s.id AS TEXT)
                    LEFT JOIN sync_changes ct ON ct.kind = 'song_override' AND ct.itemKey = CAST(s.id AS TEXT)
                )
                WHERE chosen = 1 AND (ratingTime > 0 OR hiddenTime > 0 OR tagsTime > 0)
                """.trimIndent(),
            )
            db.execSQL(
                """
                INSERT INTO local_song_baselines (fingerprint, playCount, lastPlayed)
                SELECT f.fingerprint, MAX(MAX(s.playCount), COALESCE(h.playCount, 0)),
                    MAX(MAX(s.lastPlayed), COALESCE(h.lastPlayed, 0))
                FROM song_fingerprints f
                JOIN songs s ON s.id = f.songId
                LEFT JOIN (
                    SELECT fingerprint, COUNT(DISTINCT playedAt) AS playCount, MAX(playedAt) AS lastPlayed
                    FROM listening_history
                    WHERE syncAccount IS NULL AND fingerprint IS NOT NULL
                    GROUP BY fingerprint
                ) h ON h.fingerprint = f.fingerprint
                GROUP BY f.fingerprint
                """.trimIndent(),
            )
        }
    }
