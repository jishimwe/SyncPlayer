package com.jpishimwe.syncplayer.ui.widget

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Test

/**
 * W3 (widget-plan.md, audit pass 2 / COMPARE pass 3). Decision 4 put title and artist on one row as
 * two views -- title weighted, artist not -- on the reasoning that an unweighted artist "can never
 * be pushed out". Glance compiles that to a LinearLayout whose unweighted child is measured at
 * `wrap_content` FIRST, up to the whole row, so on device a four-name credit took the entire line
 * and the title rendered as a bare ellipsis.
 *
 * [joinTitleAndArtist] replaces the two views with one string, which cannot do that to itself: the
 * title always leads and truncation is character-level from the end. These tests pin the join's
 * contract; the *rendering* is only checkable on a device, per the standing note that no test in
 * this suite can see a restyle.
 */
class WidgetHeadlineTest {
    private val format = "%1\$s · %2\$s"

    @Test
    fun `joins title and artist with the separator`() {
        assertEquals(
            "Ta reine · Angele",
            joinTitleAndArtist(format, "Ta reine", "Angele"),
        )
    }

    @Test
    fun `the title always leads, however long the artist`() {
        val artist = "슬기 (SEULGI), 신비 (SinB), 청하 (Chung Ha), 소연 (Soyeon)"

        val headline = joinTitleAndArtist(format, "Wow Thing", artist)

        assertEquals("Wow Thing · $artist", headline)
        // The exact case that erased the title on device: whatever the row does with the tail,
        // the title is at the head of the single string and cannot be measured out of existence.
        assertEquals(true, headline.startsWith("Wow Thing"))
    }

    @Test
    fun `a null artist leaves the title alone rather than trailing a separator`() {
        assertEquals("Wow Thing", joinTitleAndArtist(format, "Wow Thing", null))
    }

    @Test
    fun `a blank artist is treated as absent`() {
        assertEquals("Wow Thing", joinTitleAndArtist(format, "Wow Thing", "   "))
    }
}
