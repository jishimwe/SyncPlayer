package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.model.SongOverrideEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertNull
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [ConflictResolver]'s library-hygiene arbitration (#93): two groups, two clocks (#150). */
class HygieneConflictResolverTest {
    // ── hidden group ─────────────────────────────────────────────────────────

    @Test
    fun `a newer remote hide wins, carrying its clock`() {
        val delta =
            ConflictResolver.resolveHidden(
                hygieneSong(1, hiddenAt = 0L, hiddenModifiedAt = 100L),
                FirestoreSongMetadata(hiddenAt = 500L, hiddenModifiedAt = 500L),
            )

        assertEquals(HiddenDelta(hiddenAt = 500L, modifiedAt = 500L), delta)
    }

    @Test
    fun `a newer remote un-hide wins even though hiddenAt is zero`() {
        val delta =
            ConflictResolver.resolveHidden(
                hygieneSong(1, hiddenAt = 100L, hiddenModifiedAt = 100L),
                FirestoreSongMetadata(hiddenAt = 0L, hiddenModifiedAt = 200L),
            )

        assertEquals(HiddenDelta(hiddenAt = 0L, modifiedAt = 200L), delta)
    }

    @Test
    fun `equal hidden clocks change nothing`() {
        val local = hygieneSong(1, hiddenAt = 100L, hiddenModifiedAt = 100L)

        assertNull(
            ConflictResolver.resolveHidden(
                local,
                FirestoreSongMetadata(hiddenAt = 0L, hiddenModifiedAt = 100L),
            ),
        )
    }

    /** A play moves `lastModified`, which must not decide the hidden group. */
    @Test
    fun `a local play cannot beat a newer remote hide`() {
        val local = hygieneSong(1, lastModified = 9_000L, hiddenModifiedAt = 0L)

        val delta =
            ConflictResolver.resolveHidden(
                local,
                FirestoreSongMetadata(hiddenAt = 50L, hiddenModifiedAt = 50L),
            )

        assertEquals(50L, delta?.hiddenAt)
    }

    @Test
    fun `a document that never carried the hidden group resolves to nothing`() {
        assertNull(
            ConflictResolver.resolveHidden(
                hygieneSong(1),
                FirestoreSongMetadata(lastModified = 900L),
            ),
        )
    }

    // ── override group ───────────────────────────────────────────────────────

    @Test
    fun `a newer remote override wins`() {
        val delta =
            ConflictResolver.resolveOverride(
                SongOverrideEntity(songId = 1L, title = "Old", lastModified = 100L),
                FirestoreSongMetadata(overrideTitle = "New", overrideModifiedAt = 200L),
            )

        assertEquals("New", delta?.title)
        assertEquals(200L, delta?.modifiedAt)
    }

    /** #150 scenario 1: an unrelated play on the song used to out-clock a real override edit. */
    @Test
    fun `the override resolves on its own clock, not the song's lastModified`() {
        val delta =
            ConflictResolver.resolveOverride(
                localOverride = null,
                remote =
                    FirestoreSongMetadata(
                        lastModified = 100L,
                        overrideTitle = "New",
                        overrideModifiedAt = 5_000L,
                    ),
            )

        assertEquals("New", delta?.title)
    }

    @Test
    fun `an older or equal remote override loses`() {
        val local = SongOverrideEntity(songId = 1L, title = "Mine", lastModified = 300L)

        assertNull(
            ConflictResolver.resolveOverride(
                local,
                FirestoreSongMetadata(overrideTitle = "X", overrideModifiedAt = 200L),
            ),
        )
        assertNull(
            ConflictResolver.resolveOverride(
                local,
                FirestoreSongMetadata(overrideTitle = "X", overrideModifiedAt = 300L),
            ),
        )
    }

    @Test
    fun `a newer local clear beats an older remote override`() {
        val tombstone = SongOverrideEntity(songId = 1L, lastModified = 300L, deletedAt = 300L)

        assertNull(
            ConflictResolver.resolveOverride(
                tombstone,
                FirestoreSongMetadata(overrideTitle = "X", overrideModifiedAt = 200L),
            ),
        )
    }

    @Test
    fun `a newer remote clear resolves to a clear`() {
        val delta =
            ConflictResolver.resolveOverride(
                SongOverrideEntity(songId = 1L, title = "Mine", lastModified = 100L),
                FirestoreSongMetadata(overrideModifiedAt = 200L),
            )

        assertTrue(delta!!.isClear)
    }
}
