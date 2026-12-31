package com.jpishimwe.syncplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.jpishimwe.syncplayer.model.ALBUM_SUMMARIES_VIEW_NAME
import com.jpishimwe.syncplayer.model.ALBUM_SUMMARIES_VIEW_SQL
import com.jpishimwe.syncplayer.model.ARTIST_SUMMARIES_VIEW_NAME
import com.jpishimwe.syncplayer.model.ARTIST_SUMMARIES_VIEW_SQL
import com.jpishimwe.syncplayer.model.Album
import com.jpishimwe.syncplayer.model.AlbumSpelling
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.ArtistImage
import com.jpishimwe.syncplayer.model.ArtistSpelling
import com.jpishimwe.syncplayer.model.RatingConverter
import com.jpishimwe.syncplayer.model.SONGS_RESOLVED_VIEW_NAME
import com.jpishimwe.syncplayer.model.SONGS_RESOLVED_VIEW_SQL
import com.jpishimwe.syncplayer.model.Song
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import com.jpishimwe.syncplayer.model.SongResolved

/**
 * The exact `CREATE VIEW ...` text Room's generated `onValidateSchema` expects for a
 * `@DatabaseView`-annotated class -- `ViewInfo.equals` is a verbatim text comparison against
 * what `sqlite_master` reports for the view, not a semantic one, so a migration that creates the
 * view with hand-retyped SQL throws on every existing install the moment that text differs from
 * the annotation by so much as a newline or an `IF NOT EXISTS`.
 *
 * This can't be read back off the annotation at runtime the way a validation-style helper
 * normally would: `@DatabaseView` is `AnnotationRetention.BINARY` (Room's own source), so it is
 * present in the `.class` file for KSP to read at compile time but invisible to
 * `Class.getAnnotation()` at runtime -- that returns `null` unconditionally, on every JVM,
 * always. The single source of truth is instead [SONGS_RESOLVED_VIEW_SQL],
 * [ALBUM_SUMMARIES_VIEW_SQL] and [ARTIST_SUMMARIES_VIEW_SQL] themselves: `const val`s the `@DatabaseView` annotations on
 * [Album] / [Artist] and this function both reference, so the annotation and the migration
 * literally cannot drift apart the way the six `SongDao` queries drifted from each other (#158).
 */
internal fun createViewSql(
    viewName: String,
    selectSql: String,
): String = "CREATE VIEW `$viewName` AS ${selectSql.trim()}"

/**
 * The two summary views exactly as schema v11 shipped them (#158), over the raw `songs` table.
 * [SyncPlayerDatabase.MIGRATION_10_11] must keep creating *this* shape: the live constants now
 * read `songs_resolved`, which does not exist until [SyncPlayerDatabase.MIGRATION_11_12]. Room
 * never validates a v11 schema in this build -- every upgrade runs straight on to v12, which drops
 * and recreates both views from its own frozen text -- so these only need to be valid SQL at v11.
 * Frozen history; never edit them.
 */
private const val ALBUM_SUMMARIES_V11_VIEW_SQL =
    """
        SELECT albumId AS id, MAX(album) AS name, MAX(albumArtist) AS artist,
               COUNT(*) AS songCount, MAX(albumArtUri) AS albumArtUri
        FROM songs
        WHERE deletedAt = 0
        GROUP BY albumId
    """

private const val ARTIST_SUMMARIES_V11_VIEW_SQL =
    """
        SELECT albumArtist AS name, COUNT(*) AS songCount,
               COUNT(DISTINCT albumId) AS albumCount,
               COALESCE(ai.imageUrl,
                   (SELECT albumArtUri FROM songs s2
                    WHERE s2.albumArtist = songs.albumArtist
                    AND s2.albumArtUri IS NOT NULL
                    AND s2.deletedAt = 0
                    ORDER BY s2.dateAdded DESC LIMIT 1)
               ) AS artUri
        FROM songs
        LEFT JOIN artist_images ai ON ai.artistName = songs.albumArtist
        WHERE deletedAt = 0
        GROUP BY albumArtist
    """

@Database(
    entities = [
        Song::class, QueueEntity::class,
        PlaylistEntity::class, PlaylistSongCrossRef::class, ListeningHistoryEntity::class,
        ArtistImage::class, ArtistAliasEntity::class, SongOverrideEntity::class,
        ArtistSpelling::class, AlbumSpelling::class,
        SyncChange::class, PlaylistEditNote::class, SongFingerprintRow::class, SongTagLink::class,
        HistorySyncDevice::class, HistorySyncProgress::class,
        HistorySyncPlay::class, HistorySyncRetry::class,
    ],
    views = [SongResolved::class, Album::class, Artist::class],
    version = 17,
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

    abstract fun songSyncDao(): SongSyncDao

    abstract fun songRatingDao(): SongRatingDao

    abstract fun librarySummaryDao(): LibrarySummaryDao

    abstract fun nameSpellingDao(): NameSpellingDao

    abstract fun syncChangeDao(): SyncChangeDao

    abstract fun playlistEditDao(): PlaylistEditDao

    abstract fun songFingerprintDao(): SongFingerprintDao

    abstract fun historySyncDao(): HistorySyncDao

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
         * #158: `SongDao` built the album and artist projections three times each by
         * copy-paste, and the copies had drifted -- two of the three album queries disagreed
         * with the third on what `artist` even meant, and `searchArtists`'s ordering silently
         * diverged from `getAllArtists`'s. Collapses both into the `album_summaries` and
         * `artist_summaries` views ([Album] / [Artist]) so the six call sites read one
         * definition instead of six.
         *
         * Purely additive -- two new views, no table or column changes -- so there is nothing
         * to migrate for existing data and no reasonable case for a destructive migration. Each
         * view is dropped first (without `IF NOT EXISTS` on the create, since Room's expected
         * text -- see [createViewSql] -- doesn't carry one) so the migration stays re-runnable.
         */
        val MIGRATION_10_11 =
            object :
                Migration(10, 11) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("DROP VIEW IF EXISTS `$ALBUM_SUMMARIES_VIEW_NAME`")
                    db.execSQL(
                        createViewSql(ALBUM_SUMMARIES_VIEW_NAME, ALBUM_SUMMARIES_V11_VIEW_SQL),
                    )
                    db.execSQL("DROP VIEW IF EXISTS `$ARTIST_SUMMARIES_VIEW_NAME`")
                    db.execSQL(
                        createViewSql(ARTIST_SUMMARIES_VIEW_NAME, ARTIST_SUMMARIES_V11_VIEW_SQL),
                    )
                }
            }

        /**
         * B5 (#93) -- library metadata hygiene, straight to its final shape. Neither of the
         * branch's two intermediate schemas ever shipped, so there is one migration, not two.
         * - `songs.hiddenAt` (user hide flag, 0 = visible) and `songs.hiddenModifiedAt` (the hidden
         *   group's own sync clock, #150). Constant-default `ADD COLUMN`s: metadata only.
         * - `artist_alias` and `song_override`, with Room's own generated table DDL. Room compares
         *   tables semantically (`TableInfo`), and `song_override`'s FK column is its primary key,
         *   so Room declares no separate index -- creating one here would fail validation.
         * - The views, in dependency order: both summary views are dropped first (they now read
         *   `songs_resolved`), then `songs_resolved`, then the summaries again. Every view is
         *   created from its shared `const val` through [createViewSql], never a retyped literal.
         */
        val MIGRATION_11_12 =
            object :
                Migration(11, 12) {
                override fun migrate(db: SupportSQLiteDatabase) {
                    db.execSQL("ALTER TABLE songs ADD COLUMN hiddenAt INTEGER NOT NULL DEFAULT 0")
                    db.execSQL(
                        "ALTER TABLE songs ADD COLUMN hiddenModifiedAt INTEGER NOT NULL DEFAULT 0",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `artist_alias` (`variant` TEXT NOT NULL, " +
                            "`canonical` TEXT NOT NULL, `lastModified` INTEGER NOT NULL, " +
                            "`deletedAt` INTEGER NOT NULL, PRIMARY KEY(`variant`))",
                    )
                    db.execSQL(
                        "CREATE TABLE IF NOT EXISTS `song_override` (`songId` INTEGER NOT NULL, " +
                            "`title` TEXT, `artist` TEXT, `albumArtist` TEXT, `album` TEXT, " +
                            "`lastModified` INTEGER NOT NULL, `deletedAt` INTEGER NOT NULL, " +
                            "PRIMARY KEY(`songId`), " +
                            "FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) " +
                            "ON UPDATE NO ACTION ON DELETE CASCADE )",
                    )
                    db.execSQL("DROP VIEW IF EXISTS `$ALBUM_SUMMARIES_VIEW_NAME`")
                    db.execSQL("DROP VIEW IF EXISTS `$ARTIST_SUMMARIES_VIEW_NAME`")
                    db.execSQL("DROP VIEW IF EXISTS `$SONGS_RESOLVED_VIEW_NAME`")
                    db.execSQL(createViewSql(SONGS_RESOLVED_VIEW_NAME, SONGS_RESOLVED_V12_VIEW_SQL))
                    db.execSQL(
                        createViewSql(ALBUM_SUMMARIES_VIEW_NAME, ALBUM_SUMMARIES_V12_VIEW_SQL),
                    )
                    db.execSQL(
                        createViewSql(ARTIST_SUMMARIES_VIEW_NAME, ARTIST_SUMMARIES_V12_VIEW_SQL),
                    )
                }
            }
    }
}
