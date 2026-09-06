package com.jpishimwe.syncplayer.data.local

import androidx.room.Database
import androidx.room.RoomDatabase
import androidx.room.TypeConverters
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.jpishimwe.syncplayer.model.ArtistImage
import com.jpishimwe.syncplayer.model.RatingConverter
import com.jpishimwe.syncplayer.model.Song

@Database(
    entities = [
        Song::class, QueueEntity::class,
        PlaylistEntity::class,
        PlaylistSongCrossRef::class,
        ListeningHistoryEntity::class,
        ArtistImage::class,
    ],
    version = 9,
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
    }
}
