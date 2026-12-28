package com.jpishimwe.syncplayer.data.remote

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Test
import org.junit.runner.RunWith
import java.io.IOException

/** On a device because `org.json` is only a stub in JVM tests. */
@RunWith(AndroidJUnit4::class)
class ArtistImageParsingTest {
    @Test
    fun firstMatch_givesItsPicture() {
        val body = """{"data":[{"name":"NMIXX","picture_xl":"https://example.com/a.jpg"}]}"""
        assertEquals("https://example.com/a.jpg", parseArtistImageUrl(body))
    }

    @Test
    fun noMatchOrNoPicture_isNull() {
        assertNull(parseArtistImageUrl("""{"data":[],"total":0}"""))
        assertNull(parseArtistImageUrl("""{"data":[{"name":"X","picture_xl":""}]}"""))
    }

    @Test
    fun errorAnswer_isAFailureAndNotAMissingPicture() {
        val body = """{"error":{"type":"Exception","message":"Quota limit exceeded","code":4}}"""
        assertThrows(IOException::class.java) { parseArtistImageUrl(body) }
    }
}
