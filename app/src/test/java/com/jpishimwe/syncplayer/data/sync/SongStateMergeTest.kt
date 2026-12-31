package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.data.local.SongStateRow
import com.jpishimwe.syncplayer.data.local.SongTagLink
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

class SongStateMergeTest {
    @Test
    fun `a pending rating survives reusing an existing cloud revision after restore`() {
        val cloud =
            SongStateRow("account", "device", "song", revision = 2, rating = 5, ratingTime = 200)
        val local = cloud.copy(rating = 0, ratingTime = 150, ratingRevision = 2)

        val merged = mergeOwnSongState(cloud, local, acknowledged = 1)

        assertEquals(0, merged.rating)
        assertEquals(201L, merged.ratingTime)
        assertEquals(3L, merged.revision)
        assertEquals(merged, mergeOwnSongState(merged, local, acknowledged = 1))
    }

    @Test
    fun `a cleared rating wins and does not change hidden state`() {
        val older =
            SongStateRow(
                "account",
                "a",
                "song",
                rating = 5,
                ratingTime = 100,
                hidden = true,
                hiddenTime = 100,
            )
        val cleared =
            SongStateRow("account", "b", "song", rating = 0, ratingTime = 1_800_000_000_000)
        for (rows in listOf(listOf(older, cleared), listOf(cleared, older, cleared))) {
            val merged = SongStateMerge(rows, emptyList(), "local")
            assertEquals(cleared, merged.rating("song"))
            assertEquals(older, merged.hidden("song"))
        }
    }

    @Test
    fun `a new identity inherits earlier facts up to the link time`() {
        val before = SongStateRow("account", "a", "old", rating = 3, ratingTime = 100)
        val after = SongStateRow("account", "b", "old", rating = 5, ratingTime = 300)
        val merge =
            SongStateMerge(listOf(after, before), listOf(SongTagLink("new", "old", 200)), "local")
        assertEquals(before, merge.rating("new"))
        assertEquals(after, merge.rating("old"))
    }
}
