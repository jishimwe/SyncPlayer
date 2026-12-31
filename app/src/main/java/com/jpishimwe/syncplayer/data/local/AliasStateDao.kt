package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(tableName = "alias_state", primaryKeys = ["account", "writer", "variant"])
data class AliasStateRow(
    val account: String,
    val writer: String,
    val variant: String,
    val canonical: String,
    val modifiedAt: Long,
    val deleted: Boolean,
    val revision: Long = 0,
    val editId: String = "",
    val previousEdits: String = "",
    val legacyOrder: Long = 0,
)

@Entity(tableName = "alias_sync_ack", primaryKeys = ["account", "writer", "variant"])
data class AliasSyncAck(
    val account: String,
    val writer: String,
    val variant: String,
    val localRevision: Long,
    val serverRevision: Long,
)

@Entity(tableName = "alias_sync_progress")
data class AliasSyncProgress(
    @PrimaryKey val account: String,
    val lower: Long = 0,
    val upper: Long? = null,
    val pageTime: Long? = null,
    val pageId: String? = null,
    val joined: Boolean = false,
    val legacyJoined: Boolean = false,
)

@Entity(tableName = "alias_sync_retry", primaryKeys = ["account", "documentId"])
data class AliasSyncRetry(
    val account: String,
    val documentId: String,
)

@Dao
interface AliasStateDao {
    @Upsert
    suspend fun put(row: AliasStateRow)

    @Query("SELECT * FROM alias_state WHERE account = :account OR account = ''")
    suspend fun visible(account: String?): List<AliasStateRow>

    @Query(
        "SELECT * FROM alias_state WHERE account = :account AND writer = :writer AND variant = :variant",
    )
    suspend fun authored(
        account: String,
        writer: String,
        variant: String,
    ): AliasStateRow?

    @Query("SELECT * FROM alias_state WHERE account = :account AND writer = :writer")
    suspend fun authoredBy(
        account: String,
        writer: String,
    ): List<AliasStateRow>

    @Query(
        """
        SELECT l.* FROM alias_state l
        LEFT JOIN alias_state r ON r.account = l.account AND r.writer = :device AND r.variant = l.variant
        LEFT JOIN alias_sync_ack ack
            ON ack.account = l.account AND ack.writer = :device AND ack.variant = l.variant
        WHERE l.account = :account AND l.writer = 'local'
            AND (ack.localRevision IS NULL OR ack.localRevision < l.revision
                OR r.revision IS NULL OR r.revision < ack.serverRevision OR r.modifiedAt < l.modifiedAt
                OR (r.modifiedAt = l.modifiedAt AND r.legacyOrder < l.legacyOrder))
        """,
    )
    suspend fun pending(
        account: String,
        device: String,
    ): List<AliasStateRow>

    @Query(
        "DELETE FROM alias_state WHERE account = :account AND writer = :writer AND variant = :variant",
    )
    suspend fun remove(
        account: String,
        writer: String,
        variant: String,
    )

    @Query(
        "SELECT * FROM alias_sync_ack WHERE account = :account AND writer = :writer AND variant = :variant",
    )
    suspend fun ack(
        account: String,
        writer: String,
        variant: String,
    ): AliasSyncAck?

    @Upsert
    suspend fun acknowledge(ack: AliasSyncAck)

    @Query("SELECT * FROM alias_sync_progress WHERE account = :account")
    suspend fun progress(account: String): AliasSyncProgress?

    @Upsert
    suspend fun saveProgress(progress: AliasSyncProgress)

    @Query("SELECT * FROM alias_sync_retry WHERE account = :account")
    suspend fun retries(account: String): List<AliasSyncRetry>

    @Upsert
    suspend fun remember(retry: AliasSyncRetry)

    @Query("DELETE FROM alias_sync_retry WHERE account = :account AND documentId = :documentId")
    suspend fun forget(
        account: String,
        documentId: String,
    )

    @Query("DELETE FROM artist_alias")
    suspend fun clearDisplay()
}
