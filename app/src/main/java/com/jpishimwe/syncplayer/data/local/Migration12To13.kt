package com.jpishimwe.syncplayer.data.local

import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase

/**
 * Picks, for each `remoteId`, the one playlist row to keep: the newest `lastModified`, ties to
 * the lowest id. A deletion sets `lastModified` to its `deletedAt`, so a tombstone that is the
 * newest change wins and the playlist stays deleted. [outer] is the alias (or table name) of the
 * row being tested.
 */
private fun keeperIdFor(outer: String) =
    "(SELECT q.id FROM playlists q WHERE q.remoteId = $outer.remoteId " +
        "ORDER BY q.lastModified DESC, q.id ASC LIMIT 1)"

/**
 * Playlist duplicates, cleaned up and made impossible. Two syncs racing each inserted their own
 * local row for the same remote document, so one `remoteId` could appear on several rows. Nothing
 * stopped it: the sync matched on `remoteId` but the column was not unique.
 *
 * - Delete the members of every losing row, then the row itself. There is no foreign key between
 *   `playlist_songs` and `playlists`, so the members must go explicitly, and first, while the
 *   losers can still be told apart from the keeper.
 * - Rows with no `remoteId` (a playlist that has never synced) are untouched; SQLite allows any
 *   number of NULLs under a unique index.
 * - The index name is the one Room generates for `@Index(value = ["remoteId"], unique = true)`
 *   on [PlaylistEntity]: a mismatch fails Room's schema validation on every upgrading install.
 */
val MIGRATION_12_13 =
    object : Migration(12, 13) {
        override fun migrate(db: SupportSQLiteDatabase) {
            db.execSQL(
                "DELETE FROM playlist_songs WHERE playlistId IN (" +
                    "SELECT p.id FROM playlists p WHERE p.remoteId IS NOT NULL " +
                    "AND p.id <> ${keeperIdFor("p")})",
            )
            db.execSQL(
                "DELETE FROM playlists WHERE remoteId IS NOT NULL " +
                    "AND id <> ${keeperIdFor("playlists")}",
            )
            db.execSQL(
                "CREATE UNIQUE INDEX IF NOT EXISTS `index_playlists_remoteId` " +
                    "ON `playlists` (`remoteId`)",
            )
        }
    }
