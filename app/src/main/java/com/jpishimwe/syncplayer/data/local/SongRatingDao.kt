package com.jpishimwe.syncplayer.data.local

import androidx.room.Dao
import androidx.room.Query
import androidx.room.Transaction

/** One song's stored rating, as [SongRatingDao] reads it before overwriting it. */
data class SongRatingRow(
    val id: Long,
    val rating: Int,
)

/**
 * Rating many songs at once, and taking it back (#215). Both writes are one transaction each, so a
 * failure part-way leaves every song as it was, and both move `lastModified`, the clock that
 * decides a rating conflict in sync. A single song's rating is [SongDao.setRating].
 */
@Dao
interface SongRatingDao {
    /** Callers chunk `ids` to stay under SQLite's bound-variable limit. */
    @Query("SELECT id, rating FROM songs WHERE id IN (:ids)")
    suspend fun getRatings(ids: List<Long>): List<SongRatingRow>

    /** Callers chunk `ids` to stay under SQLite's bound-variable limit. */
    @Query("UPDATE songs SET rating = :rating, lastModified = :modifiedAt WHERE id IN (:ids)")
    suspend fun updateRatings(
        ids: List<Long>,
        rating: Int,
        modifiedAt: Long,
    )

    /**
     * Puts [rating] back on the songs that still have [batchRating]. Callers chunk `ids` to stay
     * under SQLite's bound-variable limit.
     */
    @Query(
        "UPDATE songs SET rating = :rating, lastModified = :modifiedAt " +
            "WHERE id IN (:ids) AND rating = :batchRating",
    )
    suspend fun restoreRatings(
        ids: List<Long>,
        rating: Int,
        batchRating: Int,
        modifiedAt: Long,
    )

    /**
     * Gives every song in [ids] the same [rating] and returns the ratings they had, read inside
     * the same transaction so no other write can slip in between. Ids without a row are left out.
     */
    @Transaction
    suspend fun rateAll(
        ids: List<Long>,
        rating: Int,
        modifiedAt: Long,
    ): Map<Long, Int> {
        val previous =
            ids
                .distinct()
                .chunked(ID_CHUNK)
                .flatMap { getRatings(it) }
                .associate { it.id to it.rating }
        previous.keys.chunked(ID_CHUNK).forEach { updateRatings(it, rating, modifiedAt) }
        return previous
    }

    /**
     * Writes each song in [ratings] its own rating back, all under one [modifiedAt]. A song that no
     * longer has [batchRating] was rated again since, here or by sync, and keeps that newer rating.
     */
    @Transaction
    suspend fun restoreAll(
        ratings: Map<Long, Int>,
        batchRating: Int,
        modifiedAt: Long,
    ) {
        ratings.entries.groupBy({ it.value }, { it.key }).forEach { (rating, ids) ->
            ids.chunked(ID_CHUNK).forEach { restoreRatings(it, rating, batchRating, modifiedAt) }
        }
    }

    companion object {
        /** SQLite's oldest bound-variable limit is 999; the same margin LibraryReconciler keeps. */
        const val ID_CHUNK = 500
    }
}
