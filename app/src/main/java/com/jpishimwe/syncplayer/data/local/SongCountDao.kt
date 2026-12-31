package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.PrimaryKey
import androidx.room.Query
import androidx.room.Upsert

@Entity(tableName = "history_display_account")
data class HistoryDisplayAccount(
    @PrimaryKey val singleton: Int = 0,
    val account: String?,
)

@Dao
interface SongCountDao {
    @Query(
        """
        INSERT INTO listening_history (songId, playedAt, syncSent, fingerprint, recordingAccount, counted)
        VALUES (
            :songId, :playedAt, 0,
            (SELECT fingerprint FROM song_fingerprints WHERE songId = :songId), :account, 1
        )
        """,
    )
    suspend fun recordCountedPlay(
        songId: Long,
        playedAt: Long,
        account: String?,
    )

    @Upsert
    suspend fun showAccount(account: HistoryDisplayAccount)

    @Query(
        """
        WITH RECURSIVE edges AS (
            SELECT fingerprint, previousFingerprint, linkedThrough FROM song_tag_links
            UNION
            SELECT fingerprint, previousFingerprint, linkedThrough FROM song_state_links WHERE account = :account
        ),
        linked(root, fingerprint, through) AS (
            SELECT DISTINCT fingerprint, fingerprint, 9223372036854775807 FROM song_fingerprints
            UNION
            SELECT linked.root, edge.previousFingerprint, MIN(linked.through, edge.linkedThrough)
            FROM linked JOIN edges edge ON edge.fingerprint = linked.fingerprint
        ),
        active_plays AS (
            SELECT fingerprint, playedAt, counted FROM history_sync_plays WHERE account = :account
            UNION ALL
            SELECT h.fingerprint, h.playedAt, h.counted FROM listening_history h
            WHERE h.syncAccount IS NULL
              AND (h.recordingAccount IS NULL OR h.recordingAccount = :account)
              AND NOT EXISTS (
                  SELECT 1 FROM history_sync_plays p
                  WHERE p.account = :account AND p.fingerprint = h.fingerprint AND p.playedAt = h.playedAt AND p.sent = 1
              )
        ),
        counts AS (
            SELECT linked.root,
                COUNT(DISTINCT CASE WHEN p.counted = 0 THEN p.playedAt END) AS oldCount,
                COUNT(DISTINCT CASE WHEN p.counted = 1 THEN p.fingerprint || ':' || p.playedAt END) AS newCount,
                MAX(p.playedAt) AS lastPlayed
            FROM linked JOIN active_plays p
              ON p.fingerprint = linked.fingerprint AND p.playedAt <= linked.through
            GROUP BY linked.root
        ),
        baselines AS (
            SELECT linked.root, MAX(b.playCount) AS playCount,
                MAX(MIN(b.lastPlayed, linked.through)) AS lastPlayed
            FROM linked JOIN (
                SELECT fingerprint, playCount, lastPlayed FROM local_song_baselines
                UNION ALL
                SELECT fingerprint, startingCount, startingLastPlayed FROM song_state WHERE account = :account
            ) b ON b.fingerprint = linked.fingerprint
            GROUP BY linked.root
        ),
        projected AS (
            SELECT f.songId,
                MAX(COALESCE(c.oldCount, 0), COALESCE(b.playCount, 0)) + COALESCE(c.newCount, 0) AS playCount,
                MAX(COALESCE(c.lastPlayed, 0), COALESCE(b.lastPlayed, 0)) AS lastPlayed
            FROM song_fingerprints f
            LEFT JOIN counts c ON c.root = f.fingerprint
            LEFT JOIN baselines b ON b.root = f.fingerprint
        )
        UPDATE songs
        SET playCount = (SELECT p.playCount FROM projected p WHERE p.songId = songs.id),
            lastPlayed = (SELECT p.lastPlayed FROM projected p WHERE p.songId = songs.id)
        WHERE id IN (
            SELECT songId FROM projected p WHERE songs.playCount != p.playCount OR songs.lastPlayed != p.lastPlayed
        )
        """,
    )
    suspend fun projectCounts(account: String?)
}
