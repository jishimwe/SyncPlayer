package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Entity
import androidx.room.Query

@Entity(tableName = "sync_changes", primaryKeys = ["kind", "itemKey"])
data class SyncChange(
    val kind: String,
    val itemKey: String,
    val changed: Long,
    val sent: Long,
) {
    companion object {
        const val SONG_METADATA = "song_metadata"
        const val SONG_RATING = "song_rating"
        const val SONG_HIDDEN = "song_hidden"
        const val SONG_OVERRIDE = "song_override"
        const val PLAYLIST = "playlist"
        const val ARTIST_ALIAS = "artist_alias"
        const val LEGACY_BOOTSTRAP = "legacy_bootstrap"
    }
}

@Dao
interface SyncChangeDao {
    @Query(
        "SELECT id FROM songs_resolved WHERE album = $SHOWN_ALBUM_SQL AND albumArtist = $SHOWN_ALBUM_ARTIST_SQL",
    )
    suspend fun albumSongIds(
        album: String,
        albumArtist: String,
    ): List<Long>

    @Query("SELECT id FROM songs_resolved WHERE $SHOWN_ARTIST_SQL IN (artist, albumArtist)")
    suspend fun artistSongIds(artist: String): List<Long>

    @Query(
        """
        INSERT INTO sync_changes (kind, itemKey, changed, sent) VALUES (:kind, :itemKey, 1, 0)
        ON CONFLICT(kind, itemKey) DO UPDATE SET changed = changed + 1
        """,
    )
    suspend fun record(
        kind: String,
        itemKey: String,
    )

    @Query(
        """
        INSERT INTO sync_changes (kind, itemKey, changed, sent) VALUES (:kind, :key, :revision, 0)
        ON CONFLICT(kind, itemKey) DO UPDATE SET changed = MAX(changed, excluded.changed)
        """,
    )
    suspend fun recordAtLeast(
        kind: String,
        key: String,
        revision: Long,
    )

    @Query(
        """
        INSERT INTO sync_changes (kind, itemKey, changed, sent)
        SELECT :kind, CAST(id AS TEXT), 1, 0 FROM songs WHERE id IN (:ids)
        ON CONFLICT(kind, itemKey) DO UPDATE SET changed = changed + 1
        """,
    )
    suspend fun recordSongs(
        kind: String,
        ids: List<Long>,
    )

    @Query(
        """
        INSERT OR IGNORE INTO sync_changes (kind, itemKey, changed, sent)
        VALUES (:kind, :itemKey, 1, 0)
        """,
    )
    suspend fun seed(
        kind: String,
        itemKey: String,
    )

    @Query("SELECT * FROM sync_changes WHERE kind = :kind AND itemKey = :itemKey")
    suspend fun get(
        kind: String,
        itemKey: String,
    ): SyncChange?

    @Query("SELECT * FROM sync_changes WHERE changed > sent AND kind != 'legacy_bootstrap'")
    suspend fun pending(): List<SyncChange>

    @Query(
        "SELECT EXISTS(SELECT 1 FROM sync_changes WHERE changed > sent AND kind != 'legacy_bootstrap')",
    )
    suspend fun hasPending(): Boolean

    @Query(
        """
        UPDATE sync_changes SET sent = MAX(sent, :revision)
        WHERE kind = :kind AND itemKey = :itemKey AND changed >= :revision
        """,
    )
    suspend fun acknowledge(
        kind: String,
        itemKey: String,
        revision: Long,
    )

    @Query(
        """
        UPDATE sync_changes SET itemKey = :newKey
        WHERE itemKey = :oldKey AND kind IN ('song_metadata', 'song_rating', 'song_hidden', 'song_override')
        """,
    )
    suspend fun repointSong(
        oldKey: String,
        newKey: String,
    )
}
