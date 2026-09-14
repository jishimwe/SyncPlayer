package com.jpishimwe.syncplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.ArtistImage
import com.jpishimwe.syncplayer.model.RatingConverter
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.model.SongResolved

@Database(
    entities = [
        Song::class, QueueEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        ListeningHistoryEntity::class,
        ArtistImage::class,
        ArtistAliasEntity::class,
        SongOverrideEntity::class,
    ],
    views = [SongResolved::class],
    version = 12,
    exportSchema = false,
)
@TypeConverters(RatingConverter::class)
abstract class SyncPlayerDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao

    abstract fun queueDao(): QueueDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun listeningHistoryDao(): ListeningHistoryDao

    abstract fun artistImageDao(): ArtistImageDao

    abstract fun artistAliasDao(): ArtistAliasDao

    abstract fun songOverrideDao(): SongOverrideDao

    companion object {
        val MIGRATION_4_5 =
            object :
                Migration(4, 5) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE songs ADD COLUMN lastModified INTEGER NOT NULL DEFAULT 0",
                    )
                    db.execSQL(
                        "ALTER TABLE playlists ADD COLUMN lastModified INTEGER NOT NULL DEFAULT 0",
                    )
                    db.execSQL("ALTER TABLE playlists ADD COLUMN remoteId TEXT")
                }
            }

        val MIGRATION_5_6 =
            object :
                Migration(5, 6) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE playlists ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0",
                    )
                }
            }

        val MIGRATION_6_7 =
            object :
                Migration(6, 7) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE songs ADD COLUMN albumArtist TEXT NOT NULL DEFAULT ''")
                }
            }

        val MIGRATION_7_8 =
            object :
                Migration(7, 8) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS artist_images (
                            artistName TEXT NOT NULL PRIMARY KEY,
                            imageUrl TEXT,
                            fetchedAt INTEGER NOT NULL
                        )
                        """.trimIndent(),
                    )
                }
            }

        /**
         * A6 (#89) + B3 (#96), one bump:
         * - Indices on the columns `SongDao` filters, groups and orders on. Index names match
         *   Room's generated `index_songs_<column>` so schema validation passes.
         * - `disc` column so a multi-disc album's track numbers survive the scan (MediaStore's
         *   TRACK encodes `disc * 1000 + track`). Backfills to 1, correct for every row scanned
         *   before the split landed.
         */
        val MIGRATION_8_9 =
            object :
                Migration(8, 9) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE songs ADD COLUMN disc INTEGER NOT NULL DEFAULT 1")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_albumId ON songs (albumId)")
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_artist ON songs (artist)")
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS index_songs_albumArtist ON songs (albumArtist)",
                    )
                    db.execSQL("CREATE INDEX IF NOT EXISTS index_songs_rating ON songs (rating)")
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS index_songs_playCount ON songs (playCount)",
                    )
                }
            }

        /**
         * B1 (#91) + B2 (#92) -- library reconciliation.
         * - `deletedAt`: tombstone marker, 0 = live. Mirrors `PlaylistEntity.deletedAt`.
         * - `firstMissedAt`: start of the current miss streak, 0 = not missing. One column
         *   carries both halves of "seen missing twice AND for at least the grace period",
         *   because the stamp lands on miss #1.
         * - `displayName`: MediaStore DISPLAY_NAME, the other half of the re-link match key.
         *
         * All three are constant-default `ADD COLUMN`s, which SQLite applies as metadata only --
         * no row rewrite regardless of table size. The cost lands on the first scan afterwards,
         * which sees every row's `displayName` as stale and issues one full pass of updates. That
         * is expected once and must not be averaged into #92's steady-state measurement.
         */
        val MIGRATION_9_10 =
            object :
                Migration(9, 10) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE songs ADD COLUMN deletedAt INTEGER NOT NULL DEFAULT 0")
                    db.execSQL(
                        "ALTER TABLE songs ADD COLUMN firstMissedAt INTEGER NOT NULL DEFAULT 0",
                    )
                    db.execSQL("ALTER TABLE songs ADD COLUMN displayName TEXT NOT NULL DEFAULT ''")
                }
            }

        /**
         * B5 (#93) -- library metadata hygiene.
         * - `hiddenAt`: user-owned hide flag on songs, 0 = visible.
         * - `artist_alias`: folds a variant name onto a canonical wherever it appears.
         * - `song_override`: per-song tag overrides (title/artist/albumArtist/album).
         * - `songs_resolved`: read-only view composing overrides + aliases + hidden filter.
         *
         * `hiddenAt` is a constant-default ADD COLUMN (metadata-only, no row rewrite).
         * The CREATE VIEW text must match Room's generated DDL exactly; the migration test
         * validates this.
         */
        val MIGRATION_10_11 =
            object :
                Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL(
                        "ALTER TABLE songs ADD COLUMN hiddenAt INTEGER NOT NULL DEFAULT 0",
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `artist_alias` (
                            `variant` TEXT NOT NULL,
                            `canonical` TEXT NOT NULL,
                            `lastModified` INTEGER NOT NULL DEFAULT 0,
                            `deletedAt` INTEGER NOT NULL DEFAULT 0,
                            PRIMARY KEY(`variant`)
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        """
                        CREATE TABLE IF NOT EXISTS `song_override` (
                            `songId` INTEGER NOT NULL,
                            `title` TEXT,
                            `artist` TEXT,
                            `albumArtist` TEXT,
                            `album` TEXT,
                            `lastModified` INTEGER NOT NULL DEFAULT 0,
                            `deletedAt` INTEGER NOT NULL DEFAULT 0,
                            PRIMARY KEY(`songId`),
                            FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE
                        )
                        """.trimIndent(),
                    )
                    db.execSQL(
                        "CREATE INDEX IF NOT EXISTS `index_song_override_songId`" +
                            " ON `song_override` (`songId`)",
                    )
                    // Room-generated CREATE VIEW DDL -- must match exactly or schema
                    // validation fails. Obtained from Room's compile-time output.
                    db.execSQL(
                        """
                                            CREATE VIEW `songs_resolved` AS SELECT
                            s.id                                            AS id,
                            COALESCE(o.title,       s.title)                AS title,
                            COALESCE(a2.canonical,  o.artist,      s.artist)      AS artist,
                            COALESCE(a1.canonical,  o.albumArtist, s.albumArtist) AS albumArtist,
                            COALESCE(o.album,       s.album)                AS album,
                            s.albumId       AS albumId,
                            s.duration      AS duration,
                            s.trackNumber   AS trackNumber,
                            s.disc          AS disc,
                            s.year          AS year,
                            s.dateAdded     AS dateAdded,
                            s.contentUri    AS contentUri,
                            s.albumArtUri   AS albumArtUri,
                            s.displayName   AS displayName,
                            s.playCount     AS playCount,
                            s.rating        AS rating,
                            s.lastPlayed    AS lastPlayed,
                            s.lastModified  AS lastModified,
                            s.deletedAt     AS deletedAt,
                            s.firstMissedAt AS firstMissedAt,
                            s.hiddenAt      AS hiddenAt
                        FROM songs s
                        LEFT JOIN song_override o
                            ON o.songId = s.id AND o.deletedAt = 0
                        LEFT JOIN artist_alias a1
                            ON a1.variant = COALESCE(o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
                        LEFT JOIN artist_alias a2
                            ON a2.variant = COALESCE(o.artist, s.artist) AND a2.deletedAt = 0
                        WHERE s.deletedAt = 0 AND s.hiddenAt = 0
                        """.trimIndent(),
                    )
                }
            }

        /**
         * #146/#147 -- `songs_resolved` baked `hiddenAt = 0` into the view itself, so hiding a
         * song made it invisible to sync (#146: `getAllSongsList`/`hasPendingSongChanges` never
         * saw the hide to push it, and a pulled un-hide could never reach a device that already
         * hid the song locally) and blanked Now Playing the instant the playing song was hidden
         * (#147: `getSongById`/`getRating`'s live `Flow` re-emitted null). Hiding is a browsing
         * concern, not an existence one -- it belongs on the individual browse/search/count
         * queries, not the shared view every read path retargets to.
         *
         * Recreates the view with only `deletedAt = 0` in its WHERE; every browse/search/count
         * query in `SongDao`/`ListeningHistoryDao`/`PlaylistDao` picks up its own `hiddenAt = 0`
         * filter in the same change that adds this migration.
         */
        val MIGRATION_11_12 =
            object :
                Migration(11, 12) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("DROP VIEW IF EXISTS `songs_resolved`")
                    // Room-generated CREATE VIEW DDL -- must match exactly or schema
                    // validation fails. Obtained from Room's compile-time output.
                    db.execSQL(
                        """
                                            CREATE VIEW `songs_resolved` AS SELECT
                            s.id                                            AS id,
                            COALESCE(o.title,       s.title)                AS title,
                            COALESCE(a2.canonical,  o.artist,      s.artist)      AS artist,
                            COALESCE(a1.canonical,  o.albumArtist, s.albumArtist) AS albumArtist,
                            COALESCE(o.album,       s.album)                AS album,
                            s.albumId       AS albumId,
                            s.duration      AS duration,
                            s.trackNumber   AS trackNumber,
                            s.disc          AS disc,
                            s.year          AS year,
                            s.dateAdded     AS dateAdded,
                            s.contentUri    AS contentUri,
                            s.albumArtUri   AS albumArtUri,
                            s.displayName   AS displayName,
                            s.playCount     AS playCount,
                            s.rating        AS rating,
                            s.lastPlayed    AS lastPlayed,
                            s.lastModified  AS lastModified,
                            s.deletedAt     AS deletedAt,
                            s.firstMissedAt AS firstMissedAt,
                            s.hiddenAt      AS hiddenAt
                        FROM songs s
                        LEFT JOIN song_override o
                            ON o.songId = s.id AND o.deletedAt = 0
                        LEFT JOIN artist_alias a1
                            ON a1.variant = COALESCE(o.albumArtist, s.albumArtist) AND a1.deletedAt = 0
                        LEFT JOIN artist_alias a2
                            ON a2.variant = COALESCE(o.artist, s.artist) AND a2.deletedAt = 0
                        WHERE s.deletedAt = 0
                        """.trimIndent(),
                    )
                }
            }
    }
}
