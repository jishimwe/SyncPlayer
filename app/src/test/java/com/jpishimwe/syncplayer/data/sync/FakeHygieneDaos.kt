package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.ArtistAliasDao
import com.jpishimwe.syncplayer.data.local.SongOverrideDao
import com.jpishimwe.syncplayer.model.ArtistAliasEntity
import com.jpishimwe.syncplayer.model.SongOverrideEntity
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow

/** In-memory `artist_alias` (#93), keyed on variant like the real table. */
class FakeArtistAliasDao : ArtistAliasDao {
    val aliases = mutableListOf<ArtistAliasEntity>()

    override suspend fun upsert(alias: ArtistAliasEntity) {
        aliases.removeAll { it.variant == alias.variant }
        aliases.add(alias)
    }

    override suspend fun upsertAll(aliases: List<ArtistAliasEntity>) =
        aliases.forEach { upsert(it) }

    // normalize() and merge() are the interface's own default bodies -- the real logic, not a stub.
    override suspend fun getAllRows(): List<ArtistAliasEntity> = aliases.toList()

    override fun observeAllRows(): Flow<List<ArtistAliasEntity>> =
        MutableStateFlow(aliases.toList())

    override suspend fun tombstone(
        variant: String,
        at: Long,
    ) {
        aliases.find { it.variant == variant }?.let {
            upsert(
                it.copy(deletedAt = at, lastModified = at),
            )
        }
    }

    override fun getAll(): Flow<List<ArtistAliasEntity>> =
        MutableStateFlow(
            aliases.filter {
                it.deletedAt ==
                    0L
            },
        )

    override suspend fun getModifiedSince(since: Long): List<ArtistAliasEntity> =
        aliases.filter { it.lastModified > since }

    override suspend fun hasModifiedSince(since: Long): Boolean =
        aliases.any { it.lastModified > since }

    override suspend fun getByCanonical(canonical: String): List<ArtistAliasEntity> =
        aliases.filter { it.canonical == canonical && it.deletedAt == 0L }

    override suspend fun getByVariant(variant: String): ArtistAliasEntity? =
        aliases.find {
            it.variant ==
                variant
        }
}

/** In-memory `song_override` (#93), keyed on songId like the real table. */
class FakeSongOverrideDao : SongOverrideDao {
    val overrides = mutableListOf<SongOverrideEntity>()

    override suspend fun upsert(override: SongOverrideEntity) {
        overrides.removeAll { it.songId == override.songId }
        overrides.add(override)
    }

    override fun get(songId: Long): Flow<SongOverrideEntity?> =
        MutableStateFlow(overrides.find { it.songId == songId && it.deletedAt == 0L })

    override suspend fun tombstone(
        songId: Long,
        at: Long,
    ) {
        overrides.find { it.songId == songId }?.let {
            upsert(
                it.copy(
                    title = null,
                    artist = null,
                    albumArtist = null,
                    album = null,
                    deletedAt = at,
                    lastModified = at,
                ),
            )
        }
    }

    override suspend fun repointSongId(
        fromId: Long,
        toId: Long,
    ) {
        val moving = overrides.find { it.songId == fromId } ?: return
        overrides.removeAll { it.songId == fromId || it.songId == toId }
        overrides.add(moving.copy(songId = toId))
    }

    /** Counted, so a test can prove sync does not read overrides once per song (#153). */
    var readCallCount = 0

    override suspend fun getRow(songId: Long): SongOverrideEntity? {
        readCallCount++
        return overrides.find { it.songId == songId }
    }

    override suspend fun getAllRows(): List<SongOverrideEntity> {
        readCallCount++
        return overrides.toList()
    }

    override suspend fun hasModifiedSince(since: Long): Boolean =
        overrides.any { it.lastModified > since }

    override suspend fun getModifiedSince(since: Long): List<SongOverrideEntity> =
        overrides.filter { it.lastModified > since }

    override fun getAllLive(): Flow<List<SongOverrideEntity>> =
        MutableStateFlow(
            overrides.filter {
                it.deletedAt ==
                    0L
            },
        )
}
