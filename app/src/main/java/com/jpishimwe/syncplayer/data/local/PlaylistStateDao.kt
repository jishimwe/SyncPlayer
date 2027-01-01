package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert
import com.jpishimwe.syncplayer.model.PlaylistSongOccurrence
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "playlist_entry", primaryKeys = ["account", "playlistId", "entryId"])
data class PlaylistEntryRow(
    val account: String,
    val playlistId: String,
    val entryId: String,
    val fingerprint: String,
    val sortKey: String,
    val position: Int,
    val songId: Long?,
    val preferredSongId: Long? = null,
)

@Entity(tableName = "playlist_state", primaryKeys = ["account", "playlistId", "writer"])
data class PlaylistStateRow(
    val account: String,
    val playlistId: String,
    val writer: String,
    val operations: String,
    val revision: Long = 0,
)

@Entity(tableName = "playlist_sync_progress")
data class PlaylistSyncProgress(
    @PrimaryKey val account: String,
    val lower: Long = 0,
    val upper: Long? = null,
    val pageTime: Long? = null,
    val pageId: String? = null,
    val joined: Boolean = false,
    val legacyJoined: Boolean = false,
)

@Entity(tableName = "playlist_sync_identity", primaryKeys = ["account", "playlistId"])
data class PlaylistSyncIdentity(
    val playlistId: String,
    val account: String,
    val migratedNotes: Boolean,
    val displayId: Long?,
    val localOnly: Boolean = false,
)

data class PlaylistEntrySeed(
    val id: Long,
    val fingerprint: String,
    val songId: Long,
    val position: Int,
)

@Entity(tableName = "playlist_state_retry", primaryKeys = ["account", "documentId"])
data class PlaylistStateRetry(
    val account: String,
    val documentId: String,
)

@Dao
interface PlaylistStateDao {
    @Query(
        """
        SELECT ps.id, f.fingerprint, ps.songId, ps.position FROM playlist_songs ps
        JOIN song_fingerprints f ON f.songId = ps.songId
        WHERE ps.playlistId = :displayId ORDER BY ps.position, ps.id
        """,
    )
    suspend fun displayEntries(displayId: Long): List<PlaylistEntrySeed>

    @Query("SELECT songId FROM playlist_songs WHERE playlistId = :displayId ORDER BY position, id")
    suspend fun displaySongIds(displayId: Long): List<Long>

    @Query(
        """
        UPDATE playlist_entry
        SET songId = CASE WHEN songId = :oldId THEN :newId ELSE songId END,
            preferredSongId = CASE WHEN preferredSongId = :oldId THEN :newId ELSE preferredSongId END
        WHERE songId = :oldId OR preferredSongId = :oldId
        """,
    )
    suspend fun repointSong(
        oldId: Long,
        newId: Long,
    )

    @Query(
        """
        SELECT p.* FROM playlist_state p JOIN playlist_sync_identity i
        ON i.account = p.account AND i.playlistId = p.playlistId
        WHERE p.account = '' AND p.writer = 'local' AND i.localOnly = 0
        """,
    )
    suspend fun unassignedForUpload(): List<PlaylistStateRow>

    @Query(
        """
        SELECT s.*, COALESCE(e.entryId, 'display:' || ps.id) AS occurrenceId
        FROM playlist_songs ps
        JOIN playlists p ON p.id = ps.playlistId
        JOIN songs_resolved s ON s.id = ps.songId
        LEFT JOIN playlist_sync_identity i ON i.displayId = p.id
        LEFT JOIN playlist_entry e ON e.account = i.account AND e.playlistId = i.playlistId
            AND e.position = ps.position
        WHERE p.id = :playlistId AND p.deletedAt = 0 AND p.accountHidden = 0 AND s.hiddenAt = 0
        ORDER BY ps.position, ps.id
        """,
    )
    fun getPlaylistOccurrences(playlistId: Long): Flow<List<PlaylistSongOccurrence>>

    @Upsert
    suspend fun remember(retry: PlaylistStateRetry)

    @Query("SELECT * FROM playlist_state_retry WHERE account = :account")
    suspend fun retries(account: String): List<PlaylistStateRetry>

    @Query("DELETE FROM playlist_state_retry WHERE account = :account AND documentId = :documentId")
    suspend fun forget(
        account: String,
        documentId: String,
    )

    @Query("DELETE FROM playlist_edit_notes WHERE playlistId = :localId AND revision <= :revision")
    suspend fun clearMigratedNotes(
        localId: Long,
        revision: Long,
    )

    @Query(
        "DELETE FROM playlist_state WHERE account = :account AND playlistId = :playlistId AND writer = :writer",
    )
    suspend fun removeState(
        account: String,
        playlistId: String,
        writer: String,
    )

    @Upsert
    suspend fun put(row: PlaylistStateRow)

    @Query("SELECT * FROM playlist_state WHERE account = :account AND playlistId = :playlistId")
    suspend fun forPlaylist(
        account: String,
        playlistId: String,
    ): List<PlaylistStateRow>

    @Query(
        "SELECT * FROM playlist_state WHERE account = :account AND playlistId = :playlistId AND writer = :writer",
    )
    suspend fun authored(
        account: String,
        playlistId: String,
        writer: String,
    ): PlaylistStateRow?

    @Query("SELECT * FROM playlist_state WHERE account = :account AND writer = :writer")
    suspend fun authoredBy(
        account: String,
        writer: String,
    ): List<PlaylistStateRow>

    @Query("SELECT DISTINCT playlistId FROM playlist_state WHERE account = :account")
    suspend fun playlistIds(account: String): List<String>

    @Query(
        "SELECT * FROM playlist_sync_identity WHERE account = :account AND playlistId = :playlistId",
    )
    suspend fun identity(
        account: String,
        playlistId: String,
    ): PlaylistSyncIdentity?

    @Query("SELECT * FROM playlist_sync_identity WHERE displayId = :displayId")
    suspend fun identityForDisplay(displayId: Long): PlaylistSyncIdentity?

    @Query(
        "DELETE FROM playlist_sync_identity WHERE account = :account AND playlistId = :playlistId",
    )
    suspend fun removeIdentity(
        account: String,
        playlistId: String,
    )

    @Query("SELECT * FROM playlist_sync_identity")
    suspend fun identities(): List<PlaylistSyncIdentity>

    @Upsert
    suspend fun putIdentity(identity: PlaylistSyncIdentity)

    @Query("SELECT * FROM playlist_sync_progress WHERE account = :account")
    suspend fun progress(account: String): PlaylistSyncProgress?

    @Upsert
    suspend fun putProgress(progress: PlaylistSyncProgress)

    @Query(
        "SELECT * FROM playlist_entry WHERE account = :account AND playlistId = :playlistId ORDER BY position",
    )
    suspend fun entries(
        account: String,
        playlistId: String,
    ): List<PlaylistEntryRow>

    @Upsert
    suspend fun putEntries(entries: List<PlaylistEntryRow>)

    @Query("DELETE FROM playlist_entry WHERE account = :account AND playlistId = :playlistId")
    suspend fun clearEntries(
        account: String,
        playlistId: String,
    )

    @Query("SELECT * FROM playlists WHERE id = :id")
    suspend fun display(id: Long): PlaylistEntity?

    @Query("SELECT EXISTS(SELECT 1 FROM playlists WHERE remoteId = :remoteId)")
    suspend fun hasDisplayRemoteId(remoteId: String): Boolean

    @Query(
        "UPDATE playlists SET accountHidden = :hidden WHERE id = :id AND accountHidden != :hidden",
    )
    suspend fun hideDisplay(
        id: Long,
        hidden: Boolean,
    )

    @Query(
        """
        SELECT f.songId, f.fingerprint
        FROM song_fingerprints f JOIN songs s ON s.id = f.songId
        WHERE s.deletedAt = 0 ORDER BY f.songId
        """,
    )
    suspend fun availableFiles(): List<SongFingerprintRow>
}
