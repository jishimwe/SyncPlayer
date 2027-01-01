package com.jpishimwe.syncplayer.data.sync

import android.content.Context
import androidx.room.Room
import androidx.room.testing.MigrationTestHelper
import androidx.sqlite.db.SupportSQLiteDatabase
import com.google.firebase.firestore.FirebaseFirestore
import com.jpishimwe.syncplayer.data.local.MIGRATION_16_17
import com.jpishimwe.syncplayer.data.local.MIGRATION_17_18
import com.jpishimwe.syncplayer.data.local.MIGRATION_18_19
import com.jpishimwe.syncplayer.data.local.MIGRATION_19_20
import com.jpishimwe.syncplayer.data.local.MIGRATION_20_21
import com.jpishimwe.syncplayer.data.local.MIGRATION_21_22
import com.jpishimwe.syncplayer.data.local.RoomTransactionRunner
import com.jpishimwe.syncplayer.data.local.SyncPlayerDatabase
import kotlinx.coroutines.flow.first

internal const val LEGACY_TRACK = "1111111111111111"
private const val PRIVATE_TRACK = "2222222222222222"
internal const val SHARED_PLAYLIST = "shared"
internal const val PRIVATE_PLAYLIST = "private"
internal const val DELETED_PLAYLIST = "deleted-offline"

internal fun legacyPlaylist(): FirestorePlaylist =
    FirestorePlaylist(
        name = "Shared",
        createdAt = 1000,
        lastModified = 1000,
        songs = listOf(FirestorePlaylistSong(LEGACY_TRACK, 0)),
    )

internal class LegacyRecoveryDevice(
    val db: SyncPlayerDatabase,
    private val account: String,
    private val protocol: ServerHistorySync,
) {
    suspend fun sync() = protocol.sync(account, 0)

    suspend fun playCount(): Int? =
        db
            .songDao()
            .getSongById(1)
            .first()
            ?.playCount
}

internal fun openLegacyDevice(
    context: Context,
    migrations: MigrationTestHelper,
    firestore: FirebaseFirestore,
    account: String,
    version: Int,
    tablet: Boolean,
): LegacyRecoveryDevice {
    val role = if (tablet) "tablet" else "phone"
    val name = "upgrade-$role.db"
    migrations.createDatabase(name, version).use { sql ->
        sql.seedPlaylistData(version, tablet)
        if (version == 21) {
            sql.seedPreviouslyJoined(account, role, HistoryInstallation(context).id(), tablet)
        }
    }
    return reopenRecoveryDevice(context, firestore, account, tablet)
}

internal fun reopenRecoveryDevice(
    context: Context,
    firestore: FirebaseFirestore,
    account: String,
    tablet: Boolean,
): LegacyRecoveryDevice {
    val role = if (tablet) "tablet" else "phone"
    val name = "upgrade-$role.db"
    val db =
        Room
            .databaseBuilder(context, SyncPlayerDatabase::class.java, name)
            .addMigrations(
                MIGRATION_16_17,
                MIGRATION_17_18,
                MIGRATION_18_19,
                MIGRATION_19_20,
                MIGRATION_20_21,
                MIGRATION_21_22,
            ).build()
    val auth = HistoryTestAuth()
    auth.account = account
    val repository = SyncRepositoryImpl(firestore)
    val transactions = RoomTransactionRunner(db)
    val songProjection = SongStateProjection(db)
    val playlistProjection = PlaylistStateProjection(db)
    val songSync =
        ServerSongStateSync(
            FirestoreSongStateCloud(firestore),
            repository,
            db.songStateDao(),
            db.songFingerprintDao(),
            songProjection,
            transactions,
            auth,
        )
    val playlistSync =
        ServerPlaylistSync(
            db,
            FirestorePlaylistStateCloud(firestore),
            repository,
            PlaylistLegacyJoin(db, playlistProjection),
            playlistProjection,
            transactions,
            auth,
            context,
        )
    val protocol =
        ServerHistorySync(
            FirestoreHistoryCloud(firestore),
            db.historySyncDao(),
            db.listeningHistoryDao(),
            transactions,
            auth,
            HistoryInstallation(context),
            songStates = songSync,
            songProjection = songProjection,
            playlistStates = playlistSync,
        )
    return LegacyRecoveryDevice(db, account, protocol)
}

private fun SupportSQLiteDatabase.seedPlaylistData(
    version: Int,
    tablet: Boolean,
) {
    for (id in 1..2) {
        val count = if (tablet && id == 2) 25 else 0
        execSQL(
            """
            INSERT INTO songs (id, title, artist, albumArtist, album, albumId, duration, trackNumber, disc,
                year, dateAdded, displayName, playCount, rating, lastPlayed, lastModified, deletedAt,
                firstMissedAt, hiddenAt, hiddenModifiedAt)
            VALUES (?, 'Song', '', '', '', 1, 2000, 0, 1, 0, 0, 'file', ?, 0, 0, 0, 0, 0, 0, 0)
            """.trimIndent(),
            arrayOf(id, count),
        )
        execSQL(
            "INSERT INTO song_fingerprints VALUES (?, ?)",
            arrayOf<Any?>(id, if (id == 1) LEGACY_TRACK else PRIVATE_TRACK),
        )
    }
    execSQL(
        "INSERT INTO playlists (id,name,createdAt,remoteId,lastModified,deletedAt) VALUES (10,?,1000,'shared',2000,0)",
        arrayOf(if (tablet) "Edited before upgrade" else "Shared"),
    )
    execSQL("INSERT INTO playlist_songs (playlistId,songId,position) VALUES (10,1,0)")
    execSQL(
        "INSERT INTO playlists (id,name,createdAt,remoteId,lastModified,deletedAt) " +
            "VALUES (13,'Deleted offline',1000,?,2000,?)",
        arrayOf<Any?>(DELETED_PLAYLIST, if (tablet) 2000 else 0),
    )
    execSQL("INSERT INTO playlist_songs (playlistId,songId,position) VALUES (13,1,0)")
    if (!tablet) return
    execSQL("INSERT INTO playlist_songs (playlistId,songId,position) VALUES (10,2,1)")
    execSQL(
        "INSERT INTO playlists (id,name,createdAt,remoteId,lastModified,deletedAt) " +
            "VALUES (11,'Tablet only',1000,'private',1000,0)",
    )
    execSQL("INSERT INTO playlist_songs (playlistId,songId,position) VALUES (11,2,0)")
    execSQL(
        """
        INSERT INTO playlist_edit_notes (playlistId,revision,operation,value,retainedForJoin)
        VALUES (10,1,'rename','Edited before upgrade',0),(10,1,'add',?,0),(11,1,'add',?,0),
               (13,1,'delete',NULL,0)
        """.trimIndent(),
        arrayOf(PRIVATE_TRACK, PRIVATE_TRACK),
    )
    execSQL(
        "INSERT INTO sync_changes VALUES ('playlist','10',1,0),('playlist','11',1,0),('playlist','13',1,0)",
    )
    if (version == 16) {
        execSQL(
            "INSERT INTO listening_history (songId,playedAt,syncSent,fingerprint) VALUES (2,50,0,?)",
            arrayOf(PRIVATE_TRACK),
        )
    } else {
        execSQL(
            "INSERT INTO listening_history (songId,playedAt,syncSent,fingerprint,localOnly) " +
                "VALUES (2,50,0,?,1)",
            arrayOf(PRIVATE_TRACK),
        )
    }
}

private fun SupportSQLiteDatabase.seedPreviouslyJoined(
    account: String,
    role: String,
    installation: String,
    tablet: Boolean,
) {
    execSQL(
        "INSERT INTO history_sync_device VALUES (0,?,?,?,0,?)",
        arrayOf(installation, role, account, account),
    )
    execSQL(
        "INSERT INTO history_sync_progress VALUES (?,0,NULL,NULL,NULL,NULL,1,1)",
        arrayOf(account),
    )
    execSQL("INSERT INTO song_state_progress VALUES (?,0,NULL,NULL,NULL,1,1)", arrayOf(account))
    execSQL("INSERT INTO playlist_sync_progress VALUES (?,0,NULL,NULL,NULL,1,1)", arrayOf(account))
    val add =
        PlaylistOperation.Add(
            "old:$LEGACY_TRACK:1",
            1,
            LEGACY_TRACK,
            PlaylistOrderKey.initial(0),
        )
    val snapshot =
        PlaylistOperationCodec.encode(
            listOf(PlaylistOperation.Name("old:name", 1, "Shared"), add),
        )
    execSQL(
        "INSERT INTO playlist_state VALUES (?,'shared','legacy',?,0)",
        arrayOf(account, snapshot),
    )
    val displayId = if (tablet) 12 else 10
    if (tablet) {
        execSQL(
            "INSERT INTO playlists (id,name,createdAt,remoteId,lastModified,deletedAt) " +
                "VALUES (12,'Shared',1000,'account-display',1000,0)",
        )
        execSQL(
            "INSERT INTO playlist_sync_identity VALUES ('shared','',0,10,1),('private','',0,11,1)",
        )
        execSQL("INSERT INTO local_song_baselines VALUES (?,25,0)", arrayOf(PRIVATE_TRACK))
        execSQL("INSERT INTO playlist_songs (playlistId,songId,position) VALUES (12,1,0)")
        execSQL(
            "INSERT INTO playlist_sync_identity VALUES (?,'',0,13,1)",
            arrayOf(DELETED_PLAYLIST),
        )
    } else {
        val deletedSnapshot =
            PlaylistOperationCodec.encode(
                listOf(PlaylistOperation.Name("old:name", 1, "Deleted offline"), add),
            )
        execSQL(
            "INSERT INTO playlist_state VALUES (?,?,'legacy',?,0)",
            arrayOf(account, DELETED_PLAYLIST, deletedSnapshot),
        )
        execSQL(
            "INSERT INTO playlist_sync_identity VALUES (?,?,1,13,0)",
            arrayOf(DELETED_PLAYLIST, account),
        )
    }
    execSQL(
        "INSERT INTO playlist_sync_identity VALUES ('shared',?,1,?,0)",
        arrayOf<Any?>(account, displayId),
    )
}
