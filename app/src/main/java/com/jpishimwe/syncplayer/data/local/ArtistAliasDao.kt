package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Upsert
import com.jpishimwe.syncplayer.data.AliasGraph
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtistAliasDao {
    @Upsert
    suspend fun upsert(alias: ArtistAliasEntity)

    @Upsert
    suspend fun upsertAll(aliases: List<ArtistAliasEntity>)

    /** Every row, tombstones included -- [AliasGraph] decides on the whole set. */
    @Query("SELECT * FROM artist_alias")
    suspend fun getAllRows(): List<ArtistAliasEntity>

    /** As [getAllRows], observed: the name of an undone merge may still be on an open page (#154). */
    @Query("SELECT * FROM artist_alias")
    fun observeAllRows(): Flow<List<ArtistAliasEntity>>

    /**
     * Rewrites the table into [AliasGraph]'s normal form -- no chain, no cycle, no self-alias
     * (#151) -- atomically, so no reader sees a half-flattened graph. Returns the rows changed.
     */
    @Transaction
    suspend fun normalize(): List<ArtistAliasEntity> {
        val changed = AliasGraph.normalize(getAllRows())
        if (changed.isNotEmpty()) upsertAll(changed)
        return changed
    }

    /** A user merge: writes [alias], then normalises the graph around it in one transaction. */
    @Transaction
    suspend fun merge(alias: ArtistAliasEntity) {
        upsert(alias)
        normalize()
    }

    @Query("UPDATE artist_alias SET deletedAt = :at, lastModified = :at WHERE variant = :variant")
    suspend fun tombstone(
        variant: String,
        at: Long,
    )

    @Query("SELECT * FROM artist_alias WHERE deletedAt = 0")
    fun getAll(): Flow<List<ArtistAliasEntity>>

    @Query("SELECT * FROM artist_alias WHERE lastModified > :since")
    suspend fun getModifiedSince(since: Long): List<ArtistAliasEntity>

    @Query("SELECT EXISTS(SELECT 1 FROM artist_alias WHERE lastModified > :since)")
    suspend fun hasModifiedSince(since: Long): Boolean

    @Query("SELECT * FROM artist_alias WHERE canonical = :canonical AND deletedAt = 0")
    suspend fun getByCanonical(canonical: String): List<ArtistAliasEntity>

    @Query("SELECT * FROM artist_alias WHERE variant = :variant")
    suspend fun getByVariant(variant: String): ArtistAliasEntity?
}
