package com.jpishimwe.syncplayer.data

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * Coverage for [decodeDiscAndTrack] — the split of MediaStore's disc-encoded `TRACK` value
 * (`disc * 1000 + track`) into a real `disc` / `trackNumber` pair (#96). The surrounding
 * cursor iteration in [MediaStoreScanner] is exercised on device by the scan integration.
 */
class MediaStoreScannerTest {
    @Test
    fun `plain track number keeps disc 1`() {
        assertEquals(1 to 3, decodeDiscAndTrack(3))
    }

    @Test
    fun `zero track number stays zero on disc 1`() {
        assertEquals(1 to 0, decodeDiscAndTrack(0))
    }

    @Test
    fun `disc-encoded value splits into disc and track`() {
        assertEquals(1 to 5, decodeDiscAndTrack(1005))
        assertEquals(2 to 3, decodeDiscAndTrack(2003))
        assertEquals(12 to 34, decodeDiscAndTrack(12_034))
    }

    @Test
    fun `first track of a later disc keeps its track number`() {
        assertEquals(2 to 1, decodeDiscAndTrack(2001))
    }

    @Test
    fun `disc with no track component reads track 0`() {
        assertEquals(3 to 0, decodeDiscAndTrack(3000))
    }
}
