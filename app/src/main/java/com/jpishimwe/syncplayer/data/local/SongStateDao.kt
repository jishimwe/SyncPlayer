package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(tableName = "song_state", primaryKeys = ["account", "deviceId", "fingerprint"])
data class SongStateRow(
    val account: String,
    val deviceId: String,
    val fingerprint: String,
    val revision: Long = 0,
    val startingCount: Int = 0,
    val startingLastPlayed: Long = 0,
    val rating: Int = 0,
    val ratingTime: Long = 0,
    val hidden: Boolean = false,
    val hiddenTime: Long = 0,
    val title: String? = null,
    val artist: String? = null,
    val albumArtist: String? = null,
    val album: String? = null,
    val tagsTime: Long = 0,
    val previousTags: String = "",
    val ratingRevision: Long = 0,
    val hiddenRevision: Long = 0,
    val tagsRevision: Long = 0,
)

@Entity(tableName = "song_state_ack", primaryKeys = ["account", "deviceId", "fingerprint"])
data class SongStateAck(
    val account: String,
    val deviceId: String,
    val fingerprint: String,
    val localRevision: Long,
    val cloudRevision: Long,
)

@Entity(
    tableName = "song_state_links",
    primaryKeys = ["account", "fingerprint", "previousFingerprint"],
)
data class SongStateLink(
    val account: String,
    val fingerprint: String,
    val previousFingerprint: String,
    val linkedThrough: Long,
)

@Entity(tableName = "song_state_progress")
data class SongStateProgress(
    @PrimaryKey val account: String,
    val lower: Long = 0,
    val upper: Long? = null,
    val pageTime: Long? = null,
    val pageId: String? = null,
    val joined: Boolean = false,
    val legacyJoined: Boolean = false,
)

data class SongStateFile(
    val songId: Long,
    val fingerprint: String,
    val localHide: Boolean,
    val localTags: Boolean,
)

@Entity(tableName = "song_file_exceptions", primaryKeys = ["songId", "kind"])
data class SongFileException(
    val songId: Long,
    val kind: String,
)

@Dao
interface SongStateDao {
    @Query("SELECT EXISTS(SELECT 1 FROM song_file_exceptions WHERE songId = :id AND kind = :kind)")
    suspend fun hasFileException(
        id: Long,
        kind: String,
    ): Boolean

    @Upsert
    suspend fun keepOnFile(exception: SongFileException)

    @Query("UPDATE OR REPLACE song_file_exceptions SET songId = :newId WHERE songId = :oldId")
    suspend fun moveFileExceptions(
        oldId: Long,
        newId: Long,
    )

    @Query(
        """
        SELECT EXISTS(SELECT 1 FROM song_state)
            OR EXISTS(SELECT 1 FROM local_song_baselines)
            OR EXISTS(SELECT 1 FROM history_sync_plays)
            OR EXISTS(SELECT 1 FROM listening_history WHERE counted = 1)
        """,
    )
    suspend fun hasProjectionFacts(): Boolean

    @Query("DELETE FROM song_override WHERE songId = :songId")
    suspend fun clearProjectedTags(songId: Long)

    @Query(
        """
        INSERT INTO song_state_links (account, fingerprint, previousFingerprint, linkedThrough)
        VALUES (:account, :fingerprint, :previous, :through)
        ON CONFLICT(account, fingerprint, previousFingerprint) DO UPDATE SET
            linkedThrough = MAX(song_state_links.linkedThrough, excluded.linkedThrough)
        """,
    )
    suspend fun addLink(
        account: String,
        fingerprint: String,
        previous: String,
        through: Long,
    )

    @Query(
        "SELECT fingerprint, previousFingerprint, linkedThrough FROM song_state_links WHERE account = :account",
    )
    suspend fun links(account: String?): List<SongTagLink>

    @Query("SELECT account FROM history_display_account WHERE singleton = 0")
    suspend fun displayedAccount(): String?

    @Query(
        "SELECT COUNT(*) FROM song_fingerprints f JOIN songs s ON s.id = f.songId WHERE f.fingerprint = :fingerprint",
    )
    suspend fun fileCount(fingerprint: String): Int

    @Query(
        """
        SELECT f.songId, f.fingerprint,
            EXISTS(SELECT 1 FROM song_file_exceptions e WHERE e.songId = f.songId AND e.kind = 'song_hidden')
                AS localHide,
            EXISTS(SELECT 1 FROM song_file_exceptions e WHERE e.songId = f.songId AND e.kind = 'song_override')
                AS localTags
        FROM song_fingerprints f JOIN songs s ON s.id = f.songId
        """,
    )
    suspend fun files(): List<SongStateFile>

    @Upsert
    suspend fun put(row: SongStateRow)

    @Query("SELECT * FROM song_state WHERE account = :account OR account = ''")
    suspend fun visible(account: String?): List<SongStateRow>

    @Query("SELECT * FROM song_state WHERE account = :account AND deviceId != 'legacy'")
    suspend fun sharedStates(account: String): List<SongStateRow>

    @Query("SELECT * FROM song_state WHERE account = :account AND deviceId = 'legacy'")
    suspend fun legacyStates(account: String): List<SongStateRow>

    @Query("SELECT * FROM song_state WHERE account = '' AND fingerprint = :fingerprint")
    suspend fun local(fingerprint: String): SongStateRow?

    @Query(
        """
        SELECT l.* FROM song_state l LEFT JOIN song_state remote
        ON remote.fingerprint = l.fingerprint AND remote.account = :account AND remote.deviceId = :deviceId
        LEFT JOIN song_state_ack ack
        ON ack.fingerprint = l.fingerprint AND ack.account = :account AND ack.deviceId = :deviceId
        WHERE l.account = '' AND (ack.localRevision IS NULL OR ack.localRevision < l.revision
            OR remote.revision IS NULL OR remote.revision < ack.cloudRevision)
        """,
    )
    suspend fun pending(
        account: String,
        deviceId: String,
    ): List<SongStateRow>

    @Query(
        "SELECT * FROM song_state_ack WHERE account = :account AND deviceId = :deviceId AND fingerprint = :fingerprint",
    )
    suspend fun acknowledgement(
        account: String,
        deviceId: String,
        fingerprint: String,
    ): SongStateAck?

    @Upsert
    suspend fun acknowledge(ack: SongStateAck)

    @Query("SELECT * FROM song_state_progress WHERE account = :account")
    suspend fun progress(account: String): SongStateProgress?

    @Upsert
    suspend fun saveProgress(progress: SongStateProgress)
}
