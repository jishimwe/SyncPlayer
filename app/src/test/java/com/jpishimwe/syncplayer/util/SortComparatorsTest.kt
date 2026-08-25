package com.jpishimwe.syncplayer.util

import org.junit.jupiter.api.Assertions.assertEquals
import org.junit.jupiter.api.Assertions.assertTrue
import org.junit.jupiter.api.Test

/**
 * Pins task 32's fix: raw `String` comparison put every uppercase initial before every lowercase
 * one ("deadmau5" after "ZZ Top") and sorted accented initials past 'z' entirely, which is why
 * task 16g's honest letter headers exposed a second run of the same letter near the bottom of
 * the list.
 */
class SortComparatorsTest {
    @Test
    fun `case is insignificant, so a lowercase initial sorts with its letter`() {
        val comparator = localeAwareComparator()

        assertTrue(comparator.compare("deadmau5", "ZZ Top") < 0)
    }

    @Test
    fun `an accented initial sorts with its base letter, not past z`() {
        val comparator = localeAwareComparator()

        // Raw String comparison puts "Émile" after "Zebra" (U+00C9 is far past 'z' in UTF-16).
        // A locale-aware compare must not: É belongs with E, ahead of Z.
        assertTrue(comparator.compare("Émile", "Zebra") < 0)

        val sorted = listOf("Zebra", "Émile", "Eagle").sortedByLocale { it }
        assertEquals("Zebra", sorted.last())
    }

    @Test
    fun `equal keys under case compare equal`() {
        val comparator = localeAwareComparator()

        assertEquals(0, comparator.compare("Imagine", "IMAGINE"))
        assertEquals(0, comparator.compare("imagine", "Imagine"))
    }

    @Test
    fun `empty string compares without throwing`() {
        val comparator = localeAwareComparator()

        assertEquals(0, comparator.compare("", ""))
        assertTrue(comparator.compare("", "A") < 0)
    }

    @Test
    fun `sortedByLocale is stable for equal keys`() {
        val rows = listOf("Imagine" to 1, "IMAGINE" to 2, "imagine" to 3)

        val sorted = rows.sortedByLocale { it.first }

        assertEquals(listOf(1, 2, 3), sorted.map { it.second })
    }

    @Test
    fun `sortedByLocale groups a lowercase initial with its letter`() {
        val names = listOf("ZZ Top", "deadmau5", "Adele")

        val sorted = names.sortedByLocale { it }

        assertEquals(listOf("Adele", "deadmau5", "ZZ Top"), sorted)
    }
}
