package com.jpishimwe.syncplayer.data.sync

import com.jpishimwe.syncplayer.model.SongOverrideEntity
import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/** [songSyncPayload]: dirty-group writes (#150, N2), and the write side of the S1 contract. */
class SongSyncPayloadTest {
    private val metadataKeys = setOf("playCount", "rating", "lastPlayed", "lastModified")
    private val hiddenKeys = setOf("hiddenAt", "hiddenModifiedAt")
    private val overrideKeys =
        setOf(
            "overrideTitle",
            "overrideArtist",
            "overrideAlbumArtist",
            "overrideAlbum",
            "overrideModifiedAt",
        )

    @Test
    fun `a pending play writes the metadata group and no hygiene field`() {
        val fields =
            songSyncPayload(hygieneSong(1, lastModified = 500L), override = null, lastSync = 100L)

        assertEquals(metadataKeys, fields.keys)
    }

    /** N2: a fresh device's first sync must not write groups it never touched. */
    @Test
    fun `first sync with untouched hygiene groups writes none of them`() {
        val untouchedOverride = SongOverrideEntity(songId = 1L, lastModified = 0L)

        val playedSong = hygieneSong(1).copy(playCount = 2)

        val fields = songSyncPayload(playedSong, untouchedOverride, lastSync = 0L)

        assertEquals(metadataKeys, fields.keys)
    }

    /** SY-1: an all-zero row on a fresh device would overwrite the server's real counts. */
    @Test
    fun `first sync pushes nothing for a song with no plays, rating or clock`() {
        assertEquals(
            emptyMap<String, Any?>(),
            songSyncPayload(hygieneSong(1), override = null, lastSync = 0L),
        )
    }

    @Test
    fun `first sync still pushes a pre-migration row that holds plays but no clock`() {
        val fields =
            songSyncPayload(hygieneSong(1).copy(playCount = 3), override = null, lastSync = 0L)

        assertEquals(3, fields["playCount"])
    }

    @Test
    fun `a pending hide writes only the hidden group`() {
        val song = hygieneSong(1, lastModified = 50L, hiddenAt = 500L, hiddenModifiedAt = 500L)

        val fields = songSyncPayload(song, override = null, lastSync = 100L)

        assertEquals(hiddenKeys, fields.keys)
        assertEquals(500L, fields["hiddenModifiedAt"])
    }

    @Test
    fun `an un-hide is written though hiddenAt is zero`() {
        val song = hygieneSong(1, hiddenAt = 0L, hiddenModifiedAt = 500L)

        assertEquals(0L, songSyncPayload(song, override = null, lastSync = 100L)["hiddenAt"])
    }

    @Test
    fun `a pending override writes only the override group, on its own clock`() {
        val override = SongOverrideEntity(songId = 1L, title = "Fixed", lastModified = 700L)

        val fields = songSyncPayload(hygieneSong(1, lastModified = 50L), override, lastSync = 100L)

        assertEquals(overrideKeys, fields.keys)
        assertEquals("Fixed", fields["overrideTitle"])
        assertEquals(700L, fields["overrideModifiedAt"])
    }

    /** #149: a tombstone still holding its old values must push an explicit clear. */
    @Test
    fun `a cleared override pushes four nulls at the clear's clock`() {
        val stale =
            SongOverrideEntity(songId = 1L, title = "Stale", lastModified = 700L, deletedAt = 700L)

        val fields = songSyncPayload(hygieneSong(1), stale, lastSync = 100L)

        assertEquals(overrideKeys, fields.keys)
        assertEquals(listOf(null, null, null, null, 700L), overrideKeys.map { fields[it] })
    }

    @Test
    fun `nothing pending writes nothing`() {
        val override = SongOverrideEntity(songId = 1L, title = "Old", lastModified = 50L)

        assertTrue(
            songSyncPayload(
                hygieneSong(1, lastModified = 50L, hiddenModifiedAt = 50L),
                override,
                100L,
            ).isEmpty(),
        )
    }

    /**
     * The S1 gate checks that R8 keeps every `FirestoreSongMetadata` property, which is the read
     * side. This is the write side: every key a push writes must be one a pull can read back.
     */
    @Test
    fun `every key a push can write is a FirestoreSongMetadata property`() {
        val everything =
            songSyncPayload(
                hygieneSong(1, lastModified = 500L, hiddenAt = 500L, hiddenModifiedAt = 500L),
                SongOverrideEntity(songId = 1L, title = "T", lastModified = 500L),
                lastSync = 100L,
            )
        val properties =
            FirestoreSongMetadata::class.java.declaredFields
                .map { it.name }
                .toSet()

        assertEquals(metadataKeys + hiddenKeys + overrideKeys, everything.keys)
        assertTrue(
            properties.containsAll(everything.keys),
            "not readable back: ${everything.keys - properties}",
        )
    }
}
