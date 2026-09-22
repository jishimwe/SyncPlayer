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
import com.jpishimwe.syncplayer.model.Artist
import com.jpishimwe.syncplayer.model.ArtistImage
import com.jpishimwe.syncplayer.model.RatingConverter
import com.jpishimwe.syncplayer.model.Song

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
 * always. The single source of truth is instead [ALBUM_SUMMARIES_VIEW_SQL] /
 * [ARTIST_SUMMARIES_VIEW_SQL] themselves: `const val`s the `@DatabaseView` annotations on
 * [Album] / [Artist] and this function both reference, so the annotation and the migration
 * literally cannot drift apart the way the six `SongDao` queries drifted from each other (#158).
 */
private fun createViewSql(
    viewName: String,
    selectSql: String,
): String = "CREATE VIEW `$viewName` AS ${selectSql.trim()}"

@Database(
    entities = [
        Song::class, QueueEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        ListeningHistoryEntity::class,
        ArtistImage::class,
    ],
    views = [Album::class, Artist::class],
    version = 11,
    exportSchema = false,
)
@TypeConverters(RatingConverter::class)
abstract class SyncPlayerDatabase : RoomDatabase() {
    abstract fun songDao(): SongDao

    abstract fun queueDao(): QueueDao

    abstract fun playlistDao(): PlaylistDao

    abstract fun listeningHistoryDao(): ListeningHistoryDao

    abstract fun artistImageDao(): ArtistImageDao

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
                    db.execSQL(createViewSql(ALBUM_SUMMARIES_VIEW_NAME, ALBUM_SUMMARIES_VIEW_SQL))
                    db.execSQL("DROP VIEW IF EXISTS `$ARTIST_SUMMARIES_VIEW_NAME`")
                    db.execSQL(createViewSql(ARTIST_SUMMARIES_VIEW_NAME, ARTIST_SUMMARIES_VIEW_SQL))
                }
            }
    }
}
