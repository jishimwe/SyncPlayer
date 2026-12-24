package com.jpishimwe.syncplayer.data

import com.jpishimwe.syncplayer.model.Rating

/**
 * What [SongRepository.setRatings] overwrote: everything an Undo needs. [previous] holds one entry
 * per song that was rated, so its size is the number of songs changed.
 */
data class RatingBatch(
    val previous: Map<Long, Rating>,
    val ratedAt: Long,
)
