package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Upsert
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import kotlinx.coroutines.flow.Flow

@Dao
interface ArtistAliasDao {
    @Upsert
    suspend fun upsert(alias: ArtistAliasEntity)

    @Query("UPDATE artist_alias SET deletedAt = :at, lastModified = :at WHERE variant = :variant")
    suspend fun tombstone(
        variant: String,
        at: Long,
    )

    @Query("SELECT * FROM artist_alias WHERE deletedAt = 0")
    fun getAll(): Flow<List<ArtistAliasEntity>>

    @Query("SELECT * FROM artist_alias WHERE lastModified > :since")
    suspend fun getModifiedSince(since: Long): List<ArtistAliasEntity>

    @Query("SELECT * FROM artist_alias WHERE canonical = :canonical AND deletedAt = 0")
    suspend fun getByCanonical(canonical: String): List<ArtistAliasEntity>

    @Query("SELECT * FROM artist_alias WHERE variant = :variant")
    suspend fun getByVariant(variant: String): ArtistAliasEntity?
}
