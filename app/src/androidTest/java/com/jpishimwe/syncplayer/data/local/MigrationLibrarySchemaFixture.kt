package com.jpishimwe.syncplayer.data.local

import com.jpishimwe.syncplayer.data.PlaylistRepositoryImpl
import com.jpishimwe.syncplayer.data.sync.PlaylistEditRecorder
import com.jpishimwe.syncplayer.data.sync.PlaylistStateEdits
import com.jpishimwe.syncplayer.data.sync.PlaylistStateProjection
import kotlinx.coroutines.flow.first
import org.junit.Assert.assertEquals

internal suspend fun assertDeviceOnlyPlaylistKeepsItsFile(db: SyncPlayerDatabase) {
    val state = db.playlistStateDao()
    val projection = PlaylistStateProjection(db)
    val transactions = RoomTransactionRunner(db)
    val edits =
        PlaylistEditRecorder(
            db.syncChangeDao(),
            db.playlistEditDao(),
            PlaylistStateEdits(db, projection),
        )
    val repository =
        PlaylistRepositoryImpl(
            db.playlistDao(),
            db.songSyncDao(),
            transactions,
            edits,
            state,
        )

    repository.renamePlaylist(1, "Still on the tablet")

    assertEquals(
        2L,
        repository
            .getPlaylistOccurrences(1)
            .first()
            .single()
            .song.id,
    )
    assertEquals(emptyList<PlaylistStateRow>(), state.unassignedForUpload())
    transactions.run {
        db.songDao().softDeleteSongs(listOf(2L), 10_000)
        projection.refresh(null)
    }
    assertEquals(emptyList<Long>(), repository.getPlaylistOccurrences(1).first().map { it.song.id })
    transactions.run {
        db.songDao().clearMissing(listOf(2L))
        projection.refresh(null)
    }
    assertEquals(
        2L,
        repository
            .getPlaylistOccurrences(1)
            .first()
            .single()
            .song.id,
    )
}

/** Every table of v10, which v13 still has; `songs` gained two columns at v12. */
internal val V10_TABLES =
    listOf(
        "CREATE TABLE `songs` (`id` INTEGER NOT NULL, `title` TEXT NOT NULL, " +
            "`artist` TEXT NOT NULL, `albumArtist` TEXT NOT NULL, `album` TEXT NOT NULL, " +
            "`albumId` INTEGER NOT NULL, `duration` INTEGER NOT NULL, " +
            "`trackNumber` INTEGER NOT NULL, `disc` INTEGER NOT NULL, " +
            "`year` INTEGER NOT NULL, `dateAdded` INTEGER NOT NULL, `contentUri` TEXT, " +
            "`albumArtUri` TEXT, `displayName` TEXT NOT NULL, " +
            "`playCount` INTEGER NOT NULL, `rating` INTEGER NOT NULL, " +
            "`lastPlayed` INTEGER NOT NULL, `lastModified` INTEGER NOT NULL, " +
            "`deletedAt` INTEGER NOT NULL, `firstMissedAt` INTEGER NOT NULL, " +
            "PRIMARY KEY(`id`))",
        "CREATE INDEX `index_songs_albumId` ON `songs` (`albumId`)",
        "CREATE INDEX `index_songs_artist` ON `songs` (`artist`)",
        "CREATE INDEX `index_songs_albumArtist` ON `songs` (`albumArtist`)",
        "CREATE INDEX `index_songs_rating` ON `songs` (`rating`)",
        "CREATE INDEX `index_songs_playCount` ON `songs` (`playCount`)",
        "CREATE TABLE `queue` (`id` TEXT NOT NULL, `songId` INTEGER NOT NULL, " +
            "`position` INTEGER NOT NULL, PRIMARY KEY(`id`))",
        "CREATE TABLE `playlists` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`name` TEXT NOT NULL, `createdAt` INTEGER NOT NULL, `remoteId` TEXT, " +
            "`lastModified` INTEGER NOT NULL, `deletedAt` INTEGER NOT NULL)",
        "CREATE UNIQUE INDEX `index_playlists_remoteId` ON `playlists` (`remoteId`)",
        "CREATE TABLE `playlist_songs` (`id` INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, " +
            "`playlistId` INTEGER NOT NULL, `songId` INTEGER NOT NULL, " +
            "`position` INTEGER NOT NULL)",
        "CREATE TABLE `listening_history` (`id` INTEGER PRIMARY KEY AUTOINCREMENT " +
            "NOT NULL, `songId` INTEGER NOT NULL, `playedAt` INTEGER NOT NULL)",
        "CREATE TABLE `artist_images` (`artistName` TEXT NOT NULL, `imageUrl` TEXT, " +
            "`fetchedAt` INTEGER NOT NULL, PRIMARY KEY(`artistName`))",
    )

internal val V12_TABLES =
    listOf(
        "CREATE TABLE `artist_alias` (`variant` TEXT NOT NULL, " +
            "`canonical` TEXT NOT NULL, `lastModified` INTEGER NOT NULL, " +
            "`deletedAt` INTEGER NOT NULL, PRIMARY KEY(`variant`))",
        "CREATE TABLE `song_override` (`songId` INTEGER NOT NULL, `title` TEXT, " +
            "`artist` TEXT, `albumArtist` TEXT, `album` TEXT, " +
            "`lastModified` INTEGER NOT NULL, `deletedAt` INTEGER NOT NULL, " +
            "PRIMARY KEY(`songId`), FOREIGN KEY(`songId`) REFERENCES `songs`(`id`) " +
            "ON UPDATE NO ACTION ON DELETE CASCADE )",
    )
