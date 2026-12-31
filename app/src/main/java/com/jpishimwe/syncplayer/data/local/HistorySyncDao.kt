package com.jpishimwe.syncplayer.data.local

import androidx.room.ColumnInfo
import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert

@Entity(tableName = "history_sync_device")
data class HistorySyncDevice(
    @PrimaryKey val singleton: Int = 0,
    val installation: String,
    val deviceId: String,
    val account: String,
    val legacyLastSync: Long,
    val projectedAccount: String? = null,
)

@Entity(tableName = "history_sync_progress")
data class HistorySyncProgress(
    @PrimaryKey val account: String,
    val lower: Long = 0L,
    val upper: Long? = null,
    val pageTime: Long? = null,
    val pageId: String? = null,
    val legacyId: String? = null,
    val joined: Boolean = false,
    val modernJoined: Boolean = false,
)

@Entity(tableName = "history_sync_plays", primaryKeys = ["account", "fingerprint", "playedAt"])
data class HistorySyncPlay(
    val account: String,
    val fingerprint: String,
    val playedAt: Long,
    val sent: Boolean,
    @ColumnInfo(defaultValue = "0") val counted: Boolean = false,
)

@Entity(tableName = "history_sync_retries", primaryKeys = ["account", "documentId", "legacy"])
data class HistorySyncRetry(
    val account: String,
    val documentId: String,
    val legacy: Boolean,
)

@Dao
interface HistorySyncDao {
    @Query("SELECT * FROM history_sync_device WHERE singleton = 0")
    suspend fun device(): HistorySyncDevice?

    @Upsert
    suspend fun putDevice(device: HistorySyncDevice)

    @Query("SELECT * FROM history_sync_progress WHERE account = :account")
    suspend fun progress(account: String): HistorySyncProgress?

    @Upsert
    suspend fun putProgress(progress: HistorySyncProgress)

    @Upsert
    suspend fun confirm(plays: List<HistorySyncPlay>)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun importLegacy(plays: List<HistorySyncPlay>)

    @Query("SELECT * FROM history_sync_plays WHERE account = :account AND sent = 0")
    suspend fun pending(account: String): List<HistorySyncPlay>

    @Query("SELECT EXISTS(SELECT 1 FROM history_sync_plays WHERE account = :account AND sent = 0)")
    suspend fun hasPending(account: String): Boolean

    @Query(
        """
        UPDATE listening_history SET syncSent = 1
        WHERE syncSent = 0 AND syncAccount IS NULL AND localOnly = 0
          AND (recordingAccount IS NULL OR recordingAccount = :account) AND EXISTS (
            SELECT 1 FROM history_sync_plays p
            WHERE p.account = :account AND p.sent = 1 AND p.fingerprint = listening_history.fingerprint
                AND p.playedAt = listening_history.playedAt
        )
        """,
    )
    suspend fun acknowledgeKnownLocal(account: String)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun remember(retries: List<HistorySyncRetry>)

    @Query("SELECT * FROM history_sync_retries WHERE account = :account")
    suspend fun retries(account: String): List<HistorySyncRetry>

    @Query(
        "DELETE FROM history_sync_retries WHERE account = :account AND documentId = :id AND legacy = :legacy",
    )
    suspend fun forget(
        account: String,
        id: String,
        legacy: Boolean,
    )

    @Query(
        "DELETE FROM listening_history WHERE syncAccount IS NOT NULL AND syncAccount IS NOT :account",
    )
    suspend fun clearOtherDownloadedHistory(account: String?)

    @Query(
        "UPDATE history_sync_device SET projectedAccount = NULL WHERE projectedAccount IS NOT :account",
    )
    suspend fun deactivateOtherProjection(account: String?)

    @Transaction
    suspend fun hideOtherAccounts(account: String?) {
        deactivateOtherProjection(account)
        clearOtherDownloadedHistory(account)
    }

    @Query(
        """
        UPDATE listening_history SET syncSent = 0
        WHERE syncAccount IS NULL AND localOnly = 0 AND fingerprint IS NOT NULL
          AND (recordingAccount IS NULL OR recordingAccount = :account)
        """,
    )
    suspend fun resetLocalHistory(account: String)

    @Query(
        """
        SELECT * FROM listening_history
        WHERE syncSent = 0 AND syncAccount IS NULL AND localOnly = 0 AND fingerprint IS NOT NULL
          AND (recordingAccount IS NULL OR recordingAccount = :account)
        ORDER BY id
        """,
    )
    suspend fun pendingLocal(account: String? = null): List<ListeningHistoryEntity>

    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM listening_history
        WHERE syncSent = 0 AND syncAccount IS NULL AND localOnly = 0 AND fingerprint IS NOT NULL
          AND (recordingAccount IS NULL OR recordingAccount = :account))
        """,
    )
    suspend fun hasPendingLocal(account: String? = null): Boolean

    /**
     * The account table keeps everything. Only plays with a file on this device enter the existing
     * display history. Row identity there can later be moved by the normal library relinker.
     */
    @Query(
        """
        INSERT INTO listening_history (songId, playedAt, syncSent, fingerprint, syncAccount)
        SELECT matching.songId, p.playedAt, 1, p.fingerprint, p.account
        FROM history_sync_plays p
        JOIN (
            SELECT f.fingerprint, MAX(s.id) AS songId
            FROM song_fingerprints f JOIN songs s ON s.id = f.songId AND s.deletedAt = 0
            GROUP BY f.fingerprint
        ) matching ON matching.fingerprint = p.fingerprint
        WHERE p.account = (SELECT projectedAccount FROM history_sync_device WHERE singleton = 0)
          AND NOT EXISTS (
            SELECT 1 FROM listening_history h WHERE h.playedAt = p.playedAt
              AND (h.fingerprint = p.fingerprint OR (h.fingerprint IS NULL AND h.songId = matching.songId))
              AND (h.recordingAccount IS NULL OR h.recordingAccount = p.account)
          )
        """,
    )
    suspend fun projectActiveHistory()
}
